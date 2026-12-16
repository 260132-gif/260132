// Блок ҳисоби — Telegram бот сервери (Cloudflare Worker)
// Махфий калитлар (Settings → Variables and Secrets):
//   BOT_TOKEN, FB_PHONE (998XXXXXXXXX), FB_PIN
// Ўрнатгандан кейин бир марта https://<worker>/setup ни очинг — webhook ва меню ўрнатилади.
const FB_KEY = "AIzaSyCeUCKAeYXcQJNgjgEB7vcP5xwNkmPspnU";
const FB_PID = "blok-hisobi";
const MON = ["Январ","Феврал","Март","Апрел","Май","Июн","Июл","Август","Сентябр","Октябр","Ноябр","Декабр"];
const KB = { keyboard: [[{ text: "📋 Кунлик" }, { text: "📅 Ойлик" }], [{ text: "👷 Ишчилар" }, { text: "🐄 Чорва" }]], resize_keyboard: true, is_persistent: true };

let AUTH = { id: null, uid: null, exp: 0 };

export default {
  async fetch(req, env0, ctx) {
    const env = clean(env0);
    const url = new URL(req.url);
    if (req.method !== "POST") {
      if (url.pathname === "/setup") return setup(env, url.origin);
      return new Response("Блок ҳисоби бот сервери ишлаяпти");
    }
    if (req.headers.get("X-Telegram-Bot-Api-Secret-Token") !== await hookSecret(env)) return new Response("forbidden", { status: 403 });
    let upd;
    try { upd = await req.json(); } catch (e) { return new Response("bad", { status: 400 }); }
    ctx.waitUntil(handle(upd, env).catch((e) => console.log("ERR", e && e.stack || e)));
    return new Response("ok");
  },
};

// ---------- Созлаш ----------
function clean(e) {
  let ph = String(e.FB_PHONE || "").replace(/\D/g, "");
  if (ph.length === 9) ph = "998" + ph;
  const tok = String(e.BOT_TOKEN || "").trim().replace(/^bot/i, "").replace(/\s+/g, "");
  const pin = String(e.FB_PIN || "").replace(/\D/g, "");
  return { BOT_TOKEN: tok, FB_PHONE: ph, FB_PIN: pin };
}
async function hookSecret(env) {
  const h = await crypto.subtle.digest("SHA-256", new TextEncoder().encode("blok:" + env.BOT_TOKEN));
  return [...new Uint8Array(h)].slice(0, 24).map((b) => b.toString(16).padStart(2, "0")).join("");
}
async function setup(env, origin) {
  const out = [];
  if (!env.BOT_TOKEN || !env.FB_PHONE || !env.FB_PIN) return new Response("BOT_TOKEN, FB_PHONE ва FB_PIN киритилмаган", { status: 500 });
  const out0 = [];
  if (!/^\d+:[\w-]{30,}$/.test(env.BOT_TOKEN)) out0.push("⚠️ BOT_TOKEN нотўғри кўринади (" + env.BOT_TOKEN.length + " белги). Масалан: 123456789:AA...");
  if (env.FB_PHONE.length !== 12) out0.push("⚠️ FB_PHONE нотўғри: " + env.FB_PHONE.length + " та рақам. Масалан: 998901234567");
  if (env.FB_PIN.length !== 4) out0.push("⚠️ FB_PIN 4 та рақам бўлиши керак");
  try { await token(env); out.push("✅ Firebase'га кирилди"); } catch (e) { out.push("❌ Firebase: " + e.message); }
  const w = await tg(env, "setWebhook", { url: origin + "/hook", secret_token: await hookSecret(env), allowed_updates: ["message"], drop_pending_updates: true });
  out.push((w.ok ? "✅" : "❌") + " Webhook: " + (w.description || ""));
  const c = await tg(env, "setMyCommands", { commands: [
    { command: "kunlik", description: "📋 Бугунги кунлик" }, { command: "oylik", description: "📅 Шу ой" },
    { command: "ishchilar", description: "👷 Ишчилар давомати" }, { command: "chorva", description: "🐄 Чорва" }] });
  out.push((c.ok ? "✅" : "❌") + " Меню");
  return new Response(out0.concat(out).join("\n"), { headers: { "Content-Type": "text/plain; charset=utf-8" } });
}

// ---------- Telegram ----------
async function tg(env, method, body) {
  const r = await fetch(`https://api.telegram.org/bot${env.BOT_TOKEN}/${method}`, {
    method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(body),
  });
  return r.json();
}
const send = (env, chat, text, extra = {}) => tg(env, "sendMessage", Object.assign({ chat_id: chat, text, parse_mode: "HTML", reply_markup: KB, disable_web_page_preview: true }, extra));

async function sendPhoto(env, chat, dataUrl, caption) {
  const m = /^data:([^;]+);base64,(.*)$/.exec(dataUrl || "");
  if (!m) return send(env, chat, caption);
  const bin = Uint8Array.from(atob(m[2]), (c) => c.charCodeAt(0));
  const fd = new FormData();
  fd.append("chat_id", String(chat));
  fd.append("caption", caption);
  fd.append("parse_mode", "HTML");
  fd.append("photo", new Blob([bin], { type: m[1] }), "chorva.jpg");
  const r = await fetch(`https://api.telegram.org/bot${env.BOT_TOKEN}/sendPhoto`, { method: "POST", body: fd });
  return r.json();
}

// ---------- Firebase ----------
async function token(env) {
  if (AUTH.id && Date.now() < AUTH.exp) return AUTH.id;
  const r = await fetch(`https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=${FB_KEY}`, {
    method: "POST", headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ email: `${env.FB_PHONE}@blokhisob.app`, password: `bh${env.FB_PIN}:${env.FB_PHONE}`, returnSecureToken: true }),
  });
  const j = await r.json();
  if (j.error) throw new Error("Firebase кириш: " + j.error.message);
  AUTH = { id: j.idToken, uid: j.localId, exp: Date.now() + (+j.expiresIn || 3600) * 1000 - 60000 };
  return AUTH.id;
}
const docUrl = (p) => `https://firestore.googleapis.com/v1/projects/${FB_PID}/databases/(default)/documents/users/${AUTH.uid}/${p}`;
async function fsGet(env, p) {
  const t = await token(env);
  const r = await fetch(docUrl(p), { headers: { Authorization: "Bearer " + t } });
  if (r.status === 404) return null;
  if (!r.ok) throw new Error("Firestore " + r.status);
  const j = await r.json();
  try { return JSON.parse(j.fields.j.stringValue); } catch (e) { return null; }
}
async function fsSet(env, p, obj) {
  const t = await token(env);
  const r = await fetch(docUrl(p), {
    method: "PATCH", headers: { Authorization: "Bearer " + t, "Content-Type": "application/json" },
    body: JSON.stringify({ fields: { j: { stringValue: JSON.stringify(obj) } } }),
  });
  if (!r.ok) throw new Error("Firestore write " + r.status);
}

async function loadAll(env, withPhotos) {
  const ph = env.FB_PHONE;
  const main = await fsGet(env, `acc/${ph}`);
  if (!main) return null;
  let S = {};
  try { S = JSON.parse(main.core || "{}"); } catch (e) {}
  S.days = {}; S.att = {}; S.trips = {};
  await Promise.all((main.months || []).map(async (mk) => {
    const d = await fsGet(env, `acc/${ph}/m/${mk}`);
    if (!d) return;
    let m = {};
    try { m = JSON.parse(d.data || "{}"); } catch (e) {}
    ["days", "att", "trips"].forEach((x) => Object.assign(S[x], m[x] || {}));
  }));
  if (withPhotos) {
    S.photos = {};
    await Promise.all((S.chorva || []).filter((c) => !c.sold).map(async (c) => {
      const p = await fsGet(env, `acc/${ph}/p/c${c.id}`);
      if (p && p.photo) S.photos[c.id] = p.photo;
    }));
  }
  return S;
}

// ---------- Ёрдамчилар ----------
const fmt = (n) => String(Math.round(n || 0)).replace(/\B(?=(\d{3})+(?!\d))/g, ".");
const today = () => new Date(Date.now() + 5 * 3600e3).toISOString().slice(0, 10); // Тошкент вақти
const dm = (k) => k ? `${k.slice(8, 10)}.${k.slice(5, 7)}.${k.slice(0, 4)}` : "—";
const esc = (s) => String(s == null ? "" : s).replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;");
const dayf = (n) => String(Math.round(n * 10) / 10).replace(".", ",");
const daysBetween = (a, b) => Math.round((Date.parse(b) - Date.parse(a)) / 864e5);
const saleSum = (q) => q.sum != null ? +q.sum : (+q.qty || 0) * (+q.price || 0);
const dayRev = (x) => (x.sales || []).reduce((s, q) => s + saleSum(q), 0);
const dayExp = (x) => (x.exps || []).reduce((s, e) => s + (+e.sum || 0), 0);
const isTr = (w) => w.type === "tash";

function stock(S) {
  let n = 0;
  Object.keys(S.days).forEach((k) => { const x = S.days[k]; if (x.w === 1) n += (x.q || 0) - (x.s || 0); else if (x.w === 0) n -= x.s || 0; });
  (S.adj || []).forEach((a) => { n += +a.n || 0; });
  return n;
}
function debts(S) {
  const out = [];
  Object.keys(S.days).forEach((k) => (S.days[k].debts || []).forEach((q) => { if (!q.paid) out.push({ k, q }); }));
  return out;
}

// ---------- Жавоблар ----------
function kunlik(S) {
  const t = today(), x = S.days[t];
  let s = `📋 <b>Кунлик · ${dm(t)}</b>\n`;
  if (!x || x.w === undefined) return s + "\nБугунги кунлик ҳали киритилмаган.\n\n📦 Омборда: <b>" + fmt(stock(S)) + " дона</b>";
  s += x.w === 1 ? "✅ Ишланди\n" : "😴 Ишланмади (дам олиш)\n";
  if (x.w === 1) s += `🧱 Қуйилди: <b>${fmt(x.q)} дона</b>\n`;
  const sales = x.sales || [];
  s += `🚚 Сотилди: <b>${fmt(x.s)} дона</b>` + (dayRev(x) ? ` — ${fmt(dayRev(x))} сўм` : "") + "\n";
  sales.forEach((q) => { s += `   • ${esc(q.name || "Харидор")} — ${fmt(q.qty)} × ${fmt(q.price)} = ${fmt(saleSum(q))}${q.cr ? " <i>(қарзга)</i>" : ""}\n`; });
  const ex = x.exps || [];
  if (ex.length) { s += `💸 Харажат: <b>${fmt(dayExp(x))} сўм</b>\n`; ex.forEach((e) => { s += `   • ${esc(e.what)} — ${fmt(e.sum)}\n`; }); }
  const ws = S.workers || [], att = S.att[t] || {}, tr = S.trips[t] || {};
  if (ws.length) {
    const L = { 1: "✓", 0.5: "½", 0: "✕", n: "дам" };
    s += "👷 Ишчилар: " + ws.map((w) => isTr(w) ? `${esc(w.name)} — ${tr[w.id] || 0} рейс` : `${esc(w.name)} ${att[w.id] === undefined ? "—" : L[att[w.id]] || "—"}`).join(", ") + "\n";
  }
  return s + `📦 Омборда: <b>${fmt(stock(S))} дона</b>`;
}

function oylik(S) {
  const mk = today().slice(0, 7);
  let wd = 0, q = 0, sd = 0, rv = 0, ex = 0;
  Object.keys(S.days).forEach((k) => {
    if (k.slice(0, 7) !== mk) return;
    const x = S.days[k];
    if (x.w === 1) { wd++; q += x.q || 0; }
    if (x.w !== undefined) { sd += x.s || 0; rv += dayRev(x); ex += dayExp(x); }
  });
  const d = debts(S), dsum = d.reduce((s, o) => s + saleSum(o.q), 0);
  let s = `📅 <b>${MON[+mk.slice(5, 7) - 1]} ${mk.slice(0, 4)}</b>\n\n`;
  s += `🗓 Иш кунлари: <b>${wd}</b>\n🧱 Қуйилди: <b>${fmt(q)} дона</b>\n🚚 Сотилди: <b>${fmt(sd)} дона</b>\n`;
  s += `💰 Тушум: <b>${fmt(rv)} сўм</b>\n💸 Харажат: <b>${fmt(ex)} сўм</b>\n📈 Қолди: <b>${fmt(rv - ex)} сўм</b>\n`;
  s += `📦 Омборда: <b>${fmt(stock(S))} дона</b>\n`;
  if (d.length) {
    s += `\n🧾 Қарздорлар (${d.length} та) — <b>${fmt(dsum)} сўм</b>\n`;
    d.sort((a, b) => (a.q.due || "9") < (b.q.due || "9") ? -1 : 1).forEach((o) => {
      const late = o.q.due && o.q.due < today();
      s += `   • ${esc(o.q.name || "Харидор")} — ${fmt(saleSum(o.q))} сўм, ваъда ${dm(o.q.due)}${late ? " ⚠️" : ""}\n`;
    });
  } else s += "\n🧾 Қарздорлар йўқ";
  return s;
}

function ishchilar(S) {
  const mk = today().slice(0, 7), ws = S.workers || [];
  let s = `👷 <b>Ишчилар · ${MON[+mk.slice(5, 7) - 1]} ${mk.slice(0, 4)}</b>\n\n`;
  if (!ws.length) return s + "Ишчилар қўшилмаган.";
  ws.forEach((w) => {
    if (isTr(w)) {
      let tr = 0, dn = 0;
      Object.keys(S.trips).forEach((k) => { if (k.slice(0, 7) === mk && S.trips[k][w.id]) { tr += S.trips[k][w.id]; dn++; } });
      s += `🚛 <b>${esc(w.name)}</b> — ${tr} рейс (${dn} кун)\n`;
    } else {
      let f = 0, h = 0, z = 0, r = 0;
      Object.keys(S.att).forEach((k) => { if (k.slice(0, 7) !== mk) return; const v = S.att[k][w.id]; if (v === 1) f++; else if (v === 0.5) h++; else if (v === 0) z++; else if (v === "n") r++; });
      s += `👤 <b>${esc(w.name)}</b> — ${dayf(f + h / 2)} кун  <i>(✓${f} ½${h} ✕${z}${r ? " дам " + r : ""})</i>\n`;
    }
  });
  return s;
}

async function chorva(env, chat, S) {
  const act = (S.chorva || []).filter((c) => !c.sold).sort((a, b) => a.buy < b.buy ? -1 : 1);
  const sold = (S.chorva || []).filter((c) => c.sold);
  if (!act.length) return send(env, chat, "🐄 Ҳозир чорва йўқ." + (sold.length ? `\nСотилганлар: ${sold.length} та.` : ""));
  await send(env, chat, `🐄 <b>Чорва — ${act.length} та</b>`);
  for (const c of act) {
    const cap = `💵 ${fmt(c.price)} сўм\n📅 Олинган: ${dm(c.buy)} · ${daysBetween(c.buy, today())} кун`;
    if (S.photos[c.id]) await sendPhoto(env, chat, S.photos[c.id], cap); else await send(env, chat, "🐄 " + cap);
  }
}

// ---------- Асосий ----------
async function handle(upd, env) {
  const m = upd.message;
  if (!m || !m.chat || m.chat.type !== "private") return;
  const chat = m.chat.id, text = (m.text || "").trim();
  const ph = env.FB_PHONE, cfgPath = `acc/${ph}/b/cfg`;
  const cfg = (await fsGet(env, cfgPath)) || { chats: [], fails: {} };
  cfg.chats = cfg.chats || []; cfg.fails = cfg.fails || {};
  const known = cfg.chats.some((c) => String(c.id) === String(chat));

  if (!known) {
    if ((cfg.fails[chat] || 0) >= 5) return send(env, chat, "⛔ Кўп марта нотўғри ПИН киритилди. Эгаси иловадан рухсат бериши керак.", { reply_markup: { remove_keyboard: true } });
    if (/^\d{4}$/.test(text)) {
      try { await tg(env, "deleteMessage", { chat_id: chat, message_id: m.message_id }); } catch (e) {}
      if (text === String(env.FB_PIN)) {
        const who = [m.chat.first_name, m.chat.last_name].filter(Boolean).join(" ") || (m.chat.username ? "@" + m.chat.username : String(chat));
        cfg.chats.push({ id: chat, who }); delete cfg.fails[chat]; cfg.upd = Date.now();
        await fsSet(env, cfgPath, cfg);
        return send(env, chat, `✅ Хуш келибсиз, ${esc(who)}!\nПастдаги менюдан танланг. Кунлик ҳисоботлар ҳам шу ерга келади.`);
      }
      cfg.fails[chat] = (cfg.fails[chat] || 0) + 1; await fsSet(env, cfgPath, cfg);
      return send(env, chat, `❌ ПИН нотўғри (${cfg.fails[chat]}/5).`, { reply_markup: { remove_keyboard: true } });
    }
    return send(env, chat, "🔒 <b>Блок ҳисоби</b>\nКириш учун иловадаги 4 хонали ПИН-кодингизни юборинг.", { reply_markup: { remove_keyboard: true } });
  }

  const cmd = text.toLowerCase();
  const is = (...w) => w.some((x) => cmd.includes(x));
  if (is("кунлик", "/kunlik")) { const S = await loadAll(env); return send(env, chat, S ? kunlik(S) : "Маълумот топилмади."); }
  if (is("ойлик", "/oylik")) { const S = await loadAll(env); return send(env, chat, S ? oylik(S) : "Маълумот топилмади."); }
  if (is("ишчилар", "/ishchilar")) { const S = await loadAll(env); return send(env, chat, S ? ishchilar(S) : "Маълумот топилмади."); }
  if (is("чорва", "/chorva")) { const S = await loadAll(env, true); return S ? chorva(env, chat, S) : send(env, chat, "Маълумот топилмади."); }
  return send(env, chat, "Пастдаги менюдан танланг 👇");
}
