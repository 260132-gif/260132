// Блок ҳисоби — Telegram бот сервери (Cloudflare Worker), кўп фойдаланувчили
// Керак: махфий калит BOT_TOKEN ва KV binding (номи KV).
// Ҳар бир Telegram чат ўз телефон рақами ва ПИН-коди билан киради; ПИН сақланмайди, фақат Firebase refresh token.
// Ўрнатгандан кейин бир марта https://<worker>/setup ни очинг — webhook ва меню ўрнатилади.
const FB_KEY = "AIzaSyCeUCKAeYXcQJNgjgEB7vcP5xwNkmPspnU";
const FB_PID = "blok-hisobi";
const MON = ["Январ","Феврал","Март","Апрел","Май","Июн","Июл","Август","Сентябр","Октябр","Ноябр","Декабр"];
const KB = { keyboard: [[{ text: "📋 Кунлик" }, { text: "📅 Ойлик" }], [{ text: "👷 Ишчилар" }, { text: "🐄 Чорва" }]], resize_keyboard: true, is_persistent: true };
const ASK_PH = { keyboard: [[{ text: "📱 Рақамимни юбориш", request_contact: true }]], resize_keyboard: true, one_time_keyboard: true };
const NOKB = { remove_keyboard: true };
const TOK = {}; // uid -> {id, exp}

export default {
  async fetch(req, env0, ctx) {
    const env = { BOT_TOKEN: String(env0.BOT_TOKEN || env0.BOT_TAKEN || "").trim().replace(/^bot/i, "").replace(/\s+/g, ""), KV: env0.KV };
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
async function hookSecret(env) {
  const h = await crypto.subtle.digest("SHA-256", new TextEncoder().encode("blok:" + env.BOT_TOKEN));
  return [...new Uint8Array(h)].slice(0, 24).map((b) => b.toString(16).padStart(2, "0")).join("");
}
async function setup(env, origin) {
  const out = [];
  if (!/^\d+:[\w-]{30,}$/.test(env.BOT_TOKEN)) out.push("⚠️ BOT_TOKEN нотўғри кўринади (" + env.BOT_TOKEN.length + " белги, тўғриси ~46). Масалан: 123456789:AA...");
  out.push(env.KV ? "✅ Хотира (KV)" : "❌ KV уланмаган");
  const me = await tg(env, "getMe", {});
  out.push((me.ok ? "✅ Бот: @" + me.result.username : "❌ Бот токени ишламади: " + (me.description || "")));
  const w = await tg(env, "setWebhook", { url: origin + "/hook", secret_token: await hookSecret(env), allowed_updates: ["message"], drop_pending_updates: true });
  out.push((w.ok ? "✅" : "❌") + " Webhook " + (w.ok ? "" : w.description || ""));
  const c = await tg(env, "setMyCommands", { commands: [
    { command: "kunlik", description: "📋 Бугунги кунлик" }, { command: "oylik", description: "📅 Шу ой" },
    { command: "ishchilar", description: "👷 Ишчилар давомати" }, { command: "chorva", description: "🐄 Чорва" },
    { command: "chiqish", description: "🚪 Аккаунтдан чиқиш" }] });
  out.push((c.ok ? "✅" : "❌") + " Меню");
  return new Response(out.join("\n"), { headers: { "Content-Type": "text/plain; charset=utf-8" } });
}

// ---------- Telegram ----------
async function tg(env, method, body) {
  const r = await fetch(`https://api.telegram.org/bot${env.BOT_TOKEN}/${method}`, {
    method: "POST", headers: { "Content-Type": "application/json" }, body: JSON.stringify(body),
  });
  try { return await r.json(); } catch (e) { return { ok: false, description: "HTTP " + r.status }; }
}
const send = (env, chat, text, kb = KB) => tg(env, "sendMessage", { chat_id: chat, text, parse_mode: "HTML", reply_markup: kb, disable_web_page_preview: true });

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
async function signIn(ph, pin) {
  const r = await fetch(`https://identitytoolkit.googleapis.com/v1/accounts:signInWithPassword?key=${FB_KEY}`, {
    method: "POST", headers: { "Content-Type": "application/json" },
    body: JSON.stringify({ email: `${ph}@blokhisob.app`, password: `bh${pin}:${ph}`, returnSecureToken: true }),
  });
  return r.json();
}
async function idToken(L) {
  const c = TOK[L.uid];
  if (c && Date.now() < c.exp) return c.id;
  const r = await fetch(`https://securetoken.googleapis.com/v1/token?key=${FB_KEY}`, {
    method: "POST", headers: { "Content-Type": "application/x-www-form-urlencoded" },
    body: "grant_type=refresh_token&refresh_token=" + encodeURIComponent(L.rt),
  });
  const j = await r.json();
  if (j.error) { const e = new Error("AUTH"); e.auth = true; throw e; }
  TOK[L.uid] = { id: j.id_token, exp: Date.now() + (+j.expires_in || 3600) * 1000 - 60000 };
  return j.id_token;
}
const docUrl = (L, p) => `https://firestore.googleapis.com/v1/projects/${FB_PID}/databases/(default)/documents/users/${L.uid}/${p}`;
async function fsGet(L, p) {
  const t = await idToken(L);
  const r = await fetch(docUrl(L, p), { headers: { Authorization: "Bearer " + t } });
  if (r.status === 404) return null;
  if (!r.ok) throw new Error("Firestore " + r.status);
  const j = await r.json();
  try { return JSON.parse(j.fields.j.stringValue); } catch (e) { return null; }
}
async function fsSet(L, p, obj) {
  const t = await idToken(L);
  const r = await fetch(docUrl(L, p), {
    method: "PATCH", headers: { Authorization: "Bearer " + t, "Content-Type": "application/json" },
    body: JSON.stringify({ fields: { j: { stringValue: JSON.stringify(obj) } } }),
  });
  if (!r.ok) throw new Error("Firestore write " + r.status);
}
async function loadAll(L, withPhotos) {
  const ph = L.ph;
  const main = await fsGet(L, `acc/${ph}`);
  if (!main) return null;
  let S = {};
  try { S = JSON.parse(main.core || "{}"); } catch (e) {}
  S.days = {}; S.att = {}; S.trips = {};
  await Promise.all((main.months || []).map(async (mk) => {
    const d = await fsGet(L, `acc/${ph}/m/${mk}`);
    if (!d) return;
    let m = {};
    try { m = JSON.parse(d.data || "{}"); } catch (e) {}
    ["days", "att", "trips"].forEach((x) => Object.assign(S[x], m[x] || {}));
  }));
  if (withPhotos) {
    S.photos = {};
    await Promise.all((S.chorva || []).filter((c) => !c.sold).map(async (c) => {
      const p = await fsGet(L, `acc/${ph}/p/c${c.id}`);
      if (p && p.photo) S.photos[c.id] = p.photo;
    }));
  }
  return S;
}
// Иловадаги ҳисобот юбориладиган чатлар рўйхати (acc/<тел>/b/cfg)
async function cfgEdit(L, fn) {
  try { const p = `acc/${L.ph}/b/cfg`; const c = (await fsGet(L, p)) || { chats: [] }; c.chats = c.chats || []; fn(c); c.upd = Date.now(); await fsSet(L, p, c); } catch (e) { console.log("cfg", e); }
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
const normPh = (s) => { let d = String(s || "").replace(/\D/g, ""); if (d.length === 9) d = "998" + d; return d.length === 12 && d.startsWith("998") ? d : null; };

async function handle(upd, env) {
  const m = upd.message;
  if (!m || !m.chat || m.chat.type !== "private") return;
  const chat = m.chat.id, text = (m.text || "").trim();
  const who = [m.chat.first_name, m.chat.last_name].filter(Boolean).join(" ") || (m.chat.username ? "@" + m.chat.username : String(chat));
  const L = await env.KV.get("c:" + chat, "json");

  if (!L) return login(env, m, chat, text, who);

  const cmd = text.toLowerCase();
  const is = (...w) => w.some((x) => cmd.includes(x));
  if (is("/chiqish", "чиқиш")) {
    await env.KV.delete("c:" + chat);
    await cfgEdit(L, (c) => { c.chats = c.chats.filter((x) => String(x.id) !== String(chat)); });
    return send(env, chat, "🚪 Аккаунтдан чиқдингиз. Қайта кириш учун /start юборинг.", NOKB);
  }
  try {
    if (is("кунлик", "/kunlik")) { const S = await loadAll(L); return send(env, chat, S ? kunlik(S) : "Маълумот топилмади."); }
    if (is("ойлик", "/oylik")) { const S = await loadAll(L); return send(env, chat, S ? oylik(S) : "Маълумот топилмади."); }
    if (is("ишчилар", "/ishchilar")) { const S = await loadAll(L); return send(env, chat, S ? ishchilar(S) : "Маълумот топилмади."); }
    if (is("чорва", "/chorva")) { const S = await loadAll(L, true); return S ? chorva(env, chat, S) : send(env, chat, "Маълумот топилмади."); }
  } catch (e) {
    if (e.auth) { await env.KV.delete("c:" + chat); return send(env, chat, "🔒 Сессия тугади (ПИН ўзгарган бўлиши мумкин). Қайта кириш учун /start юборинг.", NOKB); }
    throw e;
  }
  return send(env, chat, `👤 ${esc(L.name || "+" + L.ph)}\nПастдаги менюдан танланг 👇`);
}

async function login(env, m, chat, text, who) {
  const sk = "s:" + chat;
  const st = (await env.KV.get(sk, "json")) || {};
  if (st.block && st.block > Date.now()) return send(env, chat, "⛔ Кўп марта нотўғри ПИН киритилди. 1 соатдан кейин қайта уриниб кўринг.", NOKB);
  const phIn = m.contact ? m.contact.phone_number : text;
  if (st.ph && /^\d{4}$/.test(text)) {
    try { await tg(env, "deleteMessage", { chat_id: chat, message_id: m.message_id }); } catch (e) {}
    const j = await signIn(st.ph, text);
    if (j.error) {
      const f = (st.fails || 0) + 1;
      if (f >= 5) { await env.KV.put(sk, JSON.stringify({ block: Date.now() + 3600e3 }), { expirationTtl: 3700 }); return send(env, chat, "⛔ ПИН 5 марта нотўғри. 1 соатдан кейин қайта уриниб кўринг.", NOKB); }
      await env.KV.put(sk, JSON.stringify({ ph: st.ph, fails: f }), { expirationTtl: 3600 });
      return send(env, chat, `❌ Рақам ёки ПИН нотўғри (${f}/5). ПИН-кодни қайта юборинг ёки бошқа рақам учун /start.`, NOKB);
    }
    const L = { ph: st.ph, uid: j.localId, rt: j.refreshToken };
    TOK[L.uid] = { id: j.idToken, exp: Date.now() + 3500e3 };
    let name = "";
    try { const main = await fsGet(L, `acc/${L.ph}`); if (main) { const core = JSON.parse(main.core || "{}"); name = (core.profile && core.profile.name) || ""; } } catch (e) {}
    L.name = name;
    await env.KV.put("c:" + chat, JSON.stringify(L));
    await env.KV.delete(sk);
    await cfgEdit(L, (c) => { if (!c.chats.some((x) => String(x.id) === String(chat))) c.chats.push({ id: chat, who }); });
    return send(env, chat, `✅ Кирдингиз${name ? ", " + esc(name) : ""}!\nПастдаги менюдан танланг. Иловадаги кунлик ҳисоботлар ҳам шу ерга келади.`);
  }
  const ph = normPh(phIn);
  if (ph && (m.contact || /^[+\d\s()-]{9,}$/.test(text))) {
    await env.KV.put(sk, JSON.stringify({ ph, fails: st.fails || 0 }), { expirationTtl: 3600 });
    return send(env, chat, `📱 +${ph}\nЭнди иловадаги 4 хонали <b>ПИН-кодингизни</b> юборинг.`, NOKB);
  }
  return send(env, chat, "🔒 <b>Блок ҳисоби</b>\nКириш учун иловага кирадиган <b>телефон рақамингизни</b> юборинг (масалан 90 123 45 67) ёки пастдаги тугмани босинг.", ASK_PH);
}
