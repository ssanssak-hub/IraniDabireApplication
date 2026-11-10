/**
 * Cloudflare Worker — «فایل‌های یادگیری» (بخش ۱: آپلود، به‌روزرسانی، حذف)
 *
 * مسیر فایل‌ها در گیت‌هاب:
 *   learningddatafiles/{آیدی-اختصاصی}-{۸ حرف uid}/{scope}_{lang}_{yyyyMMdd-HHmmss}.json
 *
 * امنیت (چرا جعل‌پذیر نیست):
 *  • هویت از «توکن ورود Firebase» می‌آید و همین‌جا با کلیدهای عمومی گوگل تأیید می‌شود؛ شناسه‌ای که اپ بفرستد باور نمی‌شود.
 *  • آیدی اختصاصی را خودِ Worker از profiles/{uid} می‌خواند.
 *  • هش SHA-256، حجم و شمارش‌ها را Worker از روی محتوا حساب می‌کند، نه اپ.
 *  • سند متادیتا (learningFiles/{id}) فقط با حساب سرویس همین Worker نوشته می‌شود؛ قوانین Firestore نوشتن از اپ را می‌بندد.
 *  • به‌روزرسانی/حذف فقط برای مالک فایل (و حذف برای ادمین) مجاز است.
 *
 * متغیرهای لازم (Settings ← Variables and Secrets):
 *   GITHUB_TOKEN            توکن گیت‌هاب (Contents: Read and write) — همان توکن Worker فعلی
 *   FIREBASE_PROJECT_ID     شناسهٔ پروژهٔ Firebase
 *   FIREBASE_CLIENT_EMAIL   ایمیل حساب سرویس (Service Account)
 *   FIREBASE_PRIVATE_KEY    کلید خصوصی حساب سرویس (کل PEM، با \n)
 *
 * دو راه استفاده:
 *  ۱) مستقل: این فایل را به‌عنوان یک Worker جدید منتشر کنید و نشانی‌اش را در LearningCloud.WORKER_URL بگذارید.
 *  ۲) ادغام: handleLearningAction را به worker.js فعلی ببرید و در switch عملیات‌ها برای
 *     actionهایی که با «learning-» شروع می‌شوند صدایش بزنید (نشانی تغییر نمی‌کند).
 */

const OWNER = 'ssanssak-hub';
const REPO = 'Ancient-Iranian-script-download-';
const BRANCH = 'main';
const ROOT = 'learningddatafiles';

const MAX_BYTES = 2 * 1024 * 1024;        // حداکثر حجم فایل یادگیری
const MAX_ACTIVE_FILES = 30;              // سقف فایل‌های فعال هر کاربر
const MIN_WRITE_INTERVAL_MS = 20 * 1000;  // فاصلهٔ حداقل بین دو نوشتن یک فایل
const MAX_TRANSLATIONS = 4000;
const MAX_GLYPHS_PER_SCRIPT = 2000;
const REPORT_THRESHOLD = 3;               // با این تعداد گزارش یکتا، فایل تا بررسی ادمین پنهان می‌شود
const REASONS = ['inappropriate', 'spam', 'wrong', 'offensive', 'other'];
const MAX_REPORTS_PER_RESOLVE = 25;
const FORMAT = 'dabireh-learning';
const SCOPE_RE = /^(lang:)?[A-Za-z0-9_]{1,40}$/;
const LANG_RE = /^[a-z0-9_]{1,40}$/;

class HttpError extends Error {
  constructor(status, message) { super(message); this.status = status; }
}

const json = (obj, status = 200) =>
  new Response(JSON.stringify(obj), { status, headers: { 'Content-Type': 'application/json; charset=utf-8' } });

export default {
  async fetch(request, env) {
    if (request.method !== 'POST') return json({ success: false, message: 'فقط POST' }, 405);
    let body;
    try { body = await request.json(); } catch { return json({ success: false, message: 'بدنهٔ درخواست JSON نیست.' }, 400); }
    return handleLearningAction(String(body.action || ''), body, env);
  },
};

/** نقطهٔ ورود مشترک؛ Response برمی‌گرداند. */
export async function handleLearningAction(action, body, env) {
  try {
    const uid = await verifyIdToken(String(body.idToken || ''), env);
    await ensureActive(uid, env);
    switch (action) {
      case 'learning-upload': return json(await upload(uid, body, env));
      case 'learning-update': return json(await update(uid, body, env));
      case 'learning-delete': return json(await remove(uid, body, env));
      case 'learning-downloaded': return json(await downloaded(uid, body, env));
      case 'learning-report': return json(await report(uid, body, env));
      case 'learning-admin-resolve': return json(await adminResolve(uid, body, env));
      case 'learning-admin-ban': return json(await adminBan(uid, body, env));
      case 'learning-admin-unban': return json(await adminUnban(uid, body, env));
      default: return json({ success: false, message: 'عملیات ناشناخته: ' + action }, 400);
    }
  } catch (e) {
    if (e instanceof HttpError) return json({ success: false, message: e.message }, e.status);
    return json({ success: false, message: 'خطای سرور: ' + (e && e.message ? e.message : e) }, 500);
  }
}

// ───────────────────────── عملیات‌ها ─────────────────────────

async function upload(uid, body, env) {
  const scope = String(body.scope || '');
  const lang = String(body.lang || 'any');
  if (!SCOPE_RE.test(scope)) throw new HttpError(400, 'خط/دامنهٔ فایل نامعتبر است.');
  if (!LANG_RE.test(lang) && lang !== 'any') throw new HttpError(400, 'زبان فایل نامعتبر است.');

  const bytes = decodeBase64(String(body.contentBase64 || ''));
  const info = await validateContent(bytes, scope);

  await ensureNotBanned(uid, env);
  const handle = await handleOf(uid, env);
  const active = await queryActiveCount(uid, env);
  if (active >= MAX_ACTIVE_FILES) throw new HttpError(429, `حداکثر ${MAX_ACTIVE_FILES} فایل فعال می‌توانید داشته باشید؛ یکی را حذف یا به‌روزرسانی کنید.`);

  const folder = `${handle}-${uid.slice(0, 8).toLowerCase()}`;
  const slug = scope.replace(':', '-');
  const path = `${ROOT}/${folder}/${slug}_${lang}_${stamp()}.json`;
  const fileId = newId();

  const put = await githubPut(path, bytes, null, `learning: ${handle} ${scope}`, env);
  const now = new Date().toISOString();
  const doc = {
    ownerUid: uid, ownerHandle: handle, folder, path, scope, lang,
    version: 1, sizeBytes: bytes.length, sha256: await sha256Hex(bytes),
    translations: info.translations, glyphs: info.glyphs, formatVersion: 1,
    status: 'active', downloads: 0, gitSha: put.content.sha,
    createdAt: new Date(now), updatedAt: new Date(now),
  };
  try {
    await fsCreate(`learningFiles/${fileId}`, doc, env);
  } catch (e) {
    // ثبت متادیتا نشد: فایلِ بی‌صاحب در گیت‌هاب نماند
    await githubDelete(path, put.content.sha, 'learning: rollback', env).catch(() => {});
    throw e;
  }
  return { success: true, fileId, path, downloadUrl: rawUrl(path), version: 1, sha256: doc.sha256 };
}

async function update(uid, body, env) {
  const fileId = String(body.fileId || '');
  const d = await loadOwned(fileId, uid, env, false);
  if (d.status === 'flagged') throw new HttpError(409, 'این فایل در حال بررسی ادمین است و فعلاً قابل به‌روزرسانی نیست.');
  if (d.status !== 'active') throw new HttpError(409, 'این فایل حذف شده است.');
  await ensureNotBanned(uid, env);
  if (Date.now() - d.updatedAt.getTime() < MIN_WRITE_INTERVAL_MS) throw new HttpError(429, 'کمی بعد دوباره تلاش کنید.');

  const bytes = decodeBase64(String(body.contentBase64 || ''));
  const info = await validateContent(bytes, d.scope);

  let sha = d.gitSha;
  let put;
  try {
    put = await githubPut(d.path, bytes, sha, `learning: update ${d.ownerHandle} ${d.scope}`, env);
  } catch (e) {
    // sha قدیمی شده بود؟ یک بار از گیت‌هاب بخوان و دوباره بنویس
    if (!(e instanceof HttpError) || (e.status !== 409 && e.status !== 422)) throw e;
    sha = await githubSha(d.path, env);
    put = await githubPut(d.path, bytes, sha, `learning: update ${d.ownerHandle} ${d.scope}`, env);
  }
  const version = d.version + 1;
  const hash = await sha256Hex(bytes);
  await fsPatch(`learningFiles/${fileId}`, {
    version, sizeBytes: bytes.length, sha256: hash, translations: info.translations, glyphs: info.glyphs,
    gitSha: put.content.sha, updatedAt: new Date(),
  }, env);
  return { success: true, fileId, version, sha256: hash, downloadUrl: rawUrl(d.path) };
}

async function remove(uid, body, env) {
  const fileId = String(body.fileId || '');
  const d = await loadOwned(fileId, uid, env, true);   // ادمین هم می‌تواند
  if (d.status === 'deleted' || d.status === 'removed') return { success: true, fileId, alreadyDeleted: true };
  await githubRemoveFile(d, env);
  // سند به‌عنوان «سنگ‌قبر» می‌ماند (جلوگیری از استفادهٔ دوبارهٔ شناسه و برای ثبت سابقه)
  await fsPatch(`learningFiles/${fileId}`, { status: 'deleted', deletedAt: new Date(), deletedBy: uid }, env);
  return { success: true, fileId };
}

/** فایل را از گیت‌هاب پاک می‌کند (با یک بار تلاش دوباره اگر sha قدیمی شده باشد). */
async function githubRemoveFile(d, env) {
  let sha = d.gitSha;
  try {
    await githubDelete(d.path, sha, `learning: delete ${d.ownerHandle}`, env);
  } catch (e) {
    if (!(e instanceof HttpError) || (e.status !== 409 && e.status !== 422)) throw e;
    sha = await githubSha(d.path, env).catch(() => null);
    if (sha) await githubDelete(d.path, sha, `learning: delete ${d.ownerHandle}`, env);
  }
}

// ───────────────────────── گزارش و مدیریت ─────────────────────────

/** گزارش یک فایل توسط کاربر. هر کاربر برای هر فایل فقط یک گزارش دارد؛ با رسیدن به آستانه، فایل پنهان می‌شود. */
async function report(uid, body, env) {
  const fileId = String(body.fileId || '');
  const reason = String(body.reason || '');
  const note = String(body.note || '').trim().slice(0, 300);
  if (!/^[a-z0-9]{10,40}$/.test(fileId)) throw new HttpError(400, 'شناسهٔ فایل نامعتبر است.');
  if (!REASONS.includes(reason)) throw new HttpError(400, 'دلیل گزارش نامعتبر است.');
  const d = await fsGet(`learningFiles/${fileId}`, env);
  if (!d || (d.status !== 'active' && d.status !== 'flagged')) throw new HttpError(404, 'فایل پیدا نشد.');
  if (d.ownerUid === uid) throw new HttpError(400, 'فایل خودتان را نمی‌شود گزارش کرد.');

  const repId = `${fileId}_${uid}`;
  if (await fsGet(`learningReports/${repId}`, env)) throw new HttpError(409, 'شما قبلاً این فایل را گزارش کرده‌اید.');
  await fsCreate(`learningReports/${repId}`, {
    fileId, fileOwnerUid: d.ownerUid, fileOwnerHandle: d.ownerHandle, scope: d.scope, lang: d.lang,
    reporterUid: uid, reason, note, status: 'open', createdAt: new Date(),
  }, env);

  const count = (d.reportCount || 0) + 1;
  const patch = { reportCount: count };
  let flagged = false;
  if (count >= REPORT_THRESHOLD && d.status === 'active') { patch.status = 'flagged'; patch.flaggedAt = new Date(); flagged = true; }
  await fsPatch(`learningFiles/${fileId}`, patch, env);
  return { success: true, flagged };
}

async function requireAdmin(uid, env) {
  if (!(await fsGet(`admins/${uid}`, env))) throw new HttpError(403, 'این کار فقط برای ادمین است.');
}

/** تصمیم ادمین دربارهٔ یک فایل گزارش‌شده: dismiss | remove | remove_ban */
async function adminResolve(uid, body, env) {
  await requireAdmin(uid, env);
  const fileId = String(body.fileId || '');
  const decision = String(body.decision || '');
  const note = String(body.note || '').trim().slice(0, 200);
  if (!/^[a-z0-9]{10,40}$/.test(fileId)) throw new HttpError(400, 'شناسهٔ فایل نامعتبر است.');
  if (!['dismiss', 'remove', 'remove_ban'].includes(decision)) throw new HttpError(400, 'تصمیم نامعتبر است.');
  const d = await fsGet(`learningFiles/${fileId}`, env);
  if (!d) throw new HttpError(404, 'فایل پیدا نشد.');
  const now = new Date();

  if (decision === 'dismiss') {
    if (d.status === 'flagged') await fsPatch(`learningFiles/${fileId}`, { status: 'active', reportCount: 0 }, env);
    else await fsPatch(`learningFiles/${fileId}`, { reportCount: 0 }, env);
  } else {
    if (d.status === 'active' || d.status === 'flagged') {
      await githubRemoveFile(d, env);
      await fsPatch(`learningFiles/${fileId}`, { status: 'removed', removedAt: now, removedBy: uid, removeReason: note }, env);
    }
    if (decision === 'remove_ban') {
      await fsPatch(`learningBans/${d.ownerUid}`, { by: uid, ownerHandle: d.ownerHandle, reason: note, at: now }, env);
    }
  }
  const resolved = await resolveOpenReports(fileId, decision === 'dismiss' ? 'dismissed' : 'removed', uid, env);
  return { success: true, fileId, decision, resolvedReports: resolved };
}

async function adminBan(uid, body, env) {
  await requireAdmin(uid, env);
  const target = String(body.targetUid || '');
  if (!/^[A-Za-z0-9]{10,64}$/.test(target)) throw new HttpError(400, 'شناسهٔ کاربر نامعتبر است.');
  const reason = String(body.reason || '').trim().slice(0, 200);
  const handle = String(body.handle || '').slice(0, 20);
  await fsPatch(`learningBans/${target}`, { by: uid, ownerHandle: handle, reason, at: new Date() }, env);
  return { success: true };
}

async function adminUnban(uid, body, env) {
  await requireAdmin(uid, env);
  const target = String(body.targetUid || '');
  if (!/^[A-Za-z0-9]{10,64}$/.test(target)) throw new HttpError(400, 'شناسهٔ کاربر نامعتبر است.');
  await fsDelete(`learningBans/${target}`, env);
  return { success: true };
}

async function ensureNotBanned(uid, env) {
  const b = await fsGet(`learningBans/${uid}`, env);
  if (b) throw new HttpError(403, 'اشتراک فایل یادگیری برای حساب شما مسدود شده است.' + (b.reason ? ' دلیل: ' + b.reason : ''));
}

async function resolveOpenReports(fileId, resolution, adminUid, env) {
  const r = await fetch(`${fsBase(env)}:runQuery`, {
    method: 'POST', headers: { Authorization: 'Bearer ' + await accessToken(env), 'Content-Type': 'application/json' },
    body: JSON.stringify({
      structuredQuery: {
        from: [{ collectionId: 'learningReports' }],
        where: { compositeFilter: { op: 'AND', filters: [
          { fieldFilter: { field: { fieldPath: 'fileId' }, op: 'EQUAL', value: { stringValue: fileId } } },
          { fieldFilter: { field: { fieldPath: 'status' }, op: 'EQUAL', value: { stringValue: 'open' } } },
        ] } },
        limit: MAX_REPORTS_PER_RESOLVE,
      },
    }),
  });
  if (!r.ok) return 0;
  const rows = await r.json();
  let n = 0;
  for (const row of rows) {
    if (!row.document) continue;
    const id = row.document.name.split('/').pop();
    await fsPatch(`learningReports/${id}`, { status: 'resolved', resolution, resolvedBy: adminUid, resolvedAt: new Date() }, env);
    n++;
  }
  return n;
}

/** شمارندهٔ دانلودِ یکتا: هر کاربر (غیر از مالک) برای هر فایل فقط یک بار شمرده می‌شود. */
async function downloaded(uid, body, env) {
  const fileId = String(body.fileId || '');
  if (!/^[a-z0-9]{10,40}$/.test(fileId)) throw new HttpError(400, 'شناسهٔ فایل نامعتبر است.');
  const d = await fsGet(`learningFiles/${fileId}`, env);
  if (!d || d.status !== 'active' || d.ownerUid === uid) return { success: true, counted: false };
  const mark = `learningFiles/${fileId}/downloaders/${uid}`;
  if (await fsGet(mark, env)) return { success: true, counted: false };
  await fsPatch(mark, { at: new Date() }, env);
  await fsPatch(`learningFiles/${fileId}`, { downloads: (d.downloads || 0) + 1 }, env);
  return { success: true, counted: true };
}

// ───────────────────────── اعتبارسنجی محتوا ─────────────────────────

async function validateContent(bytes, scope) {
  if (bytes.length === 0) throw new HttpError(400, 'فایل خالی است.');
  if (bytes.length > MAX_BYTES) throw new HttpError(413, `حجم فایل بیش از ${MAX_BYTES / 1024 / 1024} مگابایت است.`);
  let root;
  try { root = JSON.parse(new TextDecoder('utf-8', { fatal: true }).decode(bytes)); }
  catch { throw new HttpError(400, 'فایل JSON معتبر نیست.'); }
  if (!root || typeof root !== 'object' || root.format !== FORMAT) throw new HttpError(400, 'این فایل، فایل یادگیری دبیره ایرانی نیست.');
  if (root.version !== 1) throw new HttpError(400, 'نسخهٔ فرمت فایل پشتیبانی نمی‌شود.');
  if (root.scope !== scope) throw new HttpError(400, 'دامنهٔ (خط) داخل فایل با درخواست نمی‌خواند.');

  const tr = Array.isArray(root.translations) ? root.translations : [];
  if (tr.length > MAX_TRANSLATIONS) throw new HttpError(400, 'تعداد ترجمه‌ها بیش از حد مجاز است.');
  for (const t of tr) {
    if (!t || typeof t.key !== 'string' || typeof t.text !== 'string' || typeof t.fa !== 'string') throw new HttpError(400, 'ساختار ترجمه‌ها نامعتبر است.');
    if (!t.key.startsWith(scope + '|')) throw new HttpError(400, 'ترجمه‌ای متعلق به خط دیگری در فایل هست.');
    if (t.text.length > 300 || t.fa.length > 300 || String(t.en || '').length > 300) throw new HttpError(400, 'متن ترجمه‌ای بیش از حد طولانی است.');
  }

  let glyphs = 0;
  const g = root.glyphs && typeof root.glyphs === 'object' ? root.glyphs : {};
  for (const [name, list] of Object.entries(g)) {
    if (name !== scope) throw new HttpError(400, 'نمونهٔ شکلِ خط دیگری در فایل هست.');
    if (!Array.isArray(list) || list.length > MAX_GLYPHS_PER_SCRIPT) throw new HttpError(400, 'تعداد نمونه‌های شکل بیش از حد مجاز است.');
    for (const s of list) {
      if (!s || typeof s.key !== 'string' || s.key.length === 0 || s.key.length > 16) throw new HttpError(400, 'نمونهٔ شکل نامعتبر است.');
      if (!Array.isArray(s.grid) || s.grid.length !== 100 || s.grid.some((v) => typeof v !== 'number' || !isFinite(v))) throw new HttpError(400, 'شبکهٔ شکل نامعتبر است.');
      if (typeof s.aspect !== 'number' || !(s.aspect > 0 && s.aspect < 50)) throw new HttpError(400, 'نسبت ابعاد نمونه نامعتبر است.');
    }
    glyphs += list.length;
  }
  if (tr.length === 0 && glyphs === 0) throw new HttpError(400, 'فایل چیزی برای اشتراک ندارد.');
  return { translations: tr.length, glyphs };
}

// ───────────────────────── Firebase: توکن ورود ─────────────────────────

let jwksCache = { keys: null, exp: 0 };

async function verifyIdToken(token, env) {
  const parts = token.split('.');
  if (parts.length !== 3) throw new HttpError(401, 'ابتدا وارد حساب شوید.');
  let header, payload;
  try {
    header = JSON.parse(new TextDecoder().decode(b64urlToBytes(parts[0])));
    payload = JSON.parse(new TextDecoder().decode(b64urlToBytes(parts[1])));
  } catch { throw new HttpError(401, 'توکن ورود نامعتبر است.'); }
  if (header.alg !== 'RS256') throw new HttpError(401, 'توکن ورود نامعتبر است.');

  if (!jwksCache.keys || Date.now() > jwksCache.exp) {
    const r = await fetch('https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com');
    if (!r.ok) throw new HttpError(502, 'کلیدهای تأیید توکن در دسترس نیست.');
    jwksCache = { keys: (await r.json()).keys, exp: Date.now() + 60 * 60 * 1000 };
  }
  const jwk = jwksCache.keys.find((k) => k.kid === header.kid);
  if (!jwk) throw new HttpError(401, 'توکن ورود نامعتبر است.');
  const key = await crypto.subtle.importKey('jwk', jwk, { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' }, false, ['verify']);
  const ok = await crypto.subtle.verify('RSASSA-PKCS1-v1_5', key, b64urlToBytes(parts[2]), new TextEncoder().encode(parts[0] + '.' + parts[1]));
  if (!ok) throw new HttpError(401, 'توکن ورود نامعتبر است.');

  const now = Math.floor(Date.now() / 1000);
  if (payload.aud !== env.FIREBASE_PROJECT_ID || payload.iss !== 'https://securetoken.google.com/' + env.FIREBASE_PROJECT_ID
    || !payload.sub || payload.exp <= now || payload.iat > now + 60) {
    throw new HttpError(401, 'توکن ورود منقضی یا نامعتبر است؛ دوباره وارد شوید.');
  }
  return payload.sub;
}

async function ensureActive(uid, env) {
  if (await fsGet(`deletedAccounts/${uid}`, env)) throw new HttpError(403, 'حساب شما فعال نیست.');
  const u = await fsGet(`users/${uid}`, env);
  if (u && u.disabled === true) throw new HttpError(403, 'حساب شما غیرفعال شده است.');
}

async function handleOf(uid, env) {
  const p = await fsGet(`profiles/${uid}`, env);
  const h = p && p.handle;
  if (typeof h !== 'string' || !/^[a-z][a-z0-9_]{2,19}$/.test(h)) {
    throw new HttpError(400, 'برای اشتراک فایل، ابتدا «آیدی اختصاصی» بسازید (حساب کاربری ← نمایه).');
  }
  return h;
}

async function loadOwned(fileId, uid, env, adminAllowed) {
  if (!/^[a-z0-9]{10,40}$/.test(fileId)) throw new HttpError(400, 'شناسهٔ فایل نامعتبر است.');
  const d = await fsGet(`learningFiles/${fileId}`, env);
  if (!d) throw new HttpError(404, 'فایل پیدا نشد.');
  if (d.ownerUid !== uid) {
    const isAdmin = adminAllowed && !!(await fsGet(`admins/${uid}`, env));
    if (!isAdmin) throw new HttpError(403, 'این فایل مال شما نیست.');
  }
  return d;
}

// ───────────────────────── Firestore REST (با حساب سرویس) ─────────────────────────

let saToken = { value: null, exp: 0 };

async function accessToken(env) {
  if (saToken.value && Date.now() < saToken.exp) return saToken.value;
  const now = Math.floor(Date.now() / 1000);
  const claim = { iss: env.FIREBASE_CLIENT_EMAIL, scope: 'https://www.googleapis.com/auth/datastore', aud: 'https://oauth2.googleapis.com/token', iat: now, exp: now + 3600 };
  const enc = (o) => bytesToB64url(new TextEncoder().encode(JSON.stringify(o)));
  const unsigned = enc({ alg: 'RS256', typ: 'JWT' }) + '.' + enc(claim);
  const pem = env.FIREBASE_PRIVATE_KEY.replace(/\\n/g, '\n').replace(/-----[^-]+-----/g, '').replace(/\s+/g, '');
  const key = await crypto.subtle.importKey('pkcs8', b64ToBytes(pem), { name: 'RSASSA-PKCS1-v1_5', hash: 'SHA-256' }, false, ['sign']);
  const sig = new Uint8Array(await crypto.subtle.sign('RSASSA-PKCS1-v1_5', key, new TextEncoder().encode(unsigned)));
  const r = await fetch('https://oauth2.googleapis.com/token', {
    method: 'POST', headers: { 'Content-Type': 'application/x-www-form-urlencoded' },
    body: 'grant_type=urn:ietf:params:oauth:grant-type:jwt-bearer&assertion=' + unsigned + '.' + bytesToB64url(sig),
  });
  if (!r.ok) throw new HttpError(502, 'اتصال به Firestore برقرار نشد (حساب سرویس).');
  const j = await r.json();
  saToken = { value: j.access_token, exp: Date.now() + (j.expires_in - 300) * 1000 };
  return saToken.value;
}

const fsBase = (env) => `https://firestore.googleapis.com/v1/projects/${env.FIREBASE_PROJECT_ID}/databases/(default)/documents`;

function toFs(v) {
  if (v instanceof Date) return { timestampValue: v.toISOString() };
  if (typeof v === 'string') return { stringValue: v };
  if (typeof v === 'boolean') return { booleanValue: v };
  if (typeof v === 'number') return Number.isInteger(v) ? { integerValue: String(v) } : { doubleValue: v };
  throw new Error('نوع مقدار پشتیبانی نمی‌شود');
}
function fromFs(f) {
  if ('stringValue' in f) return f.stringValue;
  if ('integerValue' in f) return parseInt(f.integerValue, 10);
  if ('doubleValue' in f) return f.doubleValue;
  if ('booleanValue' in f) return f.booleanValue;
  if ('timestampValue' in f) return new Date(f.timestampValue);
  return null;
}
const fieldsOf = (obj) => Object.fromEntries(Object.entries(obj).map(([k, v]) => [k, toFs(v)]));

async function fsGet(path, env) {
  const r = await fetch(`${fsBase(env)}/${path}`, { headers: { Authorization: 'Bearer ' + await accessToken(env) } });
  if (r.status === 404) return null;
  if (!r.ok) throw new HttpError(502, 'خواندن از Firestore ناموفق بود.');
  const j = await r.json();
  return Object.fromEntries(Object.entries(j.fields || {}).map(([k, v]) => [k, fromFs(v)]));
}

async function fsCreate(path, obj, env) {
  const [col, id] = path.split('/');
  const r = await fetch(`${fsBase(env)}/${col}?documentId=${id}`, {
    method: 'POST', headers: { Authorization: 'Bearer ' + await accessToken(env), 'Content-Type': 'application/json' },
    body: JSON.stringify({ fields: fieldsOf(obj) }),
  });
  if (!r.ok) throw new HttpError(502, 'ثبت متادیتا در Firestore ناموفق بود.');
}

async function fsPatch(path, obj, env) {
  const mask = Object.keys(obj).map((k) => 'updateMask.fieldPaths=' + encodeURIComponent(k)).join('&');
  const r = await fetch(`${fsBase(env)}/${path}?${mask}`, {
    method: 'PATCH', headers: { Authorization: 'Bearer ' + await accessToken(env), 'Content-Type': 'application/json' },
    body: JSON.stringify({ fields: fieldsOf(obj) }),
  });
  if (!r.ok) throw new HttpError(502, 'به‌روزرسانی متادیتا در Firestore ناموفق بود.');
}

async function fsDelete(path, env) {
  const r = await fetch(`${fsBase(env)}/${path}`, { method: 'DELETE', headers: { Authorization: 'Bearer ' + await accessToken(env) } });
  if (!r.ok && r.status !== 404) throw new HttpError(502, 'حذف سند از Firestore ناموفق بود.');
}

async function queryActiveCount(uid, env) {
  const r = await fetch(`${fsBase(env)}:runAggregationQuery`, {
    method: 'POST', headers: { Authorization: 'Bearer ' + await accessToken(env), 'Content-Type': 'application/json' },
    body: JSON.stringify({
      structuredAggregationQuery: {
        aggregations: [{ alias: 'n', count: {} }],
        structuredQuery: {
          from: [{ collectionId: 'learningFiles' }],
          where: { compositeFilter: { op: 'AND', filters: [
            { fieldFilter: { field: { fieldPath: 'ownerUid' }, op: 'EQUAL', value: { stringValue: uid } } },
            { fieldFilter: { field: { fieldPath: 'status' }, op: 'EQUAL', value: { stringValue: 'active' } } },
          ] } },
        },
      },
    }),
  });
  if (!r.ok) throw new HttpError(502, 'شمارش فایل‌ها ناموفق بود.');
  const j = await r.json();
  return parseInt(j[0]?.result?.aggregateFields?.n?.integerValue ?? '0', 10);
}

// ───────────────────────── GitHub ─────────────────────────

const ghHeaders = (env) => ({
  Authorization: 'Bearer ' + env.GITHUB_TOKEN, Accept: 'application/vnd.github+json',
  'X-GitHub-Api-Version': '2022-11-28', 'User-Agent': 'dabireh-learning-worker',
});
const encPath = (p) => p.split('/').map(encodeURIComponent).join('/');
const ghUrl = (path) => `https://api.github.com/repos/${OWNER}/${REPO}/contents/${encPath(path)}`;
const rawUrl = (path) => `https://raw.githubusercontent.com/${OWNER}/${REPO}/${BRANCH}/${encPath(path)}`;

async function githubPut(path, bytes, sha, message, env) {
  const body = { message, branch: BRANCH, content: bytesToB64(bytes) };
  if (sha) body.sha = sha;
  const r = await fetch(ghUrl(path), { method: 'PUT', headers: ghHeaders(env), body: JSON.stringify(body) });
  if (!r.ok) throw new HttpError(r.status === 403 || r.status === 429 ? 429 : r.status === 409 || r.status === 422 ? r.status : 502, 'گیت‌هاب: ' + (await safeMsg(r)));
  return r.json();
}
async function githubDelete(path, sha, message, env) {
  const r = await fetch(ghUrl(path), { method: 'DELETE', headers: ghHeaders(env), body: JSON.stringify({ message, branch: BRANCH, sha }) });
  if (r.status === 404) return;
  if (!r.ok) throw new HttpError(r.status === 409 || r.status === 422 ? r.status : 502, 'گیت‌هاب: ' + (await safeMsg(r)));
}
async function githubSha(path, env) {
  const r = await fetch(ghUrl(path) + '?ref=' + BRANCH, { headers: ghHeaders(env) });
  if (!r.ok) throw new HttpError(502, 'فایل در گیت‌هاب پیدا نشد.');
  return (await r.json()).sha;
}
async function safeMsg(r) { try { return (await r.json()).message || String(r.status); } catch { return String(r.status); } }

// ───────────────────────── کمکی‌ها ─────────────────────────

function stamp() {
  const d = new Date(), p = (n) => String(n).padStart(2, '0');
  return `${d.getUTCFullYear()}${p(d.getUTCMonth() + 1)}${p(d.getUTCDate())}-${p(d.getUTCHours())}${p(d.getUTCMinutes())}${p(d.getUTCSeconds())}`;
}
function newId() {
  const a = new Uint8Array(10); crypto.getRandomValues(a);
  return [...a].map((b) => b.toString(36).padStart(2, '0')).join('').slice(0, 20);
}
async function sha256Hex(bytes) {
  const h = new Uint8Array(await crypto.subtle.digest('SHA-256', bytes));
  return [...h].map((b) => b.toString(16).padStart(2, '0')).join('');
}
function decodeBase64(s) {
  try { return b64ToBytes(s); } catch { throw new HttpError(400, 'محتوای فایل (Base64) نامعتبر است.'); }
}
function b64ToBytes(s) { const bin = atob(s); const a = new Uint8Array(bin.length); for (let i = 0; i < bin.length; i++) a[i] = bin.charCodeAt(i); return a; }
function bytesToB64(a) { let s = ''; for (let i = 0; i < a.length; i += 0x8000) s += String.fromCharCode.apply(null, a.subarray(i, i + 0x8000)); return btoa(s); }
function b64urlToBytes(s) { return b64ToBytes(s.replace(/-/g, '+').replace(/_/g, '/') + '==='.slice((s.length + 3) % 4)); }
function bytesToB64url(a) { return bytesToB64(a).replace(/\+/g, '-').replace(/\//g, '_').replace(/=+$/, ''); }
