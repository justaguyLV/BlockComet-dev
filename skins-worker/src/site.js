import { BASE_CSS } from "./style.js";
import { logEvent } from "./admin.js";

// ---- public download page (/download) + the staff-side API behind the "التحميل" tab of the developer panel ----
const KEY = "site:download";
const GROUP = { // which permission may change a field: "link" = dllink, "content" = site
  url: "link", version: "link", date: "link", size: "link", btn: "link",
  name: "content", tagline: "content", platform: "content", notice: "content", about: "content", features: "content", notes: "content", steps: "content", faq: "content", footer: "content",
};
const MAXLEN = { url: 600, version: 30, date: 40, size: 30, btn: 40, name: 40, tagline: 200, platform: 80, notice: 300, about: 3000, features: 3000, notes: 6000, steps: 1500, faq: 4000, footer: 200 };
const DEFAULT_HOSTS = ["mediafire.com", "github.com", "drive.google.com", "mega.nz", "dropbox.com"];
const DEFAULTS = {
  url: "", version: "", date: "", size: "", btn: "تحميل اللانشر",
  name: "BlockComet Launcher",
  tagline: "لانشر Minecraft: Java Edition للأندرويد، بإصدارات Fabric جاهزة وواجهة عربية كاملة وتخصيص عميق.",
  platform: "Android 6.0 أو أحدث",
  notice: "",
  about: "BlockComet لانشر لتشغيل Minecraft: Java Edition على الأندرويد، مبني على Copper Launcher ومرخّص LGPL-3.0.\n\nلازم عندك حساب Minecraft: Java Edition يملك اللعبة، واللانشر غير تابع لـ Mojang أو Microsoft.",
  features: "⚡ إصدارات جاهزة — عند أول تشغيل يجهّز لك إصدارات Meteor لـ 1.20.1 و1.20.2 و1.20.4 و1.20.6 و1.21.1 وأحدث ما توفّر\n🧩 مودات الأداء — Fabric وFabric API وMeteor Client مع FerriteCore وLithium وModernFix وKrypton وغيرها\n🎨 Color Studio — عشرة ألوان بقيم hex/RGB وست قوالب جاهزة ومعاينة مباشرة (الألوان الدقيقة تحتاج Android 11 أو أحدث)\n🔤 خطوط وخلفيات — 20 خطًا جاهزًا واستيراد أي خط TTF/OTF، وخلفية صورة أو GIF أو فيديو\n🔗 شارك مظهرك — صدّر ألوانك وخطك ولغتك وخلفيتك في ملف واحد ويستورده صديقك\n🌍 46 لغة — وواجهة عربية كاملة من اليمين لليسار بخط Tajawal",
  notes: "",
  steps: "حمّل ملف APK من زر التحميل\nافتح الملف، وإذا طلب النظام فعّل «التثبيت من هذا المصدر»\nثبّت اللانشر وافتحه وسجّل دخولك بحساب Microsoft\nاختر إصدارًا من الشريط السفلي واضغط Play",
  faq: "هل اللانشر مجاني؟\nنعم، برنامج حر مرخّص LGPL-3.0، لكن لازم تملك Minecraft: Java Edition.\n\nهل يشتغل على جوالي؟\nيحتاج Android 6.0 أو أحدث. جُرّب على محاكي Android 11 ولم يُختبر على أجهزة كثيرة، فإذا واجهتك مشكلة بلّغ عنها مع نوع جهازك.\n\nما هو Meteor Client؟\nعميل مفتوح المصدر للاعبين، وبعض السيرفرات تمنعه. استخدامه على مسؤوليتك والتزم بقوانين كل سيرفر.\n\nكيف أبلّغ عن مشكلة؟\nاضغط «بلّغ عن مشكلة» أسفل الصفحة واختر القسم وأرفق صورة إذا تحب.",
  footer: "BlockComet غير تابع لـ Mojang أو Microsoft.",
};
const SEC = {
  "cache-control": "no-store", "x-frame-options": "DENY", "x-content-type-options": "nosniff",
  "referrer-policy": "strict-origin-when-cross-origin", "strict-transport-security": "max-age=31536000",
};
const json = (d, status = 200) => new Response(JSON.stringify(d), { status, headers: { "content-type": "application/json; charset=utf-8", ...SEC } });
const esc = (s) => String(s).replace(/&/g, "&amp;").replace(/</g, "&lt;").replace(/>/g, "&gt;").replace(/"/g, "&quot;").replace(/'/g, "&#39;");
const norm = (s) => String(s == null ? "" : s).replace(/\r\n?/g, "\n").trim();

async function load(env) {
  try { const v = await env.SKINS.get(KEY); return v ? JSON.parse(v) : {}; } catch (e) { return {}; }
}
const merged = (st) => { const o = {}; for (const k of Object.keys(DEFAULTS)) o[k] = st[k] !== undefined ? st[k] : DEFAULTS[k]; return o; };
const hostsOf = (st) => (Array.isArray(st.hosts) && st.hosts.length ? st.hosts : DEFAULT_HOSTS);

// ================= public page =================
const lines = (s) => norm(s).split("\n").map((x) => x.trim()).filter(Boolean);
const paras = (s) => norm(s).split(/\n\s*\n/).map((x) => x.trim()).filter(Boolean);

function featuresHtml(s) {
  return lines(s).map((l) => {
    const m = /^(\p{Extended_Pictographic}[\uFE0F\u200D\p{Extended_Pictographic}]*)\s*(.*)$/u.exec(l);
    const icon = m ? m[1] : "✦", rest = m ? m[2] : l;
    const i = rest.search(/\s[—–]\s/);
    const title = i < 0 ? rest : rest.slice(0, i), desc = i < 0 ? "" : rest.slice(i).replace(/^\s[—–]\s/, "");
    return '<div class="fc"><div class="ic">' + esc(icon) + '</div><div><b>' + esc(title) + '</b>' + (desc ? '<p>' + esc(desc) + '</p>' : '') + '</div></div>';
  }).join("");
}
function notesHtml(s) {
  let out = "", ul = false;
  for (const l of lines(s)) {
    if (l.startsWith("## ")) { if (ul) { out += "</ul>"; ul = false; } out += "<h3>" + esc(l.slice(3)) + "</h3>"; }
    else if (/^[-•*]\s+/.test(l)) { if (!ul) { out += "<ul>"; ul = true; } out += "<li>" + esc(l.replace(/^[-•*]\s+/, "")) + "</li>"; }
    else { if (ul) { out += "</ul>"; ul = false; } out += "<p>" + esc(l) + "</p>"; }
  }
  return ul ? out + "</ul>" : out;
}
const faqHtml = (s) => paras(s).map((b) => { const [q, ...a] = b.split("\n").map((x) => x.trim()).filter(Boolean); return "<details><summary>" + esc(q) + "</summary><div>" + a.map((x) => "<p>" + esc(x) + "</p>").join("") + "</div></details>"; }).join("");

const LOGO = '<svg class="logo" viewBox="0 0 48 48" aria-hidden="true"><defs><linearGradient id="lg" x1="0" y1="1" x2="1" y2="0"><stop offset="0" stop-color="#8b5cf6"/><stop offset="1" stop-color="#5ee7ff"/></linearGradient></defs><path d="M3 41 24 20" stroke="url(#lg)" stroke-width="3.5" stroke-linecap="round" opacity=".35"/><path d="M2 31 17 16" stroke="url(#lg)" stroke-width="3" stroke-linecap="round" opacity=".6"/><path d="M12 43 28 27" stroke="url(#lg)" stroke-width="3" stroke-linecap="round" opacity=".6"/><rect x="22" y="6" width="19" height="19" rx="5" transform="rotate(45 31.5 15.5)" fill="url(#lg)"/><rect x="28" y="12" width="7" height="7" rx="2" transform="rotate(45 31.5 15.5)" fill="#07060f" opacity=".35"/></svg>';
const ARROW = '<svg class="ar" viewBox="0 0 24 24" width="24" height="24" aria-hidden="true"><path d="M12 3v12m0 0-5-5m5 5 5-5M5 20h14" fill="none" stroke="currentColor" stroke-width="2.4" stroke-linecap="round" stroke-linejoin="round"/></svg>';

const PAGE_CSS = `
a{color:inherit;text-decoration:none}
body{padding-bottom:104px}
.wrap{max-width:860px;margin:0 auto}
.hero{text-align:center;padding:34px 6px 8px;position:relative}
.hero .logo{width:112px;height:112px;filter:drop-shadow(0 0 28px rgba(94,231,255,.55));animation:float 6s ease-in-out infinite}
@keyframes float{50%{transform:translateY(-8px)}}
.hname{margin:14px 0 6px;font-size:clamp(30px,8vw,52px);line-height:1.15;font-weight:900;letter-spacing:-.5px;background:linear-gradient(120deg,#fff 20%,#bfe9ff 55%,#c9b6ff);-webkit-background-clip:text;background-clip:text;color:transparent}
.tagl{margin:0 auto 18px;max-width:560px;color:var(--mut);font-size:16.5px;line-height:1.8}
.chips{display:flex;flex-wrap:wrap;gap:8px;justify-content:center;margin-bottom:22px}
.chip{padding:6px 14px;border-radius:999px;border:1px solid var(--line);background:rgba(255,255,255,.05);font-size:13.5px;color:#d9d6ff;backdrop-filter:blur(8px)}
.chip b{color:var(--cy)}
.notice{max-width:600px;margin:0 auto 20px;padding:12px 16px;border-radius:14px;border:1px solid rgba(255,79,163,.4);background:rgba(255,79,163,.1);color:#ffc2dc}
.cta{display:inline-flex;align-items:center;justify-content:center;gap:12px;font-weight:800;font-size:19px;padding:17px 34px;border-radius:999px;color:#0b0820;background:linear-gradient(135deg,var(--cy),var(--vio) 62%,var(--pink));box-shadow:inset 0 0 0 1px rgba(255,255,255,.25),0 18px 50px -14px rgba(139,92,246,.95),0 0 70px -14px rgba(94,231,255,.7);transition:transform .15s,filter .15s;animation:glow 3.2s ease-in-out infinite alternate}
.cta:hover{transform:translateY(-2px) scale(1.03);filter:brightness(1.1)}
.cta:active{transform:scale(.98)}
.cta:focus-visible{outline:3px solid #fff;outline-offset:3px}
.cta.off{background:rgba(255,255,255,.08);color:var(--mut);box-shadow:none;animation:none;cursor:default}
@keyframes glow{to{box-shadow:inset 0 0 0 1px rgba(255,255,255,.25),0 22px 60px -12px rgba(255,79,163,.7),0 0 90px -10px rgba(139,92,246,.8)}}
.sub{margin:14px 0 0;color:var(--mut);font-size:13.5px}
.sec{margin-top:34px;animation:rise .7s both}
.sec:nth-of-type(2){animation-delay:.08s}.sec:nth-of-type(3){animation-delay:.16s}.sec:nth-of-type(4){animation-delay:.24s}
@keyframes rise{from{opacity:0;transform:translateY(16px)}}
.sec>h2{margin:0 0 14px;font-size:22px;font-weight:800;display:flex;align-items:center;gap:10px}
.sec>h2::before{content:"";width:6px;height:24px;border-radius:4px;background:linear-gradient(180deg,var(--cy),var(--vio))}
.sec p{margin:0 0 10px;line-height:1.9;color:#d8d5f5}
.fg{display:grid;grid-template-columns:repeat(auto-fit,minmax(250px,1fr));gap:12px}
.fc{display:flex;gap:12px;align-items:flex-start;padding:14px;border-radius:16px;border:1px solid var(--line);background:var(--glass);backdrop-filter:blur(12px);transition:transform .2s,border-color .2s}
.fc:hover{transform:translateY(-3px);border-color:rgba(94,231,255,.4)}
.fc .ic{flex:none;width:44px;height:44px;border-radius:13px;display:grid;place-items:center;font-size:22px;background:linear-gradient(135deg,rgba(94,231,255,.2),rgba(139,92,246,.3));border:1px solid rgba(139,92,246,.4)}
.fc b{display:block;margin-bottom:2px}.fc p{margin:0;font-size:14px;line-height:1.7;color:var(--mut)}
.tl{border-inline-start:2px solid var(--line);padding-inline-start:18px;margin-inline-start:6px}
.tl h3{position:relative;margin:18px 0 8px;font-size:17px;color:var(--cy)}
.tl h3::before{content:"";position:absolute;inset-inline-start:-26px;top:7px;width:14px;height:14px;border-radius:50%;background:var(--vio);box-shadow:0 0 14px var(--vio)}
.tl h3:first-child{margin-top:0}.tl ul{margin:0 0 8px;padding-inline-start:20px;line-height:1.95;color:#d8d5f5}
ol.st{list-style:none;counter-reset:s;margin:0;padding:0;display:grid;gap:10px}
ol.st li{counter-increment:s;display:flex;gap:14px;align-items:center;padding:12px 14px;border-radius:16px;border:1px solid var(--line);background:var(--glass)}
ol.st li::before{content:counter(s);flex:none;width:34px;height:34px;border-radius:50%;display:grid;place-items:center;font-weight:800;color:#0b0820;background:linear-gradient(135deg,var(--cy),var(--vio))}
details{border:1px solid var(--line);border-radius:16px;background:var(--glass);margin-bottom:10px;overflow:hidden}
summary{cursor:pointer;padding:14px 16px;font-weight:700;list-style:none;display:flex;justify-content:space-between;gap:10px}
summary::-webkit-details-marker{display:none}
summary::after{content:"+";color:var(--cy);font-size:22px;line-height:1;transition:transform .2s}
details[open] summary::after{transform:rotate(45deg)}
details>div{padding:0 16px 8px}
.foot{margin-top:40px;text-align:center;color:var(--mut);font-size:13.5px}
.foot .row{justify-content:center;margin-bottom:14px}
.foot a.btn{display:inline-block;padding:10px 18px;border-radius:12px;border:1px solid var(--line);background:rgba(255,255,255,.07);color:var(--ink);font-weight:700}
.stick{position:fixed;z-index:5;inset-inline:12px;bottom:max(12px,env(safe-area-inset-bottom));max-width:520px;margin:0 auto;display:flex;align-items:center;justify-content:space-between;gap:10px;padding:10px 12px 10px 14px;border-radius:999px;border:1px solid var(--line);background:rgba(14,11,34,.82);backdrop-filter:blur(16px);-webkit-backdrop-filter:blur(16px);box-shadow:0 14px 40px -12px rgba(0,0,0,.8)}
.stick span{font-weight:700;padding-inline-start:6px;min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.stick .cta{font-size:15px;padding:10px 20px;animation:none;white-space:nowrap;flex:none}
@supports (animation-timeline:scroll()){.stick{opacity:0;pointer-events:none;animation:stk linear both;animation-timeline:scroll(root);animation-range:140px 320px}}
@keyframes stk{to{opacity:1;pointer-events:auto}}
@media(min-width:900px){.stick{display:none}body{padding-bottom:32px}}
`;

export async function downloadPage(env) {
  const c = merged(await load(env));
  const nonce = crypto.randomUUID().replace(/-/g, "");
  const csp = "default-src 'none'; style-src 'nonce-" + nonce + "'; img-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'; script-src 'none'";
  let url = "";
  try { const u = new URL(c.url); if (u.protocol === "https:") url = u.toString(); } catch (e) { /* no link yet */ }
  const btn = esc(c.btn || "تحميل");
  const chips = [c.version && "الإصدار <b>" + esc(c.version) + "</b>", c.date && esc(c.date), c.size && "الحجم " + esc(c.size), c.platform && esc(c.platform)].filter(Boolean).map((x) => '<span class="chip">' + x + "</span>").join("");
  const cta = url ? '<a class="cta" href="' + esc(url) + '" rel="noopener noreferrer nofollow">' + ARROW + "<span>" + btn + "</span></a>" : '<span class="cta off">رابط التحميل غير متوفر حاليًا</span>';
  const sections = [
    paras(c.about).length ? '<section class="sec"><h2>عن اللانشر</h2>' + paras(c.about).map((p) => "<p>" + esc(p) + "</p>").join("") + "</section>" : "",
    lines(c.features).length ? '<section class="sec"><h2>المميزات</h2><div class="fg">' + featuresHtml(c.features) + "</div></section>" : "",
    lines(c.notes).length ? '<section class="sec"><h2>ما الجديد' + (c.version ? " في " + esc(c.version) : "") + '</h2><div class="tl">' + notesHtml(c.notes) + "</div></section>" : "",
    lines(c.steps).length ? '<section class="sec"><h2>طريقة التثبيت</h2><ol class="st">' + lines(c.steps).map((x) => "<li>" + esc(x) + "</li>").join("") + "</ol></section>" : "",
    paras(c.faq).length ? '<section class="sec"><h2>أسئلة شائعة</h2>' + faqHtml(c.faq) + "</section>" : "",
  ].join("");
  const title = esc(c.name) + (c.version ? " " + esc(c.version) : "") + " — تحميل";
  const html = '<!doctype html><html lang="ar" dir="rtl"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover"><meta name="theme-color" content="#07060f"><title>' + title + '</title><meta name="description" content="' + esc(c.tagline) + '"><meta property="og:title" content="' + title + '"><meta property="og:description" content="' + esc(c.tagline) + '"><meta property="og:type" content="website"><style nonce="' + nonce + '">' + BASE_CSS + PAGE_CSS + '</style></head><body class="in"><main class="wrap"><header class="hero">' + LOGO + '<h1 class="hname">' + esc(c.name) + '</h1><p class="tagl">' + esc(c.tagline) + '</p><div class="chips">' + chips + "</div>" + (c.notice ? '<div class="notice">' + esc(c.notice) + "</div>" : "") + cta + '<p class="sub">ملف APK' + (c.size ? " · " + esc(c.size) : "") + (c.platform ? " · " + esc(c.platform) : "") + "</p></header>" + sections + '<footer class="foot"><div class="row"><a class="btn" href="/report">بلّغ عن مشكلة</a></div><p>' + esc(c.footer) + "</p></footer></main>" + (url ? '<div class="stick"><span>' + esc(c.name) + (c.version ? " " + esc(c.version) : "") + '</span><a class="cta" href="' + esc(url) + '" rel="noopener noreferrer nofollow">' + btn + "</a></div>" : "") + "</body></html>";
  return new Response(html, { headers: { "content-type": "text/html; charset=utf-8", "content-security-policy": csp, ...SEC } });
}

// ================= staff side =================
function checkUrl(v, hosts, admin) {
  if (!v) return "";
  let u;
  try { u = new URL(v); } catch (e) { throw "رابط غير صالح"; }
  if (u.protocol !== "https:") throw "الرابط لازم يبدأ بـ https://";
  if (u.username || u.password) throw "رابط غير صالح";
  if (!admin) {
    const h = u.hostname.toLowerCase();
    if (!hosts.some((x) => h === x || h.endsWith("." + x))) throw "هذا الموقع غير مسموح. المسموح: " + hosts.join("، ");
  }
  return u.toString();
}

export async function siteAdmin(p, env, ip, sess, can, body, actor, no) {
  if (p !== "site" && p !== "site-save") return null;
  const admin = sess.role === "admin";
  if (!(admin || can("site") || can("dllink"))) return no();
  const st = await load(env);
  if (p === "site") return json({ cfg: merged(st), hosts: admin ? hostsOf(st).join("\n") : null, by: st.by || "", t: st.t || 0, canSite: admin || can("site"), canLink: admin || can("dllink"), admin });
  const cur = merged(st), next = { ...st }, changed = [];
  const f = body.fields && typeof body.fields === "object" ? body.fields : {};
  try {
    for (const k of Object.keys(f)) {
      if (!(k in GROUP)) continue;
      let v = norm(f[k]);
      if (v.length > MAXLEN[k]) throw "الحقل طويل: " + k;
      if (k === "url") v = checkUrl(v, hostsOf(st), admin);
      if (v === norm(cur[k])) continue;
      if (GROUP[k] === "link" ? !(admin || can("dllink")) : !(admin || can("site"))) return no();
      next[k] = v; changed.push(k);
    }
    if (body.hosts !== undefined) {
      const hs = String(body.hosts).split(/\r?\n/).map((x) => x.trim().toLowerCase()).filter(Boolean);
      if (hs.some((x) => !/^[a-z0-9.-]{3,80}$/.test(x))) throw "اسم موقع غير صالح في القائمة";
      if (JSON.stringify(hs) !== JSON.stringify(hostsOf(st))) { if (!admin) return no(); next.hosts = hs; changed.push("hosts"); }
    }
  } catch (e) { if (typeof e === "string") return json({ error: e }, 400); throw e; }
  if (!changed.length) return json({ ok: true, changed: [] });
  next.by = actor; next.t = Date.now();
  await env.SKINS.put(KEY, JSON.stringify(next));
  let why = changed.join(", ");
  if (changed.includes("url")) { try { why += " → " + new URL(next.url).hostname; } catch (e) { why += " → (بدون رابط)"; } }
  await logEvent(env, { type: "site_save", ip, target: "download", reason: why, by: actor });
  return json({ ok: true, changed });
}
