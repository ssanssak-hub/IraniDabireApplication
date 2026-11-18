// ربات مرکزی ایموجی دبیره‌ی ایرانی — Cloudflare Worker + R2 + KV
//
// کار: اپ فقط «نام پک» را می‌فرستد؛ سرور (با توکن ربات که فقط اینجا هست) پک تلگرام را می‌گیرد،
// فایل‌ها را یک بار در R2 کش می‌کند و بعد از آن همهٔ کاربران از کش می‌گیرند (بدون درخواست به تلگرام).
// فایل‌ها «تنبل» گرفته می‌شوند (هر فایل در درخواست خودش) تا از سقف subrequest رد نشود.
//
// مسیرها:
//   GET /v1/health                 → "ok"
//   GET /v1/pack/<id>              → {id,title,tag,items:[{i,file,ext,anim,emoji}]}
//   GET /v1/file/<id>/<index>      → خود فایل (tgs / webm / webp)
//
// تنظیمات (wrangler secret / vars):
//   BOT_TOKEN   (secret، لازم)    توکن ربات از @BotFather
//   APP_KEY     (secret، اختیاری) اگر بگذارید، اپ باید هدر X-App-Key را بفرستد
//   ALLOW_REGEX (var، اختیاری)    فقط شناسهٔ پک‌هایی که با این regex بخوانند مجازند (مثلاً ^(ir_|persian)).
//   BLOCK_LIST  (var، اختیاری)    شناسه‌های ممنوع، با کاما جدا

const ID_RE = /^[A-Za-z0-9_]{1,64}$/;
const MAX_ITEMS = 120;            // سقف ایموجی در هر پک
const MAX_FILE = 2 * 1024 * 1024; // سقف حجم هر فایل
const META_TTL = 24 * 3600 * 1000; // هر ۲۴ ساعت فهرست پک از تلگرام تازه می‌شود
// سقف «کش‌نخورده»ها (درخواست واقعی به تلگرام) برای هر IP در ساعت؛ فهرست پک و فایل جدا شمرده می‌شوند:
// یک پک ۱۲۰تایی در اولین دریافت ۱ درخواست فهرست + ۱۲۰ درخواست فایل مصرف می‌کند، پس سقف فایل باید بزرگ‌تر باشد.
const META_MISS_PER_HOUR = 30;
const FILE_MISS_PER_HOUR = 600;

const MIME = { tgs: "application/gzip", webm: "video/webm", webp: "image/webp" };

class HttpError extends Error {
  constructor(status, message) { super(message); this.status = status; }
}

const json = (obj, status = 200, extra = {}) =>
  new Response(JSON.stringify(obj), {
    status,
    headers: { "content-type": "application/json; charset=utf-8", ...extra },
  });

export default {
  async fetch(req, env) {
    try {
      if (req.method !== "GET") throw new HttpError(405, "method not allowed");
      const url = new URL(req.url);
      const path = url.pathname;

      if (path === "/v1/health") return new Response("ok");
      authorize(req, env);

      let m = path.match(/^\/v1\/pack\/([^/]+)$/);
      if (m) return await packRoute(req, env, checkId(m[1], env));

      m = path.match(/^\/v1\/file\/([^/]+)\/(\d{1,3})$/);
      if (m) return await fileRoute(req, env, checkId(m[1], env), parseInt(m[2], 10));

      throw new HttpError(404, "not found");
    } catch (e) {
      if (e instanceof HttpError) return json({ error: e.message }, e.status);
      return json({ error: "server error" }, 500); // هرگز جزئیات داخلی (و توکن) را برنگردانید
    }
  },
};

// ---------------------------------------------------------------- امنیت

function authorize(req, env) {
  if (!env.APP_KEY) return;
  const got = req.headers.get("X-App-Key") || "";
  if (!safeEqual(got, env.APP_KEY)) throw new HttpError(401, "unauthorized");
}

function safeEqual(a, b) {
  if (a.length !== b.length) return false;
  let r = 0;
  for (let i = 0; i < a.length; i++) r |= a.charCodeAt(i) ^ b.charCodeAt(i);
  return r === 0;
}

function checkId(raw, env) {
  if (!ID_RE.test(raw)) throw new HttpError(400, "bad pack id");
  const id = raw.toLowerCase();
  const blocked = (env.BLOCK_LIST || "").split(",").map((s) => s.trim().toLowerCase()).filter(Boolean);
  if (blocked.includes(id)) throw new HttpError(403, "pack not allowed");
  if (env.ALLOW_REGEX) {
    let re;
    try { re = new RegExp(env.ALLOW_REGEX, "i"); } catch { re = null; }
    if (re && !re.test(id)) throw new HttpError(403, "pack not allowed");
  }
  return id;
}

// فقط درخواست‌هایی که واقعاً به تلگرام می‌روند شمرده می‌شوند؛ خواندن از کش آزاد است.
async function limitMiss(req, env, kind) {
  if (!env.KV) return;
  const ip = req.headers.get("CF-Connecting-IP") || "unknown";
  const key = `rl:${kind}:${ip}:${new Date().toISOString().slice(0, 13)}`;
  const cap = kind === "meta" ? META_MISS_PER_HOUR : FILE_MISS_PER_HOUR;
  const n = parseInt((await env.KV.get(key)) || "0", 10);
  if (n >= cap) throw new HttpError(429, "too many requests, try later");
  await env.KV.put(key, String(n + 1), { expirationTtl: 3700 });
}

// ---------------------------------------------------------------- تلگرام

async function tg(env, method, params) {
  if (!env.BOT_TOKEN) throw new HttpError(500, "server is not configured");
  const res = await fetch(`https://api.telegram.org/bot${env.BOT_TOKEN}/${method}?` + new URLSearchParams(params));
  let body;
  try { body = await res.json(); } catch { throw new HttpError(502, "telegram error"); }
  return body;
}

async function sha1hex(text) {
  const buf = await crypto.subtle.digest("SHA-1", new TextEncoder().encode(text));
  return [...new Uint8Array(buf)].map((b) => b.toString(16).padStart(2, "0")).join("");
}

async function getMeta(req, env, id, force = false) {
  const key = `meta/${id}.json`;
  const obj = await env.PACKS.get(key);
  let meta = obj ? await obj.json() : null;
  if (meta && !force && Date.now() - meta.fetchedAt < META_TTL) return meta;

  await limitMiss(req, env, "meta");
  const set = await tg(env, "getStickerSet", { name: id });
  if (!set.ok) {
    if (meta) return meta; // تلگرام در دسترس نبود؛ نسخهٔ کش‌شده بهتر از هیچ
    throw new HttpError(404, "pack not found");
  }
  const stickers = set.result.stickers.slice(0, MAX_ITEMS);
  const items = stickers.map((s, i) => ({
    i,
    fid: s.file_id,
    uid: s.file_unique_id,
    anim: !!(s.is_animated || s.is_video),
    ext: s.is_animated ? "tgs" : s.is_video ? "webm" : "webp",
    emoji: s.emoji || "🙂",
  }));
  const tag = await sha1hex(items.map((x) => x.uid).join(","));
  meta = { id, title: set.result.title || id, tag, fetchedAt: Date.now(), items };
  await env.PACKS.put(key, JSON.stringify(meta));
  return meta;
}

// ---------------------------------------------------------------- مسیرها

async function packRoute(req, env, id) {
  const meta = await getMeta(req, env, id);
  return json(
    {
      id: meta.id,
      title: meta.title,
      tag: meta.tag,
      items: meta.items.map((x) => ({ i: x.i, file: `/v1/file/${meta.id}/${x.i}`, ext: x.ext, anim: x.anim, emoji: x.emoji })),
    },
    200,
    { "cache-control": "public, max-age=300" }
  );
}

async function fileRoute(req, env, id, index) {
  let meta = await getMeta(req, env, id);
  let it = meta.items[index];
  if (!it) throw new HttpError(404, "no such item");

  const rkey = () => `files/${meta.id}/${it.uid}.${it.ext}`;
  const headers = { "content-type": MIME[it.ext] || "application/octet-stream", "cache-control": "public, max-age=31536000, immutable" };

  const cached = await env.PACKS.get(rkey());
  if (cached) return new Response(cached.body, { headers });

  await limitMiss(req, env, "file");
  let info = await tg(env, "getFile", { file_id: it.fid });
  if (!info.ok) {
    // file_id کهنه شده؛ یک بار فهرست را تازه کن
    meta = await getMeta(req, env, id, true);
    it = meta.items[index];
    if (!it) throw new HttpError(404, "no such item");
    info = await tg(env, "getFile", { file_id: it.fid });
    if (!info.ok) throw new HttpError(502, "telegram error");
  }
  const res = await fetch(`https://api.telegram.org/file/bot${env.BOT_TOKEN}/${info.result.file_path}`);
  if (!res.ok) throw new HttpError(502, "telegram error");
  const buf = await res.arrayBuffer();
  if (buf.byteLength > MAX_FILE) throw new HttpError(413, "file too large");
  await env.PACKS.put(rkey(), buf, { httpMetadata: { contentType: headers["content-type"] } });
  return new Response(buf, { headers });
}
