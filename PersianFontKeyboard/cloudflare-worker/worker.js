// ─────────────────────────────────────────────────────────────────────────────
// Cloudflare Worker «دبیره ایرانی» — آپلود + حذف + مدیریت پوشه/PDF در مخزن گیت‌هاب + ترجمهٔ آنلاین تقریبی
//
// توکن گیت‌هاب فقط اینجا (به‌صورت Secret) نگه‌داری می‌شود و هرگز در اپ نیست.
// عملیات حساس (حذف، ساخت پوشه، آپلود PDF) با «توکن ورود Firebase» کاربر احراز هویت می‌شوند:
//   • امضای توکن با کلیدهای عمومی گوگل بررسی می‌شود؛
//   • ادمین بودن = وجود سند admins/{uid} در Firestore (با همان توکن کاربر خوانده می‌شود)؛
//   • حذف دیکشنریِ خود کاربر فقط وقتی مجاز است که سند dictionaries/{fileId} مال خودش باشد
//     و githubPath آن سند دقیقاً با مسیر درخواستی برابر باشد.
//
// Secret لازم:   GITHUB_TOKEN   (Fine-grained یا Classic با دسترسی Contents: Read & Write روی همین مخزن)
// Variables اختیاری: GITHUB_OWNER, GITHUB_REPO, GITHUB_BRANCH, FIREBASE_PROJECT_ID, AI_MODEL
// Binding لازم برای «ترجمهٔ آنلاین تقریبی»: Workers AI با نام  AI
//   (Worker ← Settings ← Bindings ← Add ← Workers AI ← Variable name: AI)
// ─────────────────────────────────────────────────────────────────────────────

const DEFAULTS = {
  owner: "ssanssak-hub",
  repo: "Ancient-Iranian-script-download-",
  projectId: "dabireiranidictionary",
};

const DICT_ROOT = "dictionaries/Languages";
const BOOKS_ROOT = "books/languages";
const MAX_FILE_BASE64 = 36 * 1024 * 1024; // ≈ ۲۶ مگابایت فایل خام
const AI_MODEL_DEFAULT = "@cf/meta/llama-3.3-70b-instruct-fp8-fast";

const CORS = {
  "Access-Control-Allow-Origin": "*",
  "Access-Control-Allow-Methods": "POST, OPTIONS",
  "Access-Control-Allow-Headers": "Content-Type",
};

class HttpError extends Error {
  constructor(status, message) {
    super(message);
    this.status = status;
  }
}

const json = (obj, status = 200) =>
  new Response(JSON.stringify(obj), {
    status,
    headers: { "Content-Type": "application/json; charset=utf-8", ...CORS },
  });

export default {
  async fetch(request, env) {
    if (request.method === "OPTIONS") return new Response(null, { status: 204, headers: CORS });
    if (request.method !== "POST") return json({ success: false, message: "Method not allowed", version: "v3-commit" }, 405);

    try {
      let body;
      try {
        body = await request.json();
      } catch {
        throw new HttpError(400, "بدنهٔ درخواست JSON معتبر نیست.");
      }
      const action = body.action || "upload"; // بدون action = همان آپلود قدیمیِ اپ

      // ترجمهٔ آنلاین به توکن گیت‌هاب نیاز ندارد؛ بقیهٔ عملیات دارند.
      if (action !== "translate-ancient" && !env.GITHUB_TOKEN) {
        throw new HttpError(500, "GITHUB_TOKEN روی Worker تنظیم نشده است.");
      }

      switch (action) {
        case "upload":
          return json(await legacyUpload(env, body));
        case "delete-dictionary":
          return json(await deleteDictionary(env, body));
        case "admin-mkdir":
          return json(await adminMkdir(env, body));
        case "admin-upload-pdf":
          return json(await adminUploadPdf(env, body));
        case "admin-delete":
          return json(await adminDelete(env, body));
        case "translate-ancient":
          return json(await translateAncient(env, body));
        default:
          throw new HttpError(400, "عملیات ناشناخته: " + action);
      }
    } catch (e) {
      const status = e instanceof HttpError ? e.status : 500;
      return json({ success: false, message: e.message || "خطای ناشناخته" }, status);
    }
  },
};

// ───────────────────────── تنظیمات و ابزارها ─────────────────────────

const cfg = (env) => ({
  owner: env.GITHUB_OWNER || DEFAULTS.owner,
  repo: env.GITHUB_REPO || DEFAULTS.repo,
  projectId: env.FIREBASE_PROJECT_ID || DEFAULTS.projectId,
});

/** یک بخش از مسیر باید ساده باشد: بدون / \ .. و نویسهٔ کنترلی. */
function safeSegment(s, what) {
  if (typeof s !== "string") throw new HttpError(400, `${what} نامعتبر است.`);
  const t = s.trim();
  if (!t || t.length > 120 || t === "." || t === ".." || /[\\/\u0000-\u001f]/.test(t)) {
    throw new HttpError(400, `${what} نامعتبر است.`);
  }
  return t;
}

const encodePath = (p) => p.split("/").map(encodeURIComponent).join("/");

async function gh(env, method, path, body) {
  const { owner, repo } = cfg(env);
  const res = await fetch(`https://api.github.com/repos/${owner}/${repo}${path}`, {
    method,
    headers: {
      Authorization: `Bearer ${env.GITHUB_TOKEN}`,
      Accept: "application/vnd.github+json",
      "X-GitHub-Api-Version": "2022-11-28",
      "User-Agent": "dabireh-irani-worker",
      ...(body ? { "Content-Type": "application/json" } : {}),
    },
    body: body ? JSON.stringify(body) : undefined,
  });
  const text = await res.text();
  let data = null;
  try {
    data = text ? JSON.parse(text) : null;
  } catch {
    /* ignore */
  }
  return { ok: res.ok, status: res.status, data };
}

let branchCache = null;
async function getBranch(env) {
  if (env.GITHUB_BRANCH) return env.GITHUB_BRANCH;
  if (branchCache) return branchCache;
  const r = await gh(env, "GET", "");
  if (!r.ok) throw new HttpError(502, "خواندن مشخصات مخزن ناموفق بود: " + (r.data?.message || r.status));
  branchCache = r.data.default_branch || "main";
  return branchCache;
}

async function rawUrl(env, path) {
  const { owner, repo } = cfg(env);
  return `https://raw.githubusercontent.com/${owner}/${repo}/${encodeURIComponent(await getBranch(env))}/${encodePath(path)}`;
}

/** ساخت فایل جدید؛ اگر وجود داشته باشد خطای ۴۰۹ می‌دهد (روی فایل موجود بازنویسی نمی‌شود). */
async function createFile(env, path, contentBase64, message) {
  const branch = await getBranch(env);
  const exists = await gh(env, "GET", `/contents/${encodePath(path)}?ref=${encodeURIComponent(branch)}`);
  if (exists.ok) throw new HttpError(409, "فایلی با همین نام وجود دارد.");
  if (exists.status !== 404) throw new HttpError(502, "بررسی فایل ناموفق بود: " + (exists.data?.message || exists.status));
  const r = await gh(env, "PUT", `/contents/${encodePath(path)}`, { message, content: contentBase64, branch });
  if (!r.ok) throw new HttpError(502, r.data?.message || `خطای گیت‌هاب (${r.status})`);
  return rawUrl(env, path);
}

/** همهٔ مسیرهای داده‌شده (که واقعاً وجود دارند) را در «یک کامیت» حذف می‌کند. تعداد حذف‌شده را برمی‌گرداند. */
async function commitDeletes(env, wanted, message) {
  const branch = await getBranch(env);
  const ref = await gh(env, "GET", `/git/ref/heads/${encodeURIComponent(branch)}`);
  if (!ref.ok) throw new HttpError(502, "شاخهٔ مخزن پیدا نشد.");
  const headSha = ref.data.object.sha;
  const commit = await gh(env, "GET", `/git/commits/${headSha}`);
  if (!commit.ok) throw new HttpError(502, "خواندن کامیت ناموفق بود.");
  const baseTree = commit.data.tree.sha;

  const tree = await gh(env, "GET", `/git/trees/${baseTree}?recursive=1`);
  if (!tree.ok) throw new HttpError(502, "خواندن درخت مخزن ناموفق بود.");
  const existing = new Set(tree.data.tree.filter((t) => t.type === "blob").map((t) => t.path));
  const toDelete = [...wanted].filter((p) => existing.has(p));
  if (toDelete.length === 0) return { deleted: 0, treeTruncated: !!tree.data.truncated };

  const newTree = await gh(env, "POST", "/git/trees", {
    base_tree: baseTree,
    tree: toDelete.map((path) => ({ path, mode: "100644", type: "blob", sha: null })),
  });
  if (!newTree.ok) throw new HttpError(502, "ساخت درخت جدید ناموفق بود: " + (newTree.data?.message || newTree.status));
  const newCommit = await gh(env, "POST", "/git/commits", {
    message,
    tree: newTree.data.sha,
    parents: [headSha],
  });
  if (!newCommit.ok) throw new HttpError(502, "ساخت کامیت ناموفق بود: " + (newCommit.data?.message || newCommit.status));
  const upd = await gh(env, "PATCH", `/git/refs/heads/${encodeURIComponent(branch)}`, { sha: newCommit.data.sha });
  if (!upd.ok) throw new HttpError(502, "به‌روزرسانی شاخه ناموفق بود: " + (upd.data?.message || upd.status));
  return { deleted: toDelete.length, treeTruncated: !!tree.data.truncated };
}

/** همهٔ فایل‌های زیر یک پوشه (بازگشتی). */
async function listBlobsUnder(env, folder) {
  const branch = await getBranch(env);
  const tree = await gh(env, "GET", `/git/trees/${encodeURIComponent(branch)}?recursive=1`);
  if (!tree.ok) throw new HttpError(502, "خواندن درخت مخزن ناموفق بود.");
  const prefix = folder.replace(/\/+$/, "") + "/";
  return tree.data.tree.filter((t) => t.type === "blob" && t.path.startsWith(prefix)).map((t) => t.path);
}

// ───────────────────────── احراز هویت Firebase ─────────────────────────

const b64uToBytes = (s) => {
  s = s.replace(/-/g, "+").replace(/_/g, "/");
  while (s.length % 4) s += "=";
  const bin = atob(s);
  const out = new Uint8Array(bin.length);
  for (let i = 0; i < bin.length; i++) out[i] = bin.charCodeAt(i);
  return out;
};
const b64uToJson = (s) => JSON.parse(new TextDecoder().decode(b64uToBytes(s)));

async function verifyIdToken(env, idToken) {
  if (typeof idToken !== "string" || idToken.split(".").length !== 3) {
    throw new HttpError(401, "توکن ورود ارسال نشده است؛ دوباره وارد حساب شوید.");
  }
  const [h, p, s] = idToken.split(".");
  let header, payload;
  try {
    header = b64uToJson(h);
    payload = b64uToJson(p);
  } catch {
    throw new HttpError(401, "توکن ورود نامعتبر است.");
  }
  const { projectId } = cfg(env);
  if (header.alg !== "RS256" || !header.kid) throw new HttpError(401, "توکن ورود نامعتبر است.");

  const jwksRes = await fetch(
    "https://www.googleapis.com/service_accounts/v1/jwk/securetoken@system.gserviceaccount.com",
    { cf: { cacheTtl: 3600, cacheEverything: true } }
  );
  if (!jwksRes.ok) throw new HttpError(502, "دریافت کلیدهای گوگل ناموفق بود.");
  const jwk = (await jwksRes.json()).keys.find((k) => k.kid === header.kid);
  if (!jwk) throw new HttpError(401, "توکن ورود نامعتبر است.");

  const key = await crypto.subtle.importKey(
    "jwk",
    jwk,
    { name: "RSASSA-PKCS1-v1_5", hash: "SHA-256" },
    false,
    ["verify"]
  );
  const ok = await crypto.subtle.verify(
    "RSASSA-PKCS1-v1_5",
    key,
    b64uToBytes(s),
    new TextEncoder().encode(`${h}.${p}`)
  );
  const now = Math.floor(Date.now() / 1000);
  if (
    !ok ||
    payload.aud !== projectId ||
    payload.iss !== `https://securetoken.google.com/${projectId}` ||
    !payload.sub ||
    payload.exp < now ||
    payload.iat > now + 300
  ) {
    throw new HttpError(401, "توکن ورود معتبر نیست یا منقضی شده؛ دوباره وارد حساب شوید.");
  }
  return payload.sub;
}

/** خواندن یک سند Firestore با توکن خودِ کاربر (قوانین Firestore تصمیم می‌گیرند). */
async function fsGet(env, idToken, docPath) {
  const { projectId } = cfg(env);
  const res = await fetch(
    `https://firestore.googleapis.com/v1/projects/${projectId}/databases/(default)/documents/${docPath}`,
    { headers: { Authorization: `Bearer ${idToken}` } }
  );
  if (res.status === 404 || res.status === 403) return null;
  if (!res.ok) throw new HttpError(502, "خواندن از Firestore ناموفق بود (" + res.status + ").");
  return res.json();
}

const strField = (doc, name) => doc?.fields?.[name]?.stringValue ?? "";

async function requireAdmin(env, body) {
  const uid = await verifyIdToken(env, body.idToken);
  const adminDoc = await fsGet(env, body.idToken, `admins/${uid}`);
  if (!adminDoc) throw new HttpError(403, "این عملیات فقط برای ادمین مجاز است.");
  return uid;
}

// ───────────────────────── عملیات ─────────────────────────

/** آپلود قدیمیِ دیکشنری: dictionaries/Languages/[زبان]/[کاربر]/[فایل] */
async function legacyUpload(env, body) {
  const lang = safeSegment(body.languageName, "نام زبان");
  const user = safeSegment(body.userName, "نام کاربر");
  const file = safeSegment(body.fileName, "نام فایل");
  const b64 = body.fileContentBase64;
  if (typeof b64 !== "string" || !b64) throw new HttpError(400, "محتوای فایل خالی است.");
  if (b64.length > MAX_FILE_BASE64) throw new HttpError(413, "فایل بیش از حد بزرگ است.");
  const path = `${DICT_ROOT}/${lang}/${user}/${file}`;
  const url = await createFile(env, path, b64, `Add dictionary: ${path}`);
  return { success: true, downloadUrl: url, path };
}

/**
 * حذف فایل‌های یک دیکشنریِ منتشرشده: فایل اصلی + نسخه‌های قدیمیِ همان نام + صوت‌های مجزای همان نسخه‌ها.
 * مجاز برای: ادمین، یا سازندهٔ سند (authorId) به‌شرط برابر بودن githubPath سند با مسیر درخواستی.
 */
async function deleteDictionary(env, body) {
  const uid = await verifyIdToken(env, body.idToken);
  const path = String(body.path || "");
  const fileId = String(body.fileId || "");
  const parts = path.split("/");
  if (!path.startsWith(DICT_ROOT + "/") || parts.length !== 5 || parts.some((x) => !x || x === "..")) {
    throw new HttpError(400, "مسیر دیکشنری نامعتبر است.");
  }

  const isAdmin = !!(await fsGet(env, body.idToken, `admins/${uid}`));
  if (!isAdmin) {
    if (!/^[0-9a-f-]{36}$/.test(fileId)) throw new HttpError(400, "شناسهٔ فایل نامعتبر است.");
    const doc = await fsGet(env, body.idToken, `dictionaries/${fileId}`);
    if (!doc || strField(doc, "authorId") !== uid || strField(doc, "githubPath") !== path) {
      throw new HttpError(403, "فقط سازندهٔ فایل می‌تواند آن را حذف کند.");
    }
  }

  const dir = parts.slice(0, 4).join("/");
  const name = parts[4];
  const branch = await getBranch(env);
  const listing = await gh(env, "GET", `/contents/${encodePath(dir)}?ref=${encodeURIComponent(branch)}`);
  if (listing.status === 404) return { success: true, deleted: 0 };
  if (!listing.ok || !Array.isArray(listing.data)) throw new HttpError(502, "خواندن پوشهٔ گیت‌هاب ناموفق بود.");
  const names = listing.data.filter((x) => x.type === "file").map((x) => x.name);

  const m = name.match(/^(.*)_(\d{8}_\d{6})\.[A-Za-z0-9]+$/);
  const wanted = new Set([path]);
  if (m) {
    const prefix = m[1];
    const stamps = new Set([m[2]]);
    const versionRe = new RegExp("^" + prefix.replace(/[.*+?^${}()|[\]\\]/g, "\\$&") + "_(\\d{8}_\\d{6})\\.(json|sqlite|csv)$");
    for (const n of names) {
      const vm = n.match(versionRe);
      if (vm) {
        stamps.add(vm[1]);
        wanted.add(`${dir}/${n}`);
      }
    }
    for (const n of names) {
      for (const st of stamps) {
        if (n.includes("_" + st + "_")) wanted.add(`${dir}/${n}`); // صوت‌های مجزا: <پیشوند>_<stamp>_NNNN.ext
      }
    }
  }
  const r = await commitDeletes(env, wanted, `Remove dictionary: ${path}`);
  return { success: true, deleted: r.deleted };
}

/** ساخت پوشه: گیت‌هاب پوشهٔ خالی ندارد؛ یک فایل .gitkeep ساخته می‌شود. */
async function adminMkdir(env, body) {
  await requireAdmin(env, body);
  const folder = safeSegment(body.folder, "نام پوشه");
  const parentRaw = String(body.parent || "").replace(/^\/+|\/+$/g, "");
  const parent = parentRaw ? parentRaw.split("/").map((s) => safeSegment(s, "مسیر والد")).join("/") : "";
  const path = [BOOKS_ROOT, parent, folder, ".gitkeep"].filter(Boolean).join("/");
  await createFile(env, path, "Cg==", `Create folder: ${path.replace(/\/\.gitkeep$/, "")}`);
  return { success: true };
}

/** آپلود PDF در books/languages/[پوشه]/[فایل].pdf (فقط ادمین؛ روی فایل موجود بازنویسی نمی‌شود). */
async function adminUploadPdf(env, body) {
  await requireAdmin(env, body);
  const folderRaw = String(body.folder || "").replace(/^\/+|\/+$/g, "");
  const folder = folderRaw ? folderRaw.split("/").map((s) => safeSegment(s, "مسیر پوشه")).join("/") : "";
  const file = safeSegment(body.fileName, "نام فایل");
  if (!/\.pdf$/i.test(file)) throw new HttpError(400, "فقط فایل PDF قابل‌آپلود است.");
  const b64 = body.fileContentBase64;
  if (typeof b64 !== "string" || !b64) throw new HttpError(400, "محتوای فایل خالی است.");
  if (b64.length > MAX_FILE_BASE64) throw new HttpError(413, "فایل بیش از حد بزرگ است.");
  const path = [BOOKS_ROOT, folder, file].filter(Boolean).join("/");
  const url = await createFile(env, path, b64, `Add book: ${path}`);
  return { success: true, downloadUrl: url, path };
}

/** حذف یک فایل یا (با recursive) کل یک پوشه؛ فقط زیر books/languages یا dictionaries/Languages. */
async function adminDelete(env, body) {
  await requireAdmin(env, body);
  const path = String(body.path || "").replace(/^\/+|\/+$/g, "");
  const parts = path.split("/");
  const underBooks = path.startsWith(BOOKS_ROOT + "/");
  const underDicts = path.startsWith(DICT_ROOT + "/");
  if (!(underBooks || underDicts) || parts.some((x) => !x || x === "." || x === "..")) {
    throw new HttpError(400, "مسیر مجاز نیست.");
  }
  const wanted = body.recursive ? new Set(await listBlobsUnder(env, path)) : new Set([path]);
  const r = await commitDeletes(env, wanted, `Remove: ${path}`);
  return { success: true, deleted: r.deleted };
}

/**
 * ترجمهٔ تقریبیِ متن دبیره‌های باستانی با مدل زبانی (Workers AI).
 * فقط برای کاربر وارد‌شده (توکن Firebase) تا هزینه/سوءاستفاده کنترل شود. هیچ داده‌ای ذخیره نمی‌شود.
 */
async function translateAncient(env, body) {
  await verifyIdToken(env, body.idToken);
  if (!env.AI) throw new HttpError(500, "Workers AI به Worker وصل نشده است (Binding با نام AI).");

  const clip = (v, n) => String(v ?? "").replace(/[\u0000-\u0008\u000b\u000c\u000e-\u001f]/g, "").trim().slice(0, n);
  const text = clip(body.text, 400);
  const translit = clip(body.translit, 400);
  const script = clip(body.script, 60);
  const language = clip(body.language, 100);
  if (!text) throw new HttpError(400, "متن خالی است.");

  const system =
    "You are a careful philologist of Old and Middle Iranian languages (Old Persian, Avestan, Parthian, " +
    "Middle Persian/Pahlavi, Manichaean, Imperial Aramaic). Translate the given text into Persian and English " +
    "as well as you can. The Latin transliteration is automatic and approximate: signs may be ambiguous. " +
    "NEVER invent words or meanings. If you are not reasonably sure, say so inside the translation " +
    "(e.g. \"نامطمئن\" / \"uncertain\") and translate only what you can. " +
    "Reply with ONLY a JSON object: {\"persian\": string, \"english\": string, \"confidence\": \"low\"|\"medium\"|\"high\"}.";
  const user =
    `Script: ${script}\nLanguage: ${language}\nText: ${text}\nTransliteration: ${translit || "(none)"}`;

  let result;
  try {
    result = await env.AI.run(env.AI_MODEL || AI_MODEL_DEFAULT, {
      messages: [
        { role: "system", content: system },
        { role: "user", content: user },
      ],
      max_tokens: 600,
      temperature: 0.2,
    });
  } catch (e) {
    throw new HttpError(502, "سرویس هوش مصنوعی پاسخ نداد: " + (e.message || e));
  }

  const resp = result?.response;
  let obj = null;
  if (resp && typeof resp === "object") obj = resp;
  else {
    const raw = String(resp ?? "");
    const a = raw.indexOf("{");
    const b = raw.lastIndexOf("}");
    if (a >= 0 && b > a) {
      try {
        obj = JSON.parse(raw.slice(a, b + 1));
      } catch {
        /* ignore */
      }
    }
    if (!obj) obj = { persian: raw, english: "", confidence: "low" };
  }
  const conf = ["low", "medium", "high"].includes(String(obj.confidence).toLowerCase())
    ? String(obj.confidence).toLowerCase()
    : "low";
  return {
    success: true,
    persian: clip(obj.persian, 1500),
    english: clip(obj.english, 1500),
    confidence: conf,
  };
}