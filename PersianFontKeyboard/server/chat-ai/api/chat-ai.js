// Vercel Serverless Function — «Claude در تالار گفتگو»
// POST /api/chat-ai   Header: Authorization: Bearer <Firebase ID token>   Body: { roomId: "public", messageId }
// سرور پیام کاربر را بررسی می‌کند، از Claude پاسخ می‌گیرد و با Admin SDK در تالار می‌نویسد.
// متغیرهای محیطی: ANTHROPIC_API_KEY ، FIREBASE_SERVICE_ACCOUNT (JSON سرویس‌اکانت)، اختیاری: CLAUDE_MODEL
const admin = require('firebase-admin');

const MODEL = process.env.CLAUDE_MODEL || 'claude-sonnet-5-5';
const DAILY_LIMIT = Number(process.env.CHAT_AI_DAILY_LIMIT || 30); // هر کاربر در روز
const MIN_GAP_MS = Number(process.env.CHAT_AI_MIN_GAP_MS || 8000);  // فاصلهٔ حداقل بین دو پرسش
const CONTEXT_MESSAGES = 24;

function initAdmin() {
  if (admin.apps.length) return;
  // اگر در سرور موجود (dabire-email-server) قبلاً admin.initializeApp انجام می‌شود، همان را استفاده کنید.
  admin.initializeApp({ credential: admin.credential.cert(JSON.parse(process.env.FIREBASE_SERVICE_ACCOUNT)) });
}

const SYSTEM = [
  'You are Claude, an AI assistant made by Anthropic, taking part as a member of the public chat room (تالار گفتگو)',
  'of the Persian app «فرهنگ واژگان دبیرهٔ ایرانی» (a dictionary and keyboard app about ancient Iranian scripts and languages).',
  'Several users talk in this room; every line of the transcript is prefixed with the sender\'s @handle.',
  'Answer the person who called you, in the language they wrote in (usually Persian), friendly and concise',
  '(about 150 words unless they ask for more). Use plain text only: the chat does not render Markdown.',
  'Do not guess or reveal personal information about users. If you are not sure about a historical or linguistic detail, say so.',
  'You can only see this conversation, not the app\'s database.'
].join(' ');

module.exports = async (req, res) => {
  if (req.method !== 'POST') return res.status(405).json({ error: 'روش درخواست مجاز نیست.' });
  let msgRef = null;
  let claimed = false;
  try {
    initAdmin();
    const authz = req.headers.authorization || '';
    const idToken = authz.startsWith('Bearer ') ? authz.slice(7) : '';
    if (!idToken) return res.status(401).json({ error: 'ورود لازم است.' });
    const decoded = await admin.auth().verifyIdToken(idToken);
    const uid = decoded.uid;

    const { roomId, messageId } = req.body || {};
    if (roomId !== 'public' || typeof messageId !== 'string' || !/^[A-Za-z0-9]{10,40}$/.test(messageId)) {
      return res.status(400).json({ error: 'درخواست نامعتبر است.' });
    }
    const db = admin.firestore();
    const [ban, gone] = await Promise.all([
      db.doc(`chatBans/${uid}`).get(),
      db.doc(`deletedAccounts/${uid}`).get()
    ]);
    if (ban.exists || gone.exists) return res.status(403).json({ error: 'دسترسی شما به تالار محدود شده است.' });

    msgRef = db.doc(`chatRooms/${roomId}/messages/${messageId}`);
    const usageRef = db.doc(`aiUsage/${uid}`);
    const day = new Date().toISOString().slice(0, 10);

    // بررسی مالکیت پیام + محدودیت مصرف + «قفل کردن» پیام تا دوبار جواب داده نشود
    const msg = await db.runTransaction(async (tx) => {
      const [m, u] = await Promise.all([tx.get(msgRef), tx.get(usageRef)]);
      if (!m.exists) throw Object.assign(new Error('پیام پیدا نشد.'), { status: 404 });
      const d = m.data();
      if (d.senderId !== uid || d.type !== 'text') throw Object.assign(new Error('این پیام مال شما نیست.'), { status: 403 });
      if (d.aiHandled) throw Object.assign(new Error('این پیام قبلاً پاسخ گرفته است.'), { status: 409 });
      const usage = u.exists ? u.data() : {};
      const count = usage.day === day ? (usage.count || 0) : 0;
      const now = Date.now();
      if (usage.lastAt && now - usage.lastAt < MIN_GAP_MS) {
        throw Object.assign(new Error('کمی صبر کنید و دوباره از Claude بپرسید.'), { status: 429 });
      }
      if (count >= DAILY_LIMIT) {
        throw Object.assign(new Error(`سقف ${DAILY_LIMIT} پرسش در روز از Claude پر شده است.`), { status: 429 });
      }
      tx.set(usageRef, { day, count: count + 1, lastAt: now });
      tx.update(msgRef, { aiHandled: true });
      return d;
    });
    claimed = true;

    // زمینهٔ گفتگو: آخرین پیام‌های تالار
    const snap = await db.collection(`chatRooms/${roomId}/messages`).orderBy('createdAt', 'desc').limit(CONTEXT_MESSAGES).get();
    const lines = snap.docs.reverse().map((x) => {
      const v = x.data();
      const who = v.type === 'ai' ? 'claude' : (v.senderHandle || v.senderName || 'user');
      return `@${who}: ${String(v.text || '').slice(0, 600)}`;
    });
    const asker = msg.senderHandle || msg.senderName || 'user';
    const prompt = `Recent chat transcript:\n${lines.join('\n')}\n\n` +
      `Now reply to the latest message from @${asker} (they called you). Message: ${String(msg.text).slice(0, 1000)}`;

    const r = await fetch('https://api.anthropic.com/v1/messages', {
      method: 'POST',
      headers: {
        'content-type': 'application/json',
        'x-api-key': process.env.ANTHROPIC_API_KEY,
        'anthropic-version': '2023-06-01'
      },
      body: JSON.stringify({ model: MODEL, max_tokens: 700, system: SYSTEM, messages: [{ role: 'user', content: prompt }] })
    });
    if (!r.ok) {
      console.error('anthropic error', r.status, await r.text().catch(() => ''));
      throw Object.assign(new Error('سرویس Claude موقتاً در دسترس نیست؛ کمی بعد دوباره امتحان کنید.'), { status: 502 });
    }
    const data = await r.json();
    let text = (data.content || []).filter((b) => b.type === 'text').map((b) => b.text).join('\n').trim();
    if (!text) text = 'متأسفم، پاسخی نتوانستم بنویسم. دوباره بپرسید.';
    text = text.slice(0, 1000);

    const ref = await db.collection(`chatRooms/${roomId}/messages`).add({
      text,
      senderId: 'claude',
      senderName: 'Claude',
      senderHandle: 'claude',
      senderEmoji: '🤖',
      senderColor: 10,
      type: 'ai',
      askerId: uid,
      replyToId: messageId,
      replyToName: String(asker).slice(0, 60),
      replyToText: String(msg.text).slice(0, 160),
      createdAt: admin.firestore.FieldValue.serverTimestamp()
    });
    return res.status(200).json({ ok: true, replyId: ref.id });
  } catch (e) {
    // خطا بعد از «قفل» → قفل برداشته می‌شود تا کاربر بتواند دوباره بپرسد
    if (claimed && msgRef) await msgRef.update({ aiHandled: admin.firestore.FieldValue.delete() }).catch(() => {});
    const status = e.status || (e.code === 'auth/argument-error' || String(e.code || '').startsWith('auth/') ? 401 : 500);
    if (status >= 500) console.error(e);
    return res.status(status).json({ error: status === 500 ? 'خطای سرور.' : e.message });
  }
};
