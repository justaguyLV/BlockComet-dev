import { BASE_CSS } from "./style.js";
import { logEvent } from "./admin.js";

// ---- public download page (/download) + the staff-side API behind the "التحميل" tab of the developer panel ----
const KEY = "site:download";
const GROUP = { // which permission may change a field: "link" = dllink, "content" = site
  url: "link", version: "link", date: "link", size: "link", btn: "link",
  logo: "content", shots: "content", oldintro: "content", old: "link",
  theme: "content",
  name: "content", tagline: "content", platform: "content", notice: "content", about: "content", features: "content", notes: "content", steps: "content", faq: "content", footer: "content",
};
const MAXLEN = { url: 600, version: 30, date: 40, size: 30, btn: 40, name: 40, tagline: 200, platform: 80, notice: 300, oldintro: 300, about: 3000, features: 3000, notes: 6000, steps: 1500, faq: 4000, footer: 200 };
const DEFAULT_HOSTS = ["mediafire.com", "github.com", "drive.google.com", "mega.nz", "dropbox.com"];
const DEFAULTS = {
  url: "", version: "", date: "", size: "", btn: "تحميل اللانشر",
  name: "BlockComet Launcher",
  tagline: "لانشر Minecraft: Java Edition للأندرويد، بإصدارات Fabric جاهزة وواجهة عربية كاملة وتخصيص عميق.",
  platform: "Android 6.0 أو أحدث",
  notice: "",
  about: "BlockComet لانشر لتشغيل Minecraft: Java Edition على الأندرويد، مبني على Copper Launcher ومرخّص LGPL-3.0.\n\nتقدر تلعب بحساب محلي بالاسم فقط، أو بحساب Microsoft. ماينكرافت نفسها غير مضمّنة في ملف اللانشر، واللانشر غير تابع لـ Mojang أو Microsoft.",
  features: "[bolt] إصدارات جاهزة — عند أول تشغيل يجهّز لك إصدارات Meteor لـ 1.20.1 و1.20.2 و1.20.4 و1.20.6 و1.21.1 وأحدث ما توفّر، مع Fabric وFabric API\n[user] حساب محلي — اكتب اسمك والعب بدون تسجيل دخول Microsoft، أو ادخل بحساب Microsoft إذا تحب\n[skin] محرر السكنات — اختر سكنًا من المكتبة بضغطة واحدة، وشاركه ليراه لاعبو BlockComet الآخرون\n[palette] Color Studio — عشرة ألوان بقيم hex/RGB وست قوالب جاهزة ومعاينة مباشرة (الألوان الدقيقة تحتاج Android 11 أو أحدث)\n[font] خطوط وخلفيات — 20 خطًا جاهزًا واستيراد أي خط TTF/OTF، وخلفية صورة أو GIF أو فيديو\n[share] شارك مظهرك — صدّر ألوانك وخطك ولغتك وخلفيتك في ملف واحد ويستورده صديقك\n[package] تصفّح المحتوى — ثبّت المودات والعوالم (منها عوالم CurseForge) من داخل اللانشر\n[video] تسجيل الفيديو — سجّل لعبك من داخل اللعبة وشاهد تسجيلاتك في «My videos»\n[globe] 46 لغة — وواجهة عربية كاملة من اليمين لليسار بخط Tajawal",
  notes: "",
  logo: "", shots: [], old: [], theme: {},
  oldintro: "جوالك ضعيف أو الإصدار الأحدث ما اشتغل معك؟ جرّب إصدارًا أقدم وأخف من القائمة.",
  steps: "حمّل ملف APK من زر التحميل\nافتح الملف، وإذا طلب النظام فعّل «التثبيت من هذا المصدر»\nثبّت اللانشر وافتحه، ثم اختر «حساب محلي» واكتب اسمك، أو سجّل دخولك بحساب Microsoft\nاختر إصدارًا من الشريط السفلي واضغط Play",
  faq: "هل اللانشر مجاني؟\nنعم، برنامج حر مرخّص LGPL-3.0.\n\nهل لازم حساب Microsoft؟\nلا، تقدر تدخل بحساب محلي وتكتب اسمك وتلعب. حساب Microsoft يفيدك مع السيرفرات الأونلاين اللي تتحقق من الحساب.\n\nهل يشتغل على جوالي؟\nيحتاج Android 6.0 أو أحدث. جُرّب على محاكي Android 11 ولم يُختبر على أجهزة كثيرة، فإذا واجهتك مشكلة بلّغ عنها مع نوع جهازك.\n\nكيف أغيّر شكل اللانشر؟\nمن الإعدادات ثم مظهر اللانشر: Color Studio والخطوط والخلفية.\n\nما هو Meteor Client؟\nعميل مفتوح المصدر للاعبين، وبعض السيرفرات تمنعه. استخدامه على مسؤوليتك والتزم بقوانين كل سيرفر.\n\nكيف أبلّغ عن مشكلة؟\nاضغط «بلّغ عن مشكلة» أسفل الصفحة واختر القسم وأرفق صورة إذا تحب.",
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
const IMG_ID = /^[0-9a-f]{16}$/;
const MAX_SHOTS = 12, MAX_OLD = 15, MAX_IMGS = 40, MAX_IMG_BYTES = 1500000;
const safeUrl = (v) => { try { const u = new URL(v); return u.protocol === "https:" ? u.toString() : ""; } catch (e) { return ""; } };

function galleryHtml(shots) {
  const ok = (Array.isArray(shots) ? shots : []).filter((x) => x && IMG_ID.test(x.id || ""));
  if (!ok.length) return "";
  return '<section class="sec"><h2>لقطات من اللانشر</h2><div class="gal">' + ok.map((x) => '<figure><a href="/media/' + x.id + '" target="_blank" rel="noopener"><img loading="lazy" decoding="async" alt="' + esc(x.cap || "لقطة من اللانشر") + '" src="/media/' + x.id + '"></a>' + (x.cap || x.ver ? "<figcaption>" + (x.ver ? '<span class="vb">' + esc(x.ver) + "</span>" : "") + esc(x.cap || "") + "</figcaption>" : "") + "</figure>").join("") + "</div></section>";
}
function oldHtml(old, intro) {
  const rows = (Array.isArray(old) ? old : []).filter((o) => o && o.v);
  if (!rows.length) return "";
  return '<section class="sec" id="old"><h2>إصدارات قديمة</h2>' + (intro ? "<p>" + esc(intro) + "</p>" : "") + '<div class="ol">' + rows.map((o) => { const u = safeUrl(o.url); return '<div class="or"><div class="oi"><b>' + esc(o.v) + "</b>" + ([o.date, o.size].filter(Boolean).length ? '<div class="m2">' + [o.date, o.size].filter(Boolean).map(esc).join(" · ") + "</div>" : "") + (o.note ? '<span class="chip sm">' + esc(o.note) + "</span>" : "") + "</div>" + (u ? '<a class="btn dl" href="' + esc(u) + '" rel="noopener noreferrer nofollow">تحميل</a>' : "") + "</div>"; }).join("") + "</div></section>";
}

// ---- page colours ----
const THEME_KEYS = ["cy", "vio", "pink", "void", "bg1", "card", "ink", "mut"];
const DEFAULT_THEME = { cy: "#5ee7ff", vio: "#8b5cf6", pink: "#ff4fa3", void: "#07060f", bg1: "#0c0922", card: "#161230", ink: "#ecebff", mut: "#9a98c0" };
const HEX = /^#[0-9a-f]{6}$/i;
const lum = (h) => { const c = [1, 3, 5].map((i) => parseInt(h.slice(i, i + 2), 16) / 255).map((v) => (v <= 0.03928 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4))); return 0.2126 * c[0] + 0.7152 * c[1] + 0.0722 * c[2]; };
const contrast = (a, b) => { const x = lum(a), y = lum(b); return (Math.max(x, y) + 0.05) / (Math.min(x, y) + 0.05); };
function normTheme(t) { const o = {}; for (const k of THEME_KEYS) { const v = t && typeof t[k] === "string" ? t[k].toLowerCase() : ""; o[k] = HEX.test(v) ? v : DEFAULT_THEME[k]; } return o; }
function themeCss(t0) {
  const t = normTheme(t0);
  const stops = [t.cy, t.vio, t.pink], worst = (c) => Math.min(...stops.map((x) => contrast(x, c)));
  const on = worst("#0b0820") >= worst("#ffffff") ? "#0b0820" : "#ffffff"; // text colour that stays readable over every colour of the button gradient
  return ":root{" + THEME_KEYS.map((k) => "--" + k + ":" + t[k]).join(";") + ";--on:" + on + ";--line:color-mix(in srgb,var(--vio) 22%,transparent);color-scheme:" + (lum(t.void) > 0.5 ? "light" : "dark") + "}\n";
}

const lines = (s) => norm(s).split("\n").map((x) => x.trim()).filter(Boolean);
const paras = (s) => norm(s).split(/\n\s*\n/).map((x) => x.trim()).filter(Boolean);

const ICONS = {
  bolt: '<path d="M13 2 3 14h9l-1 8 10-12h-9l1-8z"/>',
  user: '<path d="M20 21v-2a4 4 0 0 0-4-4H8a4 4 0 0 0-4 4v2"/><circle cx="12" cy="7" r="4"/>',
  skin: '<path d="M20.38 3.46 16 2a4 4 0 0 1-8 0L3.62 3.46a2 2 0 0 0-1.34 2.23l.58 3.47a1 1 0 0 0 .99.84H6v10c0 1.1.9 2 2 2h8a2 2 0 0 0 2-2V10h2.15a1 1 0 0 0 .99-.84l.58-3.47a2 2 0 0 0-1.34-2.23z"/>',
  palette: '<path d="M12 22a1 1 0 0 1 0-20 10 9 0 0 1 10 9 5 5 0 0 1-5 5h-2.25a1.75 1.75 0 0 0-1.4 2.8l.3.4a1.75 1.75 0 0 1-1.4 2.8z"/><circle cx="13.5" cy="6.5" r=".6"/><circle cx="17.5" cy="10.5" r=".6"/><circle cx="6.5" cy="12.5" r=".6"/><circle cx="8.5" cy="7.5" r=".6"/>',
  font: '<path d="M4 7V4h16v3M9 20h6M12 4v16"/>',
  share: '<circle cx="18" cy="5" r="3"/><circle cx="6" cy="12" r="3"/><circle cx="18" cy="19" r="3"/><path d="m8.6 13.5 6.8 4M15.4 6.5l-6.8 4"/>',
  globe: '<circle cx="12" cy="12" r="10"/><path d="M2 12h20M12 2a15.3 15.3 0 0 1 4 10 15.3 15.3 0 0 1-4 10 15.3 15.3 0 0 1-4-10 15.3 15.3 0 0 1 4-10z"/>',
  package: '<path d="m16.5 9.4-9-5.2M21 16V8a2 2 0 0 0-1-1.7l-7-4a2 2 0 0 0-2 0l-7 4A2 2 0 0 0 3 8v8a2 2 0 0 0 1 1.7l7 4a2 2 0 0 0 2 0l7-4a2 2 0 0 0 1-1.7zM3.3 7 12 12l8.7-5M12 22V12"/>',
  video: '<path d="m22 8-6 4 6 4V8z"/><rect x="2" y="6" width="14" height="12" rx="2"/>',
  download: '<path d="M21 15v4a2 2 0 0 1-2 2H5a2 2 0 0 1-2-2v-4M7 10l5 5 5-5M12 15V3"/>',
  star: '<path d="m12 2 3.1 6.3 6.9 1-5 4.9 1.2 6.8-6.2-3.2L5.8 21 7 14.2 2 9.3l6.9-1z"/>',
  heart: '<path d="M19 14c1.5-1.5 3-3.2 3-5.5A5.5 5.5 0 0 0 16.5 3c-1.8 0-3 .5-4.5 2-1.5-1.5-2.7-2-4.5-2A5.5 5.5 0 0 0 2 8.5c0 2.3 1.5 4 3 5.5l7 7z"/>',
  code: '<path d="m16 18 6-6-6-6M8 6l-6 6 6 6"/>',
  mobile: '<rect x="5" y="2" width="14" height="20" rx="2"/><path d="M12 18h.01"/>',
  shield: '<path d="M12 22s8-4 8-10V5l-8-3-8 3v7c0 6 8 10 8 10z"/>',
  sparkles: '<path d="m12 3 1.9 5.1L19 10l-5.1 1.9L12 17l-1.9-5.1L5 10l5.1-1.9z"/>',
};
const iconSvg = (n) => '<svg viewBox="0 0 24 24" width="24" height="24" fill="none" stroke="currentColor" stroke-width="1.8" stroke-linecap="round" stroke-linejoin="round" aria-hidden="true">' + (ICONS[n] || ICONS.sparkles) + "</svg>";
// a feature line is "[icon] title — description"; any emoji typed at the start is dropped so the page keeps one clean icon style
function featuresHtml(s) {
  return lines(s).map((l) => {
    let name = "sparkles", rest = l;
    const m = /^\[([a-z]+)\]\s*(.*)$/.exec(l);
    if (m) { name = m[1]; rest = m[2]; } else rest = l.replace(/^[\p{Extended_Pictographic}\uFE0F\u200D\s]+/u, "");
    const i = rest.search(/\s[—–]\s/);
    const title = i < 0 ? rest : rest.slice(0, i), desc = i < 0 ? "" : rest.slice(i).replace(/^\s[—–]\s/, "");
    return '<div class="fc"><div class="ic">' + iconSvg(name) + '</div><div><b>' + esc(title) + '</b>' + (desc ? '<p>' + esc(desc) + '</p>' : '') + '</div></div>';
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
.hero .logo{width:112px;height:112px;filter:drop-shadow(0 0 28px color-mix(in srgb,var(--cy) 55%,transparent));animation:float 6s ease-in-out infinite}
@keyframes float{50%{transform:translateY(-8px)}}
.hname{margin:14px 0 6px;font-size:clamp(30px,8vw,52px);line-height:1.15;font-weight:900;letter-spacing:-.5px;background:linear-gradient(120deg,var(--ink) 20%,color-mix(in srgb,var(--cy) 30%,var(--ink)) 55%,color-mix(in srgb,var(--vio) 40%,var(--ink)));-webkit-background-clip:text;background-clip:text;color:transparent}
.tagl{margin:0 auto 18px;max-width:560px;color:var(--mut);font-size:16.5px;line-height:1.8}
.chips{display:flex;flex-wrap:wrap;gap:8px;justify-content:center;margin-bottom:22px}
.chip{padding:6px 14px;border-radius:999px;border:1px solid var(--line);background:color-mix(in srgb,var(--ink) 5%,transparent);font-size:13.5px;color:color-mix(in srgb,var(--ink) 85%,var(--mut));backdrop-filter:blur(8px)}
.chip b{color:var(--cy)}
.notice{max-width:600px;margin:0 auto 20px;padding:12px 16px;border-radius:14px;border:1px solid color-mix(in srgb,var(--pink) 40%,transparent);background:color-mix(in srgb,var(--pink) 10%,transparent);color:color-mix(in srgb,var(--pink) 45%,var(--ink))}
.cta{display:inline-flex;align-items:center;justify-content:center;gap:12px;font-weight:800;font-size:19px;padding:17px 34px;border-radius:999px;color:var(--on);background:linear-gradient(135deg,var(--cy),var(--vio) 62%,var(--pink));box-shadow:inset 0 0 0 1px rgba(255,255,255,.25),0 18px 50px -14px color-mix(in srgb,var(--vio) 95%,transparent),0 0 70px -14px color-mix(in srgb,var(--cy) 70%,transparent);transition:transform .15s,filter .15s;animation:glow 3.2s ease-in-out infinite alternate}
.cta:hover{transform:translateY(-2px) scale(1.03);filter:brightness(1.1)}
.cta:active{transform:scale(.98)}
.cta:focus-visible{outline:3px solid #fff;outline-offset:3px}
.cta.off{background:color-mix(in srgb,var(--ink) 8%,transparent);color:var(--mut);box-shadow:none;animation:none;cursor:default}
@keyframes glow{to{box-shadow:inset 0 0 0 1px rgba(255,255,255,.25),0 22px 60px -12px color-mix(in srgb,var(--pink) 70%,transparent),0 0 90px -10px color-mix(in srgb,var(--vio) 80%,transparent)}}
.sub{margin:14px 0 0;color:var(--mut);font-size:13.5px}
.sec{margin-top:34px;animation:rise .7s both}
.sec:nth-of-type(2){animation-delay:.08s}.sec:nth-of-type(3){animation-delay:.16s}.sec:nth-of-type(4){animation-delay:.24s}
@keyframes rise{from{opacity:0;transform:translateY(16px)}}
.sec>h2{margin:0 0 14px;font-size:22px;font-weight:800;display:flex;align-items:center;gap:10px}
.sec>h2::before{content:"";width:6px;height:24px;border-radius:4px;background:linear-gradient(180deg,var(--cy),var(--vio))}
.sec p{margin:0 0 10px;line-height:1.9;color:color-mix(in srgb,var(--ink) 90%,var(--void))}
.fg{display:grid;grid-template-columns:repeat(auto-fit,minmax(250px,1fr));gap:12px}
.fc{display:flex;gap:12px;align-items:flex-start;padding:14px;border-radius:16px;border:1px solid var(--line);background:var(--glass);backdrop-filter:blur(12px);transition:transform .2s,border-color .2s}
.fc:hover{transform:translateY(-3px);border-color:color-mix(in srgb,var(--cy) 40%,transparent)}
.fc .ic{flex:none;width:44px;height:44px;border-radius:13px;display:grid;place-items:center;color:var(--cy);background:linear-gradient(135deg,color-mix(in srgb,var(--cy) 20%,transparent),color-mix(in srgb,var(--vio) 30%,transparent));border:1px solid color-mix(in srgb,var(--vio) 40%,transparent)}
.fc b{display:block;margin-bottom:2px}.fc p{margin:0;font-size:14px;line-height:1.7;color:var(--mut)}
.tl{border-inline-start:2px solid var(--line);padding-inline-start:18px;margin-inline-start:6px}
.tl h3{position:relative;margin:18px 0 8px;font-size:17px;color:var(--cy)}
.tl h3::before{content:"";position:absolute;inset-inline-start:-26px;top:7px;width:14px;height:14px;border-radius:50%;background:var(--vio);box-shadow:0 0 14px var(--vio)}
.tl h3:first-child{margin-top:0}.tl ul{margin:0 0 8px;padding-inline-start:20px;line-height:1.95;color:color-mix(in srgb,var(--ink) 90%,var(--void))}
ol.st{list-style:none;counter-reset:s;margin:0;padding:0;display:grid;gap:10px}
ol.st li{counter-increment:s;display:flex;gap:14px;align-items:center;padding:12px 14px;border-radius:16px;border:1px solid var(--line);background:var(--glass)}
ol.st li::before{content:counter(s);flex:none;width:34px;height:34px;border-radius:50%;display:grid;place-items:center;font-weight:800;color:var(--on);background:linear-gradient(135deg,var(--cy),var(--vio))}
details{border:1px solid var(--line);border-radius:16px;background:var(--glass);margin-bottom:10px;overflow:hidden}
summary{cursor:pointer;padding:14px 16px;font-weight:700;list-style:none;display:flex;justify-content:space-between;gap:10px}
summary::-webkit-details-marker{display:none}
summary::after{content:"+";color:var(--cy);font-size:22px;line-height:1;transition:transform .2s}
details[open] summary::after{transform:rotate(45deg)}
details>div{padding:0 16px 8px}
.logoimg{width:116px;height:116px;object-fit:contain;border-radius:28px;filter:drop-shadow(0 0 28px color-mix(in srgb,var(--cy) 50%,transparent));animation:float 6s ease-in-out infinite}
.gal{display:flex;gap:14px;overflow-x:auto;scroll-snap-type:x mandatory;padding:4px 2px 14px;scrollbar-width:thin}
.gal figure{flex:none;margin:0;scroll-snap-align:center;max-width:82vw}
.gal img{display:block;height:340px;width:auto;max-width:82vw;object-fit:cover;border-radius:18px;border:1px solid var(--line);box-shadow:0 18px 44px -20px rgba(0,0,0,.9),0 0 36px -14px color-mix(in srgb,var(--vio) 70%,transparent);background:var(--card)}
.gal figcaption{margin-top:8px;font-size:13.5px;color:var(--mut);display:flex;gap:8px;align-items:center}
.vb{padding:2px 10px;border-radius:999px;font-size:12px;font-weight:700;color:var(--on);background:linear-gradient(135deg,var(--cy),var(--vio))}
.ol{display:grid;gap:10px}
.or{display:flex;align-items:center;justify-content:space-between;gap:12px;padding:14px 16px;border-radius:16px;border:1px solid var(--line);background:var(--glass)}
.oi b{font-size:17px}.m2{color:var(--mut);font-size:13.5px;margin-top:2px}
.chip.sm{display:inline-block;margin-top:6px;padding:3px 10px;font-size:12.5px}
a.btn.dl{flex:none;padding:10px 20px;border-radius:999px;font-weight:800;color:var(--on);background:linear-gradient(135deg,var(--cy),var(--vio));border:0}
.oldlink{display:inline-block;margin-top:10px;color:var(--cy);font-size:14px;text-decoration:underline;text-underline-offset:4px}
.foot{margin-top:40px;text-align:center;color:var(--mut);font-size:13.5px}
.foot .row{justify-content:center;margin-bottom:14px}
.foot a.btn{display:inline-block;padding:10px 18px;border-radius:12px;border:1px solid var(--line);background:color-mix(in srgb,var(--ink) 7%,transparent);color:var(--ink);font-weight:700}
.stick{position:fixed;z-index:5;inset-inline:12px;bottom:max(12px,env(safe-area-inset-bottom));max-width:520px;margin:0 auto;display:flex;align-items:center;justify-content:space-between;gap:10px;padding:10px 12px 10px 14px;border-radius:999px;border:1px solid var(--line);background:color-mix(in srgb,var(--void) 84%,transparent);backdrop-filter:blur(16px);-webkit-backdrop-filter:blur(16px);box-shadow:0 14px 40px -12px rgba(0,0,0,.8)}
.stick span{font-weight:700;padding-inline-start:6px;min-width:0;overflow:hidden;text-overflow:ellipsis;white-space:nowrap}.stick .cta{font-size:15px;padding:10px 20px;animation:none;white-space:nowrap;flex:none}
@supports (animation-timeline:scroll()){.stick{opacity:0;pointer-events:none;animation:stk linear both;animation-timeline:scroll(root);animation-range:140px 320px}}
@keyframes stk{to{opacity:1;pointer-events:auto}}
@media(min-width:900px){.stick{display:none}body{padding-bottom:32px}}
#lg stop:first-child{stop-color:var(--vio)}#lg stop:last-child{stop-color:var(--cy)}
`;

// public image files uploaded from the panel (launcher picture, screenshots): served by random id, only PNG/JPEG/WebP
export async function mediaGet(env, id) {
  if (!IMG_ID.test(id)) return new Response("not found", { status: 404 });
  const { value, metadata } = await env.SKINS.getWithMetadata("simg:" + id, { type: "arrayBuffer" });
  if (!value) return new Response("not found", { status: 404 });
  return new Response(value, { headers: { "content-type": (metadata && metadata.ct) || "image/jpeg", "cache-control": "public, max-age=31536000, immutable", "x-content-type-options": "nosniff", "content-security-policy": "default-src 'none'; sandbox", "cross-origin-resource-policy": "same-origin" } });
}
function sniff(b) {
  const u = new Uint8Array(b.slice(0, 12));
  if (u[0] === 0x89 && u[1] === 0x50 && u[2] === 0x4e && u[3] === 0x47) return "image/png";
  if (u[0] === 0xff && u[1] === 0xd8 && u[2] === 0xff) return "image/jpeg";
  if (u[0] === 0x52 && u[1] === 0x49 && u[2] === 0x46 && u[3] === 0x46 && u[8] === 0x57 && u[9] === 0x45 && u[10] === 0x42 && u[11] === 0x50) return "image/webp";
  return "";
}

export async function downloadPage(env) {
  const c = merged(await load(env));
  const nonce = crypto.randomUUID().replace(/-/g, "");
  const csp = "default-src 'none'; style-src 'nonce-" + nonce + "'; img-src 'self'; base-uri 'none'; form-action 'none'; frame-ancestors 'none'; script-src 'none'";
  let url = "";
  try { const u = new URL(c.url); if (u.protocol === "https:") url = u.toString(); } catch (e) { /* no link yet */ }
  const btn = esc(c.btn || "تحميل");
  const chips = [c.version && "الإصدار <b>" + esc(c.version) + "</b>", c.date && esc(c.date), c.size && "الحجم " + esc(c.size), c.platform && esc(c.platform)].filter(Boolean).map((x) => '<span class="chip">' + x + "</span>").join("");
  const logoId = IMG_ID.test(c.logo || "") ? c.logo : "";
  const logoHtml = logoId ? '<img class="logoimg" alt="" src="/media/' + logoId + '">' : LOGO;
  const hasOld = (Array.isArray(c.old) ? c.old : []).some((o) => o && o.v);
  const cta = url ? '<a class="cta" href="' + esc(url) + '" rel="noopener noreferrer nofollow">' + ARROW + "<span>" + btn + "</span></a>" : '<span class="cta off">رابط التحميل غير متوفر حاليًا</span>';
  const sections = [
    paras(c.about).length ? '<section class="sec"><h2>عن اللانشر</h2>' + paras(c.about).map((p) => "<p>" + esc(p) + "</p>").join("") + "</section>" : "",
    lines(c.features).length ? '<section class="sec"><h2>المميزات</h2><div class="fg">' + featuresHtml(c.features) + "</div></section>" : "",
    galleryHtml(c.shots),
    lines(c.notes).length ? '<section class="sec"><h2>ما الجديد' + (c.version ? " في " + esc(c.version) : "") + '</h2><div class="tl">' + notesHtml(c.notes) + "</div></section>" : "",
    lines(c.steps).length ? '<section class="sec"><h2>طريقة التثبيت</h2><ol class="st">' + lines(c.steps).map((x) => "<li>" + esc(x) + "</li>").join("") + "</ol></section>" : "",
    oldHtml(c.old, c.oldintro),
    paras(c.faq).length ? '<section class="sec"><h2>أسئلة شائعة</h2>' + faqHtml(c.faq) + "</section>" : "",
  ].join("");
  const title = esc(c.name) + (c.version ? " " + esc(c.version) : "") + " — تحميل";
  const html = '<!doctype html><html lang="ar" dir="rtl"><head><meta charset="utf-8"><meta name="viewport" content="width=device-width,initial-scale=1,viewport-fit=cover"><meta name="theme-color" content="' + esc(normTheme(c.theme).void) + '"><title>' + title + '</title><meta name="description" content="' + esc(c.tagline) + '"><meta property="og:title" content="' + title + '"><meta property="og:description" content="' + esc(c.tagline) + '"><meta property="og:type" content="website"><style nonce="' + nonce + '">' + BASE_CSS + PAGE_CSS + themeCss(c.theme) + '</style></head><body class="in"><main class="wrap"><header class="hero">' + logoHtml + '<h1 class="hname">' + esc(c.name) + '</h1><p class="tagl">' + esc(c.tagline) + '</p><div class="chips">' + chips + "</div>" + (c.notice ? '<div class="notice">' + esc(c.notice) + "</div>" : "") + cta + '<p class="sub">ملف APK' + (c.size ? " · " + esc(c.size) : "") + (c.platform ? " · " + esc(c.platform) : "") + "</p>" + (hasOld ? '<a class="oldlink" href="#old">جوالك ضعيف؟ حمّل إصدارًا أقدم</a>' : "") + "</header>" + sections + '<footer class="foot"><div class="row"><a class="btn" href="/report">بلّغ عن مشكلة</a></div><p>' + esc(c.footer) + "</p></footer></main>" + (url ? '<div class="stick"><span>' + (c.version ? "الإصدار " + esc(c.version) : "BlockComet") + '</span><a class="cta" href="' + esc(url) + '" rel="noopener noreferrer nofollow">' + btn + "</a></div>" : "") + "</body></html>";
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

export async function siteAdmin(p, env, ip, sess, can, body, actor, no, req) {
  if (p !== "site" && p !== "site-save" && p !== "site-img-upload" && p !== "site-release") return null;
  const admin = sess.role === "admin";
  if (!(admin || can("site") || can("dllink"))) return no();
  if (p === "site-img-upload") {
    if (!(admin || can("site"))) return no();
    let f;
    try { f = await req.formData(); } catch (e) { return json({ error: "طلب غير صالح" }, 400); }
    const file = f.get("img");
    if (!file || typeof file !== "object" || !file.size) return json({ error: "ما في صورة" }, 400);
    if (file.size > MAX_IMG_BYTES) return json({ error: "الصورة كبيرة (الحد 1.5 ميغابايت)" }, 413);
    const buf = await file.arrayBuffer(), ct = sniff(buf);
    if (!ct) return json({ error: "الصورة لازم تكون PNG أو JPG أو WebP" }, 400);
    const all = await env.SKINS.list({ prefix: "simg:", limit: 200 });
    if (all.keys.length >= MAX_IMGS) return json({ error: "وصلت الحد الأقصى للصور (" + MAX_IMGS + ")، احذف لقطات قديمة واحفظ أولًا" }, 400);
    const id = [...crypto.getRandomValues(new Uint8Array(8))].map((x) => x.toString(16).padStart(2, "0")).join("");
    await env.SKINS.put("simg:" + id, buf, { metadata: { ct, t: Date.now() } });
    return json({ ok: true, id });
  }
  const st = await load(env);
  if (p === "site-release") { // publish a new version: the current one moves to the old-versions list
    if (!(admin || can("dllink"))) return no();
    const cur = merged(st);
    const ver = norm(body.version).slice(0, 30), raw = norm(body.url);
    if (!ver) return json({ error: "اكتب رقم الإصدار الجديد" }, 400);
    if (!raw) return json({ error: "اكتب رابط التحميل الجديد" }, 400);
    let url;
    try { url = checkUrl(raw.slice(0, 600), hostsOf(st), admin); } catch (e) { if (typeof e === "string") return json({ error: e }, 400); throw e; }
    if (norm(cur.version) && ver.toLowerCase() === norm(cur.version).toLowerCase()) return json({ error: "هذا هو الإصدار الحالي نفسه" }, 400);
    const old = Array.isArray(cur.old) ? cur.old.slice() : [];
    let archived = "";
    if (cur.url && norm(cur.version)) {
      const entry = { v: norm(cur.version).slice(0, 30), date: norm(cur.date).slice(0, 40), size: norm(cur.size).slice(0, 30), url: cur.url, note: norm(body.archiveNote).slice(0, 80) };
      const at = old.findIndex((o) => o.v === entry.v);
      if (at >= 0) old.splice(at, 1);
      old.unshift(entry); archived = entry.v;
    }
    if (old.length > MAX_OLD) old.length = MAX_OLD;
    const nx = { ...st, old, url, version: ver, date: norm(body.date).slice(0, 40), size: norm(body.size).slice(0, 30) };
    const notes = norm(body.notes);
    if (notes) {
      if (!(admin || can("site"))) return no();
      const ls = notes.split("\n").map((x) => x.trim()).filter(Boolean).map((x) => (/^[-•*]\s/.test(x) ? x : "- " + x));
      nx.notes = ("## " + ver + "\n" + ls.join("\n") + (cur.notes ? "\n" + cur.notes : "")).slice(0, MAXLEN.notes);
    }
    nx.by = actor; nx.t = Date.now();
    await env.SKINS.put(KEY, JSON.stringify(nx));
    await logEvent(env, { type: "site_release", ip, target: ver, reason: archived ? archived + " → قائمة القديمة" : "", by: actor });
    return json({ ok: true, archived });
  }
  if (p === "site") return json({ cfg: { ...merged(st), theme: normTheme(st.theme) }, themeDefaults: DEFAULT_THEME, hosts: admin ? hostsOf(st).join("\n") : null, by: st.by || "", t: st.t || 0, canSite: admin || can("site"), canLink: admin || can("dllink"), admin });
  const cur = merged(st), next = { ...st }, changed = [];
  const f = body.fields && typeof body.fields === "object" ? body.fields : {};
  try {
    const imgExists = async (id) => (await env.SKINS.list({ prefix: "simg:" + id, limit: 1 })).keys.length > 0;
    for (const k of Object.keys(f)) {
      if (!(k in GROUP)) continue;
      if (k === "theme") {
        if (!f.theme || typeof f.theme !== "object") throw "إعدادات الألوان غير صالحة";
        for (const kk of THEME_KEYS) if (f.theme[kk] !== undefined && !HEX.test(String(f.theme[kk]))) throw "لون غير صالح: " + kk;
        const t = normTheme(f.theme);
        if (contrast(t.ink, t.void) < 4) throw "لون النص ما يظهر بوضوح على لون الخلفية، غيّر أحدهما";
        if (contrast(t.ink, t.card) < 3) throw "لون النص ما يظهر بوضوح على لون البطاقات";
        if (contrast(t.mut, t.void) < 2.5) throw "لون النص الخافت ما يظهر على الخلفية";
        if (JSON.stringify(t) === JSON.stringify(normTheme(cur.theme))) continue;
        if (!(admin || can("site"))) return no();
        next.theme = t; changed.push("theme");
        continue;
      }
      if (k === "logo" || k === "shots" || k === "old") {
        let v;
        if (k === "logo") {
          v = String(f.logo || "");
          if (v && (!IMG_ID.test(v) || !(await imgExists(v)))) throw "صورة اللانشر غير صالحة";
        } else if (k === "shots") {
          if (!Array.isArray(f.shots) || f.shots.length > MAX_SHOTS) throw "اللقطات: الحد الأقصى " + MAX_SHOTS;
          v = [];
          for (const x of f.shots) {
            const id = String((x && x.id) || "");
            if (!IMG_ID.test(id) || !(await imgExists(id))) throw "إحدى اللقطات غير صالحة";
            v.push({ id, cap: norm(x.cap).slice(0, 90), ver: norm(x.ver).slice(0, 20) });
          }
        } else {
          if (!Array.isArray(f.old) || f.old.length > MAX_OLD) throw "الإصدارات القديمة: الحد الأقصى " + MAX_OLD;
          v = f.old.map((x) => {
            const ver = norm(x && x.v).slice(0, 30);
            if (!ver) throw "كل إصدار قديم لازم له اسم أو رقم";
            if (!norm(x.url)) throw "الإصدار " + ver + " بدون رابط";
            return { v: ver, date: norm(x.date).slice(0, 40), size: norm(x.size).slice(0, 30), url: checkUrl(norm(x.url).slice(0, 600), hostsOf(st), admin), note: norm(x.note).slice(0, 80) };
          });
        }
        if (JSON.stringify(v) === JSON.stringify(cur[k])) continue;
        if (GROUP[k] === "link" ? !(admin || can("dllink")) : !(admin || can("site"))) return no();
        next[k] = v; changed.push(k);
        continue;
      }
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
  if (changed.includes("logo") || changed.includes("shots")) { // drop uploaded pictures that no page field uses any more (but keep fresh uploads that are not saved yet)
    const used = new Set([next.logo, ...(next.shots || []).map((x) => x.id)].filter(Boolean));
    const all = await env.SKINS.list({ prefix: "simg:", limit: 200 });
    for (const k of all.keys) { const id = k.name.slice(5); if (!used.has(id) && ((k.metadata && k.metadata.t) || 0) < Date.now() - 3600000) await env.SKINS.delete(k.name); }
  }
  let why = changed.join(", ");
  if (changed.includes("url")) { try { why += " → " + new URL(next.url).hostname; } catch (e) { why += " → (بدون رابط)"; } }
  await logEvent(env, { type: "site_save", ip, target: "download", reason: why, by: actor });
  return json({ ok: true, changed });
}
