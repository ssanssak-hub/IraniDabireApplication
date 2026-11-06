// Vercel serverless function: /api/translate-ai
// اپ فقط توکن ورود Firebase و درخواست را می‌فرستد؛ کلید هوش مصنوعی فقط اینجا (متغیر محیطی) است.
// متغیرهای محیطی لازم: ANTHROPIC_API_KEY ، FIREBASE_SERVICE_ACCOUNT (JSON سرویس‌اکانت، رشته)
// وابستگی: firebase-admin   (npm i firebase-admin)
const admin = require('firebase-admin');

if (!admin.apps.length) {
  admin.initializeApp({ credential: admin.credential.cert(JSON.parse(process.env.FIREBASE_SERVICE_ACCOUNT)) });
}

const MODEL = process.env.AI_MODEL || 'claude-sonnet-5-5';
const hits = new Map(); // محدودیت ساده برای هر کاربر (در هر نمونهٔ سرور)

function limited(uid) {
  const now = Date.now();
  const arr = (hits.get(uid) || []).filter((t) => now - t < 60_000);
  arr.push(now);
  hits.set(uid, arr);
  return arr.length > 20;
}

const SYSTEM =
  'You translate text from ancient and modern Iranian-region scripts and languages (Old Persian cuneiform, Avestan, ' +
  'Parthian, Middle Persian/Pahlavi, Manichaean, Sogdian, Imperial Aramaic, etc.) into Persian (Farsi). ' +
  'Reply with ONLY one JSON object: {"text": string (the text you read, empty if given as text), ' +
  '"translation": string (Persian), "words": [{"src": string, "fa": string, "en": string, "phonetic": string}], ' +
  '"note": string (short, optional uncertainty remark in Persian)}. ' +
  'If you are unsure of a word, say so in "note" and do not invent meanings.';

module.exports = async (req, res) => {
  try {
    if (req.method !== 'POST') return res.status(405).json({ error: 'method not allowed' });
    const token = (req.headers.authorization || '').replace(/^Bearer\s+/i, '');
    const decoded = await admin.auth().verifyIdToken(token).catch(() => null);
    if (!decoded) return res.status(401).json({ error: 'ورود معتبر نیست.' });
    if (limited(decoded.uid)) return res.status(429).json({ error: 'درخواست‌ها زیاد است؛ کمی بعد دوباره امتحان کنید.' });

    const b = req.body || {};
    const script = String(b.script || '').slice(0, 80);
    let content;
    if (b.mode === 'image') {
      if (!b.image || String(b.image).length > 3_000_000) return res.status(400).json({ error: 'تصویر نامعتبر یا بزرگ است.' });
      content = [
        { type: 'image', source: { type: 'base64', media_type: 'image/jpeg', data: b.image } },
        { type: 'text', text: `Read the text in this image (script/language hint: ${script || 'unknown'}) and translate it to Persian.` },
      ];
    } else {
      const known = Array.isArray(b.known) ? b.known.slice(0, 60) : [];
      content =
        `Script/language: ${script || 'unknown'}\nText: ${String(b.text || '').slice(0, 2000)}\n` +
        (known.length ? `Already known word meanings (keep consistent): ${JSON.stringify(known)}\n` : '') +
        'Translate to Persian.';
    }

    const r = await fetch('https://api.anthropic.com/v1/messages', {
      method: 'POST',
      headers: {
        'content-type': 'application/json',
        'x-api-key': process.env.ANTHROPIC_API_KEY,
        'anthropic-version': '2023-06-01',
      },
      body: JSON.stringify({ model: MODEL, max_tokens: 1200, system: SYSTEM, messages: [{ role: 'user', content }] }),
    });
    if (!r.ok) return res.status(502).json({ error: `خطای سرویس هوش مصنوعی (${r.status})` });
    const data = await r.json();
    const raw = (data.content || []).map((c) => c.text || '').join('');
    const m = raw.match(/\{[\s\S]*\}/);
    if (!m) return res.status(502).json({ error: 'پاسخ هوش مصنوعی قابل‌خواندن نبود.' });
    const out = JSON.parse(m[0]);
    return res.status(200).json({
      text: String(out.text || ''), translation: String(out.translation || ''),
      words: Array.isArray(out.words) ? out.words.slice(0, 80) : [], note: String(out.note || ''),
    });
  } catch (e) {
    return res.status(500).json({ error: 'خطای داخلی سرور.' });
  }
};
