/**
 * ورکر کلودفلر برای «مایکروسافت ترنسلیتور» (Azure AI Translator v3).
 *
 * برنامه همان درخواست Azure را به این ورکر می‌فرستد؛ کلید واقعی فقط این‌جا (در Secret) می‌ماند و در برنامه نیست.
 *
 * Secretها (با wrangler secret put … یا از داشبورد Cloudflare ← Settings ← Variables):
 *   MS_KEY     کلید منبع Azure Translator                 (لازم)
 *   MS_REGION  ناحیهٔ منبع، مثلاً westeurope               (برای منبع global لازم نیست)
 *   APP_TOKEN  یک رمز دلخواه؛ همان را در برنامه به‌جای «کلید Azure» بنویسید تا فقط برنامهٔ شما بتواند استفاده کند (پیشنهاد می‌شود)
 *   MAX_CHARS_PER_DAY  اختیاری؛ سقف نویسهٔ روزانهٔ کل ورکر (نیازمند اتصال KV به نام QUOTA)
 *   RATE_LIMITER  اختیاری؛ اتصال Rate Limiting (در wrangler.toml) برای محدودکردن درخواست‌ها به‌ازای هر IP
 *   ALLOW_ORIGIN  اختیاری؛ فقط اگر از مرورگر صدا می‌زنید (برنامهٔ اندروید لازم ندارد)
 */
const UPSTREAM = "https://api.cognitive.microsofttranslator.com/translate";
const MAX_BODY = 60_000;                       // سقف Azure برای هر درخواست حدود ۵۰ هزار نویسه است
const ALLOWED_QUERY = ["api-version", "from", "to", "textType"];

function json(obj, status = 200, extra = {}) {
  return new Response(JSON.stringify(obj), {
    status,
    headers: { "Content-Type": "application/json; charset=UTF-8", ...extra },
  });
}

/** مقایسهٔ رمز بدون تفاوت زمانی (جلوگیری از حدس‌زدن حرف‌به‌حرف). */
function sameToken(a, b) {
  const x = new TextEncoder().encode(a || "");
  const y = new TextEncoder().encode(b || "");
  if (x.length !== y.length) return false;
  let diff = 0;
  for (let i = 0; i < x.length; i++) diff |= x[i] ^ y[i];
  return diff === 0;
}

export default {
  async fetch(request, env) {
    const cors = env.ALLOW_ORIGIN
      ? {
          "Access-Control-Allow-Origin": env.ALLOW_ORIGIN,
          "Access-Control-Allow-Headers": "Content-Type, Ocp-Apim-Subscription-Key",
          "Access-Control-Allow-Methods": "POST, OPTIONS",
        }
      : {};

    if (request.method === "OPTIONS") return new Response(null, { status: 204, headers: cors });

    const url = new URL(request.url);
    if (url.pathname !== "/" && url.pathname !== "/translate") return json({ error: { code: 404, message: "Not found" } }, 404, cors);

    // بررسی سلامت: بدون هیچ درخواست به Azure
    if (request.method === "GET") return json({ ok: true, configured: Boolean(env.MS_KEY) }, 200, cors);
    if (request.method !== "POST") return json({ error: { code: 405, message: "Use POST" } }, 405, cors);

    if (!env.MS_KEY) return json({ error: { code: 500, message: "MS_KEY is not set on the worker" } }, 500, cors);

    if (env.APP_TOKEN) {
      const given = request.headers.get("Ocp-Apim-Subscription-Key") || (request.headers.get("Authorization") || "").replace(/^Bearer\s+/i, "");
      if (!sameToken(given, env.APP_TOKEN)) return json({ error: { code: 401, message: "Invalid token" } }, 401, cors);
    }

    // محدودیت نرخ به‌ازای IP (اگر اتصال RATE_LIMITER تعریف شده باشد)
    if (env.RATE_LIMITER) {
      const ip = request.headers.get("CF-Connecting-IP") || "unknown";
      const { success } = await env.RATE_LIMITER.limit({ key: ip });
      if (!success) return json({ error: { code: 429, message: "Too many requests; rate limit" } }, 429, cors);
    }

    const body = await request.text();
    if (!body || body.length > MAX_BODY) return json({ error: { code: 413, message: "Body is empty or too large" } }, 413, cors);

    // سقف نویسهٔ روزانه (اگر KV به نام QUOTA و MAX_CHARS_PER_DAY تعریف شده باشد)
    const dayKey = "chars:" + new Date().toISOString().slice(0, 10);
    const maxDay = Number(env.MAX_CHARS_PER_DAY || 0);
    if (env.QUOTA && maxDay > 0) {
      const used = Number((await env.QUOTA.get(dayKey)) || 0);
      if (used + body.length > maxDay) return json({ error: { code: 429, message: "Daily quota reached; limit" } }, 429, cors);
      await env.QUOTA.put(dayKey, String(used + body.length), { expirationTtl: 172800 });
    }

    const target = new URL(UPSTREAM);
    for (const k of ALLOWED_QUERY) if (url.searchParams.has(k)) target.searchParams.set(k, url.searchParams.get(k));
    if (!target.searchParams.has("api-version")) target.searchParams.set("api-version", "3.0");
    if (!target.searchParams.has("to")) return json({ error: { code: 400, message: "Missing 'to'" } }, 400, cors);

    const headers = {
      "Content-Type": "application/json; charset=UTF-8",
      "Ocp-Apim-Subscription-Key": env.MS_KEY,
    };
    if (env.MS_REGION) headers["Ocp-Apim-Subscription-Region"] = env.MS_REGION;

    let upstream;
    try {
      upstream = await fetch(target.toString(), { method: "POST", headers, body });
    } catch (e) {
      return json({ error: { code: 502, message: "Upstream unreachable" } }, 502, cors);
    }
    // پاسخ Azure همان‌طور که هست برمی‌گردد (برنامه همان قالب را می‌خواند)
    return new Response(upstream.body, {
      status: upstream.status,
      headers: { "Content-Type": "application/json; charset=UTF-8", ...cors },
    });
  },
};
