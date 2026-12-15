'use strict';

// --- Minimal Persian / Jalali Formatters for Renderer ---
const FA_DIGITS = ['۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹'];

function t(key) {
  return window.SourcI18n ? window.SourcI18n.t(key) : key;
}

function getLang() {
  return window.SourcI18n ? window.SourcI18n.getLang() : 'fa';
}

function toFa(v) {
  if (getLang() !== 'fa') return String(v ?? '');
  return String(v ?? '').replace(/\d/g, (d) => FA_DIGITS[Number(d)]);
}

function gregorianToJalali(gy, gm, gd) {
  const gdm = [0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334];
  const gy2 = gm > 2 ? gy + 1 : gy;
  let days = 355666 + 365 * gy + Math.floor((gy2 + 3) / 4) - Math.floor((gy2 + 99) / 100) + Math.floor((gy2 + 399) / 400) + gd + gdm[gm - 1];
  let jy = -1595 + 33 * Math.floor(days / 12053);
  days %= 12053;
  jy += 4 * Math.floor(days / 1461);
  days %= 1461;
  if (days > 365) {
    jy += Math.floor((days - 1) / 365);
    days = (days - 1) % 365;
  }
  const jm = days < 186 ? 1 + Math.floor(days / 31) : 7 + Math.floor((days - 186) / 30);
  const jd = days < 186 ? 1 + (days % 31) : 1 + ((days - 186) % 30);
  return { year: jy, month: jm, day: jd };
}

function formatShamsiDate(epochMs) {
  const lang = getLang();
  if (!epochMs || epochMs <= 0) {
    return lang === 'en' ? 'Unlimited' : lang === 'ru' ? 'Бессрочно' : 'نامحدود';
  }
  if (lang === 'en') {
    const d = new Date(epochMs);
    const y = d.getFullYear();
    const m = String(d.getMonth() + 1).padStart(2, '0');
    const day = String(d.getDate()).padStart(2, '0');
    return `${y}-${m}-${day}`;
  }
  if (lang === 'ru') {
    const d = new Date(epochMs);
    const y = d.getFullYear();
    const m = String(d.getMonth() + 1).padStart(2, '0');
    const day = String(d.getDate()).padStart(2, '0');
    return `${day}.${m}.${y}`;
  }
  const d = new Date(epochMs + 3.5 * 3600 * 1000);
  const j = gregorianToJalali(d.getUTCFullYear(), d.getUTCMonth() + 1, d.getUTCDate());
  return toFa(`${String(j.year).padStart(4, '0')}/${String(j.month).padStart(2, '0')}/${String(j.day).padStart(2, '0')}`);
}

function formatRelative(ms) {
  const lang = getLang();
  if (!ms || ms <= 0) {
    return lang === 'en' ? 'Not updated' : lang === 'ru' ? 'Не обновлялось' : 'به‌روزرسانی نشده';
  }
  const diff = Math.max(0, Math.floor((Date.now() - ms) / 1000));
  if (lang === 'en') {
    if (diff < 60) return 'Just now';
    if (diff < 3600) return `${Math.floor(diff / 60)}m ago`;
    if (diff < 86400) return `${Math.floor(diff / 3600)}h ago`;
    return formatShamsiDate(ms);
  }
  if (lang === 'ru') {
    if (diff < 60) return 'Только что';
    if (diff < 3600) return `${Math.floor(diff / 60)} мин назад`;
    if (diff < 86400) return `${Math.floor(diff / 3600)} ч назад`;
    return formatShamsiDate(ms);
  }
  if (diff < 60) return 'لحظاتی پیش';
  if (diff < 3600) return `${toFa(Math.floor(diff / 60))} دقیقه پیش`;
  if (diff < 86400) return `${toFa(Math.floor(diff / 3600))} ساعت پیش`;
  return formatShamsiDate(ms);
}

function formatBytesShort(bytes) {
  const lang = getLang();
  const b = Math.max(0, Number(bytes) || 0);
  const kb = 1024;
  const mb = kb * 1024;
  const gb = mb * 1024;
  const tb = gb * 1024;
  const fmt = (n) => {
    const r = Math.round(n * 10) / 10;
    return Math.abs(r - Math.trunc(r)) < 0.05 ? String(Math.trunc(r)) : r.toFixed(1);
  };
  if (lang === 'en') {
    if (b >= tb) return `${fmt(b / tb)} TB`;
    if (b >= gb) return `${fmt(b / gb)} GB`;
    if (b >= mb) return `${fmt(b / mb)} MB`;
    if (b >= kb) return `${fmt(b / kb)} KB`;
    return `${b} B`;
  }
  if (lang === 'ru') {
    if (b >= tb) return `${fmt(b / tb)} ТБ`;
    if (b >= gb) return `${fmt(b / gb)} ГБ`;
    if (b >= mb) return `${fmt(b / mb)} МБ`;
    if (b >= kb) return `${fmt(b / kb)} КБ`;
    return `${b} Б`;
  }
  if (b >= tb) return toFa(`${fmt(b / tb)} ترابایت`);
  if (b >= gb) return toFa(`${fmt(b / gb)} گیگ`);
  if (b >= mb) return toFa(`${fmt(b / mb)} مگ`);
  if (b >= kb) return toFa(`${fmt(b / kb)} کیلوبایت`);
  return toFa(`${b} بایت`);
}

function formatRemainingVolume(up, down, total) {
  const lang = getLang();
  const used = Math.max(0, up || 0) + Math.max(0, down || 0);
  if (!total || total <= 0) {
    if (lang === 'en') return used > 0 ? `Unlimited (${formatBytesShort(used)} used)` : 'Unlimited traffic';
    if (lang === 'ru') return used > 0 ? `Безлимит (использовано ${formatBytesShort(used)})` : 'Безлимитный трафик';
    return used > 0 ? `حجم نامحدود (${formatBytesShort(used)} مصرف‌شده)` : 'حجم نامحدود';
  }
  const rem = Math.max(0, total - used);
  if (lang === 'en') {
    if (rem === 0) return `Traffic depleted (of ${formatBytesShort(total)})`;
    return `${formatBytesShort(rem)} of ${formatBytesShort(total)} left`;
  }
  if (lang === 'ru') {
    if (rem === 0) return `Трафик исчерпан (из ${formatBytesShort(total)})`;
    return `Осталось ${formatBytesShort(rem)} из ${formatBytesShort(total)}`;
  }
  if (rem === 0) return `حجم تمام شده (از ${formatBytesShort(total)})`;
  return `${formatBytesShort(rem)} از ${formatBytesShort(total)} باقی مونده`;
}

function formatRemainingDays(expireSec) {
  const lang = getLang();
  if (!expireSec || expireSec <= 0) {
    return {
      text: lang === 'en' ? 'No expiration' : lang === 'ru' ? 'Без срока' : 'مدت نامحدود',
      expired: false
    };
  }
  const diff = expireSec * 1000 - Date.now();
  if (diff <= 0) {
    return {
      text: lang === 'en' ? 'Expired' : lang === 'ru' ? 'Истекла' : 'منقضی شده',
      expired: true
    };
  }
  const hours = Math.floor(diff / 3600000);
  const days = Math.floor(hours / 24);
  if (lang === 'en') {
    if (days >= 1) return { text: `${days}d left`, expired: false };
    if (hours >= 1) return { text: `${hours}h left`, expired: false };
    return { text: '< 1h left', expired: false };
  }
  if (lang === 'ru') {
    if (days >= 1) return { text: `Осталось ${days} дн.`, expired: false };
    if (hours >= 1) return { text: `Осталось ${hours} ч.`, expired: false };
    return { text: 'Менее 1 ч.', expired: false };
  }
  if (days >= 1) return { text: `${toFa(days)} روز تا پایان`, expired: false };
  if (hours >= 1) return { text: `${toFa(hours)} ساعت تا پایان`, expired: false };
  return { text: 'کمتر از ۱ ساعت تا پایان', expired: false };
}

const regionNameCache = {};
function localizedCountryName(code, fallbackFa) {
  const lang = getLang();
  if (lang === 'fa') return fallbackFa || '';
  const upper = String(code || '').trim().toUpperCase();
  if (!upper || upper === 'UN' || upper.length !== 2) return '';
  try {
    if (!regionNameCache[lang]) {
      regionNameCache[lang] = new Intl.DisplayNames([lang], { type: 'region' });
    }
    return regionNameCache[lang].of(upper) || upper;
  } catch {
    return upper;
  }
}

function localizedExitLocation(code, cityRaw, fallbackFa) {
  const lang = getLang();
  if (lang === 'fa') return fallbackFa || '';
  const cName = localizedCountryName(code, fallbackFa);
  const city = String(cityRaw || '').trim();
  if (cName && city) return `${cName} · ${city}`;
  if (cName) return cName;
  return fallbackFa || '';
}

function localizeSubName(sub) {
  if (!sub) return '';
  const lang = getLang();
  const raw = String(sub.name || '').trim();
  if (lang === 'fa') return raw;
  if (sub.isStandalone && raw === 'کانفیگ‌های تکی') {
    return lang === 'ru' ? 'Отдельные конфиги' : 'Standalone Configs';
  }
  if (!sub.isCustomName) {
    if (raw === 'اشتراک من') {
      return lang === 'ru' ? 'Моя подписка' : 'My Subscription';
    }
    if (raw.startsWith('اشتراک ')) {
      const suffix = raw
        .slice('اشتراک '.length)
        .trim()
        .replace(/[۰-۹]/g, (ch) => String(FA_DIGITS.indexOf(ch)));
      if (/^\d+$/.test(suffix)) {
        return lang === 'ru' ? `Подписка ${suffix}` : `Subscription ${suffix}`;
      }
    }
  }
  return raw;
}

function formatSpeed(bps) {
  const s = Math.max(0, Number(bps) || 0);
  if (s >= 1024 * 1024) return `${(s / (1024 * 1024)).toFixed(1)} MB/s`;
  if (s >= 1024) return `${Math.round(s / 1024)} KB/s`;
  return `${Math.round(s)} B/s`;
}

function formatDuration(ms) {
  const sec = Math.max(0, Math.floor(ms / 1000));
  const h = String(Math.floor(sec / 3600)).padStart(2, '0');
  const m = String(Math.floor((sec % 3600) / 60)).padStart(2, '0');
  const s = String(sec % 60).padStart(2, '0');
  return toFa(`${h}:${m}:${s}`);
}

// --- Crisp Inline SVG Country Flags (Windows Segoe UI Emoji omits regional-indicator country flags) ---
const FLAG_SVG_BODY = {
  DE: '<rect width="24" height="5.34" fill="#111"/><rect y="5.33" width="24" height="5.34" fill="#DD0000"/><rect y="10.66" width="24" height="5.34" fill="#FFCE00"/>',
  NL: '<rect width="24" height="5.34" fill="#AE1C28"/><rect y="5.33" width="24" height="5.34" fill="#FFF"/><rect y="10.66" width="24" height="5.34" fill="#21468B"/>',
  CH: '<rect width="24" height="16" fill="#D52B1E"/><rect x="10" y="3" width="4" height="10" fill="#FFF"/><rect x="7" y="6" width="10" height="4" fill="#FFF"/>',
  FR: '<rect width="8" height="16" fill="#002395"/><rect x="8" width="8" height="16" fill="#FFF"/><rect x="16" width="8" height="16" fill="#ED2939"/>',
  IT: '<rect width="8" height="16" fill="#009246"/><rect x="8" width="8" height="16" fill="#FFF"/><rect x="16" width="8" height="16" fill="#CE2B37"/>',
  IE: '<rect width="8" height="16" fill="#169B62"/><rect x="8" width="8" height="16" fill="#FFF"/><rect x="16" width="8" height="16" fill="#FF883E"/>',
  BE: '<rect width="8" height="16" fill="#111"/><rect x="8" width="8" height="16" fill="#FDDA24"/><rect x="16" width="8" height="16" fill="#EF3340"/>',
  RO: '<rect width="8" height="16" fill="#002B7F"/><rect x="8" width="8" height="16" fill="#FCD116"/><rect x="16" width="8" height="16" fill="#CE1126"/>',
  AT: '<rect width="24" height="5.34" fill="#ED2939"/><rect y="5.33" width="24" height="5.34" fill="#FFF"/><rect y="10.66" width="24" height="5.34" fill="#ED2939"/>',
  PL: '<rect width="24" height="8" fill="#FFF"/><rect y="8" width="24" height="8" fill="#DC143C"/>',
  RU: '<rect width="24" height="5.34" fill="#FFF"/><rect y="5.33" width="24" height="5.34" fill="#0039A6"/><rect y="10.66" width="24" height="5.34" fill="#D52B1E"/>',
  UA: '<rect width="24" height="8" fill="#005BBB"/><rect y="8" width="24" height="8" fill="#FFD500"/>',
  LU: '<rect width="24" height="5.34" fill="#EA141D"/><rect y="5.33" width="24" height="5.34" fill="#FFF"/><rect y="10.66" width="24" height="5.34" fill="#51ADDA"/>',
  HU: '<rect width="24" height="5.34" fill="#CE2939"/><rect y="5.33" width="24" height="5.34" fill="#FFF"/><rect y="10.66" width="24" height="5.34" fill="#477050"/>',
  BG: '<rect width="24" height="5.34" fill="#FFF"/><rect y="5.33" width="24" height="5.34" fill="#00966E"/><rect y="10.66" width="24" height="5.34" fill="#D62612"/>',
  EE: '<rect width="24" height="5.34" fill="#0072CE"/><rect y="5.33" width="24" height="5.34" fill="#111"/><rect y="10.66" width="24" height="5.34" fill="#FFF"/>',
  LV: '<rect width="24" height="16" fill="#9E3039"/><rect y="6.4" width="24" height="3.2" fill="#FFF"/>',
  LT: '<rect width="24" height="5.34" fill="#FDB913"/><rect y="5.33" width="24" height="5.34" fill="#006A44"/><rect y="10.66" width="24" height="5.34" fill="#C1272D"/>',
  ES: '<rect width="24" height="16" fill="#AA151B"/><rect y="4" width="24" height="8" fill="#F1BF00"/>',
  IR: '<rect width="24" height="5.34" fill="#239F40"/><rect y="5.33" width="24" height="5.34" fill="#FFF"/><rect y="10.66" width="24" height="5.34" fill="#DA0000"/><circle cx="12" cy="8" r="1.5" fill="#DA0000"/>',
  FI: '<rect width="24" height="16" fill="#FFF"/><rect x="7" width="3.5" height="16" fill="#003580"/><rect y="6.25" width="24" height="3.5" fill="#003580"/>',
  SE: '<rect width="24" height="16" fill="#006AA7"/><rect x="7" width="3.2" height="16" fill="#FECC00"/><rect y="6.4" width="24" height="3.2" fill="#FECC00"/>',
  NO: '<rect width="24" height="16" fill="#BA0C2F"/><rect x="6.5" width="4" height="16" fill="#FFF"/><rect y="6" width="24" height="4" fill="#FFF"/><rect x="7.5" width="2" height="16" fill="#00205B"/><rect y="7" width="24" height="2" fill="#00205B"/>',
  DK: '<rect width="24" height="16" fill="#C8102E"/><rect x="7" width="3" height="16" fill="#FFF"/><rect y="6.5" width="24" height="3" fill="#FFF"/>',
  TR: '<rect width="24" height="16" fill="#E30A17"/><circle cx="9.8" cy="8" r="3.6" fill="#FFF"/><circle cx="10.9" cy="8" r="2.9" fill="#E30A17"/><circle cx="14.5" cy="8" r="1.15" fill="#FFF"/>',
  AE: '<rect width="24" height="5.34" fill="#00732F"/><rect y="5.33" width="24" height="5.34" fill="#FFF"/><rect y="10.66" width="24" height="5.34" fill="#111"/><rect width="6.2" height="16" fill="#FF0000"/>',
  GB: '<rect width="24" height="16" fill="#012169"/><path d="M0,0 L24,16 M24,0 L0,16" stroke="#FFF" stroke-width="3"/><path d="M0,0 L24,16 M24,0 L0,16" stroke="#C8102E" stroke-width="1.4"/><rect x="9.5" width="5" height="16" fill="#FFF"/><rect y="5.5" width="24" height="5" fill="#FFF"/><rect x="10.5" width="3" height="16" fill="#C8102E"/><rect y="6.5" width="24" height="3" fill="#C8102E"/>',
  US: '<rect width="24" height="16" fill="#FFF"/><rect width="24" height="2.3" fill="#B22234"/><rect y="4.6" width="24" height="2.3" fill="#B22234"/><rect y="9.2" width="24" height="2.3" fill="#B22234"/><rect y="13.7" width="24" height="2.3" fill="#B22234"/><rect width="10.5" height="9.2" fill="#3C3B6E"/>',
  CA: '<rect width="6" height="16" fill="#FF0000"/><rect x="6" width="12" height="16" fill="#FFF"/><rect x="18" width="6" height="16" fill="#FF0000"/><path d="M12,4 L13.4,7.5 L15.5,7 L14.2,9.5 L15.2,10.5 L12.6,10.5 L12.6,12.5 L11.4,12.5 L11.4,10.5 L8.8,10.5 L9.8,9.5 L8.5,7 L10.6,7.5 Z" fill="#FF0000"/>',
  JP: '<rect width="24" height="16" fill="#FFF"/><circle cx="12" cy="8" r="4.2" fill="#BC002D"/>',
  KR: '<rect width="24" height="16" fill="#FFF"/><circle cx="12" cy="8" r="3.8" fill="#CD2E3A"/><path d="M8.2,8 A3.8,3.8 0 0,0 15.8,8 A1.9,1.9 0 0,1 12,8 A1.9,1.9 0 0,0 8.2,8 Z" fill="#0047A0"/>',
  SG: '<rect width="24" height="8" fill="#ED2939"/><rect y="8" width="24" height="8" fill="#FFF"/><circle cx="6.2" cy="4" r="2.3" fill="#FFF"/><circle cx="7.1" cy="4" r="2" fill="#ED2939"/>',
  CZ: '<rect width="24" height="8" fill="#FFF"/><rect y="8" width="24" height="8" fill="#D7141A"/><polygon points="0,0 11,8 0,16" fill="#11457E"/>',
  GR: '<rect width="24" height="16" fill="#0D5EAF"/><rect y="2.6" width="24" height="2.2" fill="#FFF"/><rect y="7" width="24" height="2.2" fill="#FFF"/><rect y="11.4" width="24" height="2.2" fill="#FFF"/><rect width="9" height="9" fill="#0D5EAF"/><rect x="3.5" width="2" height="9" fill="#FFF"/><rect y="3.5" width="9" height="2" fill="#FFF"/>',
  PT: '<rect width="9.5" height="16" fill="#006600"/><rect x="9.5" width="14.5" height="16" fill="#FF0000"/><circle cx="9.5" cy="8" r="2.6" fill="#FFCC00"/>',
  IN: '<rect width="24" height="5.34" fill="#FF9933"/><rect y="5.33" width="24" height="5.34" fill="#FFF"/><rect y="10.66" width="24" height="5.34" fill="#138808"/><circle cx="12" cy="8" r="1.8" fill="none" stroke="#000080" stroke-width="0.7"/>',
  BR: '<rect width="24" height="16" fill="#009B3A"/><polygon points="12,2 21,8 12,14 3,8" fill="#FFDF00"/><circle cx="12" cy="8" r="3" fill="#002776"/>',
  AU: '<rect width="24" height="16" fill="#00008B"/><rect width="10" height="7" fill="#012169"/><rect x="4" width="2" height="7" fill="#FFF"/><rect y="2.5" width="10" height="2" fill="#FFF"/><rect x="4.5" width="1" height="7" fill="#C8102E"/><rect y="3" width="10" height="1" fill="#C8102E"/><circle cx="17.5" cy="11" r="1.2" fill="#FFF"/><circle cx="19" cy="5.5" r="0.9" fill="#FFF"/>',
  HK: '<rect width="24" height="16" fill="#DE2910"/><circle cx="12" cy="8" r="3" fill="#FFF"/>',
  KZ: '<rect width="24" height="16" fill="#00AFCA"/><circle cx="12" cy="8" r="3" fill="#FEC50C"/>'
};

function createFlagBadgeNode(countryCode, isBox = false) {
  const code = String(countryCode || '').trim().toUpperCase();
  const body = FLAG_SVG_BODY[code];
  if (body) {
    const span = document.createElement('span');
    span.className = isBox ? 'flag-box-svg' : 'inline-flag';
    span.title = code;
    span.innerHTML = `<svg viewBox="0 0 24 16" aria-hidden="true">${body}</svg>`;
    return span;
  }
  if (isBox && (!code || code === 'UN')) {
    const span = document.createElement('span');
    span.className = 'flag-box-svg';
    span.innerHTML =
      '<svg viewBox="0 0 24 24" fill="none" stroke="#22d3ee" stroke-width="1.9" aria-hidden="true"><circle cx="12" cy="12" r="9"/><line x1="3" y1="12" x2="21" y2="12"/><path d="M12 3a13 13 0 0 1 3.6 9 13 13 0 0 1-3.6 9 13 13 0 0 1-3.6-9A13 13 0 0 1 12 3z"/></svg>';
    return span;
  }
  const pill = document.createElement('span');
  pill.className = 'inline-flag-code';
  pill.textContent = code && code !== 'UN' ? code : 'GL';
  return pill;
}

/**
 * Safely renders text containing Unicode emojis AND replaces country flag emojis (🇩🇪 🇨🇭 🇳🇱 ...)
 * with full-color inline SVG flags (since Windows Segoe UI Emoji lacks country flag glyphs).
 */
function setRichEmojiText(el, rawText) {
  if (!el) return;
  el.textContent = '';
  const text = String(rawText ?? '');
  const flagRe = /([\uD83C][\uDDE6-\uDDFF])([\uD83C][\uDDE6-\uDDFF])\uFE0F?/g;
  let lastIdx = 0;
  let match;
  while ((match = flagRe.exec(text)) !== null) {
    if (match.index > lastIdx) {
      el.appendChild(document.createTextNode(text.slice(lastIdx, match.index)));
    }
    const c1 = match[1].codePointAt(0) - 0x1f1e6 + 65;
    const c2 = match[2].codePointAt(0) - 0x1f1e6 + 65;
    const iso = String.fromCharCode(c1, c2);
    el.appendChild(createFlagBadgeNode(iso, false));
    lastIdx = flagRe.lastIndex;
  }
  if (lastIdx < text.length) {
    el.appendChild(document.createTextNode(text.slice(lastIdx)));
  }
}

// --- App State ---
let appState = { subscriptions: [], servers: [], selectedServerId: null, settings: {} };
let vpnStatus = { state: 'DISCONNECTED', statusDetailFa: 'اتصال برقرار نیست' };
let lanShareStats = {
  isRelayRunning: false,
  activeClientCount: 0,
  totalDownloadBytes: 0,
  totalUploadBytes: 0,
  totalDownloadSpeedBps: 0,
  totalUploadSpeedBps: 0,
  clients: []
};
let directPresets = [];
let logs = [];
let isAdmin = false;
let sortByPing = false;
let onlyFavorites = false;
let searchQuery = '';
let presetQuery = '';
let refreshingSubIds = new Set();
let collapsedSubIds = new Set();
let testingBatchState = { active: false, subId: null, done: 0, total: 0 };
let renameTargetSubId = null;
let editingServer = null;
let sessionDismissedQuotaSubIds = new Set();
let activeQuotaAlert = null;
let pendingUpdateInfo = null;
let toastTimer = null;

function showToast(msg) {
  if (!msg) return;
  const el = document.getElementById('toast');
  setRichEmojiText(el, msg);
  el.classList.remove('hidden');
  clearTimeout(toastTimer);
  toastTimer = setTimeout(() => el.classList.add('hidden'), 3400);
}

function getSelectedServer() {
  return appState.servers.find((s) => s.id === appState.selectedServerId) || appState.servers[0] || null;
}

function getSelectedSubscription() {
  const srv = getSelectedServer();
  if (!srv) return null;
  return appState.subscriptions.find((s) => s.id === srv.subscriptionId) || null;
}

function switchTab(tabId) {
  document.querySelectorAll('.nav-item').forEach((btn) => {
    btn.classList.toggle('active', btn.dataset.tab === tabId);
  });
  document.querySelectorAll('.tab-panel').forEach((panel) => {
    panel.classList.toggle('active', panel.id === `tab-${tabId}`);
  });
}

function applyTheme() {
  const mode = appState.settings?.themeMode === 'light' ? 'light' : 'dark';
  document.documentElement.dataset.theme = mode;
  document.querySelectorAll('[data-theme-choice]').forEach((btn) => {
    btn.classList.toggle('active', btn.dataset.themeChoice === mode);
  });
  const moon = document.getElementById('themeIconMoon');
  const sun = document.getElementById('themeIconSun');
  if (moon && sun) {
    moon.classList.toggle('hidden', mode === 'light');
    sun.classList.toggle('hidden', mode !== 'light');
  }
}

function applyPingBadge(el, pingMs) {
  el.classList.remove('good', 'mid', 'bad');
  if (pingMs === null || pingMs === undefined) {
    el.textContent = '—';
  } else if (pingMs < 0) {
    el.textContent = t('pingOffline');
    el.classList.add('bad');
  } else {
    el.textContent = `${toFa(pingMs)} ms`;
    if (pingMs <= 250) el.classList.add('good');
    else if (pingMs <= 600) el.classList.add('mid');
    else el.classList.add('bad');
  }
}

function renderHome() {
  const mode = appState.settings?.connectionMode || 'system_proxy';
  document.getElementById('modeSystemProxyBtn').classList.toggle('active', mode === 'system_proxy');
  document.getElementById('modeTunBtn').classList.toggle('active', mode === 'tun');
  document.getElementById('adminTunBanner').classList.toggle('hidden', !(mode === 'tun' && !isAdmin));

  const sub = getSelectedSubscription();
  const srv = getSelectedServer();
  document.getElementById('homeStaticBadge').classList.toggle('hidden', !(sub?.isStaticIp || vpnStatus.isStaticIpLocked));

  const wrap = document.getElementById('connectBtnWrap');
  const pill = document.getElementById('statusPill');
  const tbDot = document.getElementById('titlebarStatusDot');
  const label = document.getElementById('heroBtnLabel');
  const st = vpnStatus.state;

  wrap.className = 'connect-hero-wrap';
  pill.className = 'status-pill';
  if (tbDot) tbDot.className = 'titlebar-dot';
  if (st === 'CONNECTED_VERIFIED') {
    wrap.classList.add('state-connected');
    pill.classList.add('state-connected');
    if (tbDot) tbDot.classList.add('state-connected');
    label.textContent = t('connected');
  } else if (st === 'CONNECTED_NO_TRAFFIC') {
    wrap.classList.add('state-warn');
    pill.classList.add('state-warn');
    if (tbDot) tbDot.classList.add('state-warn');
    label.textContent = t('noTraffic');
  } else if (st === 'CONNECTING' || st === 'VERIFYING_TRAFFIC') {
    wrap.classList.add('state-busy');
    pill.classList.add('state-busy');
    if (tbDot) tbDot.classList.add('state-busy');
    label.textContent = st === 'VERIFYING_TRAFFIC' ? t('verifying') : t('connecting');
  } else if (st === 'ERROR') {
    wrap.classList.add('state-error');
    pill.classList.add('state-error');
    if (tbDot) tbDot.classList.add('state-error');
    label.textContent = t('connect');
  } else {
    wrap.classList.add('state-disconnected');
    pill.classList.add('state-disconnected');
    if (tbDot) tbDot.classList.add('state-disconnected');
    label.textContent = t('connect');
  }

  let statusTxt = vpnStatus.statusDetailFa || t('disconnected');
  if (getLang() !== 'fa') {
    if (st === 'DISCONNECTED') statusTxt = t('disconnected');
    else if (st === 'CONNECTING') statusTxt = t('connecting');
    else if (st === 'VERIFYING_TRAFFIC') statusTxt = t('verifying');
    else if (st === 'CONNECTED_VERIFIED') {
      statusTxt = vpnStatus.verifiedLatencyMs > 0 ? `${t('connected')} (${vpnStatus.verifiedLatencyMs} ms)` : t('connected');
    } else if (st === 'CONNECTED_NO_TRAFFIC') statusTxt = t('noTraffic');
  }
  document.getElementById('statusDetailText').textContent = statusTxt;

  const isConn = st === 'CONNECTED_VERIFIED' || st === 'CONNECTED_NO_TRAFFIC';
  const timerEl = document.getElementById('sessionTimer');
  timerEl.classList.toggle('hidden', !(isConn && vpnStatus.connectedSinceMillis > 0));
  if (isConn && vpnStatus.connectedSinceMillis > 0) {
    timerEl.textContent = `${t('sessionDuration')}: ${formatDuration(Date.now() - vpnStatus.connectedSinceMillis)}`;
  }

  const telCard = document.getElementById('telemetryCard');
  telCard.classList.toggle('hidden', !isConn);
  if (isConn) {
    document.getElementById('downSpeedVal').textContent = formatSpeed(vpnStatus.downloadSpeedBps);
    document.getElementById('upSpeedVal').textContent = formatSpeed(vpnStatus.uploadSpeedBps);
    document.getElementById('downTotalVal').textContent = formatBytesShort(vpnStatus.sessionDownloadBytes);
    document.getElementById('upTotalVal').textContent = formatBytesShort(vpnStatus.sessionUploadBytes);

    const locRow = document.getElementById('exitLocRow');
    const exitLocText = localizedExitLocation(
      vpnStatus.exitCountryCode,
      vpnStatus.exitCityRaw,
      vpnStatus.exitLocationDisplayFa
    );
    if (exitLocText) {
      locRow.classList.remove('hidden');
      const locValEl = document.getElementById('exitLocVal');
      locValEl.textContent = '';
      if (vpnStatus.exitCountryCode && vpnStatus.exitCountryCode !== 'UN') {
        locValEl.appendChild(createFlagBadgeNode(vpnStatus.exitCountryCode, false));
        locValEl.appendChild(document.createTextNode(' '));
      }
      locValEl.appendChild(document.createTextNode(exitLocText));
    } else {
      locRow.classList.add('hidden');
    }

    const driftBox = document.getElementById('staticDriftBox');
    if (vpnStatus.isStaticIpLocked && vpnStatus.staticLocationChanged) {
      driftBox.classList.remove('hidden');
      const lang = getLang();
      const prevLoc = vpnStatus.expectedPinnedLocationFa || (lang === 'fa' ? 'نامشخص' : 'Unknown');
      document.getElementById('staticDriftText').textContent =
        lang === 'en'
          ? `Location change alert: previous pinned location was (${prevLoc}).`
          : lang === 'ru'
            ? `Изменение локации: ранее закреплена (${prevLoc}).`
            : `هشدار تغییر کشور/شهر: موقعیت ثابت قبلی (${prevLoc}) بوده است.`;
    } else {
      driftBox.classList.add('hidden');
    }
  }

  // Selected Server / Empty Card
  const srvCard = document.getElementById('selectedServerCard');
  const emptyCard = document.getElementById('emptyOnboardingCard');
  if (srv) {
    srvCard.classList.remove('hidden');
    emptyCard.classList.add('hidden');
    const flagBox = document.getElementById('selectedServerFlag');
    flagBox.textContent = '';
    flagBox.appendChild(createFlagBadgeNode(srv.countryCode, true));
    setRichEmojiText(document.getElementById('selectedServerName'), srv.name);
    document.getElementById('selectedServerCountry').textContent = localizedCountryName(srv.countryCode, srv.countryNameFa);
    document.getElementById('selectedServerProto').textContent = `${srv.protocol} · ${srv.securitySummary}`;
    document.getElementById('selectedServerStaticChip').classList.toggle('hidden', !sub?.isStaticIp);
    const effPing =
      vpnStatus.activeServerId === srv.id && vpnStatus.verifiedLatencyMs > 0
        ? vpnStatus.verifiedLatencyMs
        : srv.lastPingMs;
    applyPingBadge(document.getElementById('selectedServerPing'), effPing);
  } else {
    srvCard.classList.add('hidden');
    emptyCard.classList.remove('hidden');
  }

  // Active Subscription Quota Card
  const subCard = document.getElementById('activeSubCard');
  if (sub && !sub.isStandalone) {
    subCard.classList.remove('hidden');
    setRichEmojiText(document.getElementById('activeSubName'), localizeSubName(sub));
    document.getElementById('activeSubUpdated').textContent = `${t('lastUpdated')} ${formatRelative(sub.lastUpdatedMillis)}`;
    const refreshBtn = document.getElementById('activeSubRefreshBtn');
    const isRef = refreshingSubIds.has(sub.id);
    refreshBtn.disabled = isRef;
    refreshBtn.textContent = isRef ? t('updatingSub') : t('updateSub');

    document.getElementById('activeSubVolumeText').textContent = formatRemainingVolume(
      sub.uploadBytes,
      sub.downloadBytes,
      sub.totalBytes
    );
    const progWrap = document.getElementById('activeSubProgressWrap');
    const progBar = document.getElementById('activeSubProgressBar');
    const daysInfo = formatRemainingDays(sub.expireTimestampSeconds);
    if (sub.totalBytes > 0) {
      progWrap.classList.remove('hidden');
      const used = Math.max(0, (sub.uploadBytes || 0) + (sub.downloadBytes || 0));
      const remRatio = Math.max(0, Math.min(1, (sub.totalBytes - used) / sub.totalBytes));
      progBar.style.width = `${Math.round(remRatio * 100)}%`;
      progBar.className = 'progress-fill';
      if (daysInfo.expired || remRatio < 0.15) progBar.classList.add('danger');
      else if (remRatio < 0.35) progBar.classList.add('warn');
    } else {
      progWrap.classList.add('hidden');
    }

    const daysEl = document.getElementById('activeSubDaysText');
    daysEl.textContent = daysInfo.text;
    daysEl.classList.toggle('expired', daysInfo.expired);
    document.getElementById('activeSubExpiryText').textContent =
      sub.expireTimestampSeconds > 0 ? `${t('expiry')} ${formatShamsiDate(sub.expireTimestampSeconds * 1000)}` : '';
  } else {
    subCard.classList.add('hidden');
  }
}

function buildServerRowElement(srv, selectedId, allowDelete) {
  const row = document.createElement('div');
  row.className = `server-row${srv.id === selectedId ? ' selected' : ''}`;
  row.onclick = async () => {
    const res = await window.sourcApi.selectServer(srv.id);
    if (res.messageFa) showToast(res.messageFa);
  };

  const flag = document.createElement('div');
  flag.className = 'srv-flag';
  flag.appendChild(createFlagBadgeNode(srv.countryCode, true));

  const main = document.createElement('div');
  main.className = 'srv-main';
  const nm = document.createElement('div');
  nm.className = 'srv-name ellipsis';
  setRichEmojiText(nm, (srv.id === selectedId ? '✓ ' : '') + srv.name);
  const subRow = document.createElement('div');
  subRow.className = 'srv-sub';
  const pr = document.createElement('span');
  pr.className = 'chip chip-cyan srv-proto-pill';
  pr.textContent = `${srv.protocol} · ${srv.securitySummary}`;
  subRow.appendChild(pr);
  const cLabel = localizedCountryName(srv.countryCode, srv.countryNameFa).trim();
  if (cLabel && cLabel !== 'نامشخص' && cLabel !== 'سرور بین‌المللی') {
    const cn = document.createElement('span');
    cn.className = 'ellipsis';
    cn.textContent = cLabel;
    subRow.appendChild(cn);
  }
  main.append(nm, subRow);

  const pingBtn = document.createElement('span');
  pingBtn.className = 'ping-badge';
  pingBtn.title = getLang() === 'en' ? 'Click to test real ping' : getLang() === 'ru' ? 'Нажмите для теста пинга' : 'کلیک برای تست پینگ واقعی';
  applyPingBadge(pingBtn, srv.lastPingMs);
  pingBtn.onclick = async (e) => {
    e.stopPropagation();
    pingBtn.textContent = '...';
    await window.sourcApi.testSingleServer(srv.id);
  };

  const qrBtn = document.createElement('button');
  qrBtn.className = 'icon-btn icon-btn-edit';
  qrBtn.title = t('shareCfgTitle');
  qrBtn.style.color = 'var(--cyan)';
  qrBtn.innerHTML =
    '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><rect x="3" y="3" width="7" height="7"/><rect x="14" y="3" width="7" height="7"/><rect x="3" y="14" width="7" height="7"/><path d="M14 14h3v3h-3z"/><path d="M17 17h4v4h-4z"/><path d="M14 21h3"/></svg>';
  qrBtn.onclick = (e) => {
    e.stopPropagation();
    openShareConfigDialog(srv);
  };

  const editBtn = document.createElement('button');
  editBtn.className = 'icon-btn icon-btn-edit';
  editBtn.title = getLang() === 'en' ? 'Edit config' : getLang() === 'ru' ? 'Редактировать' : 'ویرایش کانفیگ';
  editBtn.innerHTML =
    '<svg viewBox="0 0 24 24" fill="none" stroke="currentColor" stroke-width="2" stroke-linecap="round" stroke-linejoin="round"><path d="M12 20h9"/><path d="M16.5 3.5a2.121 2.121 0 0 1 3 3L7 19l-4 1 1-4L16.5 3.5z"/></svg>';
  editBtn.onclick = (e) => {
    e.stopPropagation();
    openConfigEditorDialog(srv);
  };

  const favBtn = document.createElement('button');
  favBtn.className = `icon-btn${srv.isFavorite ? ' fav-on' : ''}`;
  favBtn.textContent = srv.isFavorite ? '★' : '☆';
  favBtn.title = t('onlyFav');
  favBtn.onclick = async (e) => {
    e.stopPropagation();
    await window.sourcApi.toggleFavorite(srv.id);
  };

  const actGroup = document.createElement('div');
  actGroup.className = 'srv-actions';
  actGroup.append(pingBtn, qrBtn, editBtn, favBtn);

  if (allowDelete) {
    const dBtn = document.createElement('button');
    dBtn.className = 'icon-btn icon-btn-danger';
    dBtn.textContent = '✕';
    dBtn.title = t('subDelete');
    dBtn.onclick = async (e) => {
      e.stopPropagation();
      await window.sourcApi.deleteServer(srv.id);
    };
    actGroup.appendChild(dBtn);
  }

  row.append(flag, main, actGroup);
  return row;
}

function renderSubscriptions() {
  const lang = getLang();
  const subCount = appState.subscriptions.length;
  const srvCount = appState.servers.length;
  document.getElementById('subsSummarySubtitle').textContent =
    lang === 'en'
      ? `${subCount} subscriptions · ${srvCount} servers`
      : lang === 'ru'
        ? `${subCount} подписок · ${srvCount} серверов`
        : `${toFa(subCount)} اشتراک · ${toFa(srvCount)} سرور`;
  document.getElementById('sortPingChip').classList.toggle('active', sortByPing);
  document.getElementById('onlyFavChip').classList.toggle('active', onlyFavorites);

  const container = document.getElementById('subsContainer');
  container.textContent = '';

  if (appState.subscriptions.length === 0) {
    const empty = document.createElement('div');
    empty.className = 'card onboarding-card';
    const h3 = document.createElement('h3');
    h3.textContent = t('subsEmptyTitle');
    const p = document.createElement('p');
    p.className = 'muted';
    p.textContent = t('subsEmptyBody');
    empty.append(h3, p);
    container.appendChild(empty);
    return;
  }

  const selectedId = getSelectedServer()?.id;
  const q = searchQuery.trim().toLowerCase();
  const standaloneSubIds = new Set(appState.subscriptions.filter((s) => s.isStandalone).map((s) => s.id));

  // Favorites Filter Mode: hide ALL subscription cards and show ONLY favorited configs directly!
  if (onlyFavorites) {
    let favServers = appState.servers.filter((s) => s.isFavorite);
    if (q) {
      favServers = favServers.filter(
        (s) =>
          (s.name || '').toLowerCase().includes(q) ||
          (s.countryNameFa || '').toLowerCase().includes(q) ||
          localizedCountryName(s.countryCode, s.countryNameFa).toLowerCase().includes(q) ||
          (s.protocol || '').toLowerCase().includes(q)
      );
    }
    if (sortByPing) {
      favServers = [...favServers].sort((a, b) => {
        const av = a.lastPingMs > 0 ? a.lastPingMs : 999999;
        const bv = b.lastPingMs > 0 ? b.lastPingMs : 999999;
        return av - bv;
      });
    }

    if (favServers.length === 0) {
      const empty = document.createElement('div');
      empty.className = 'card onboarding-card';
      const h3 = document.createElement('h3');
      h3.textContent = t('emptyFavTitle');
      const p = document.createElement('p');
      p.className = 'muted';
      p.textContent = t('emptyFavBody');
      empty.append(h3, p);
      container.appendChild(empty);
      return;
    }

    const flatWrap = document.createElement('div');
    flatWrap.className = 'flat-favorites-list';
    for (const srv of favServers) {
      flatWrap.appendChild(buildServerRowElement(srv, selectedId, standaloneSubIds.has(srv.subscriptionId)));
    }
    container.appendChild(flatWrap);
    return;
  }

  for (const sub of appState.subscriptions) {
    const rawServers = appState.servers.filter((s) => s.subscriptionId === sub.id);
    let list = rawServers;
    if (q) {
      list = list.filter(
        (s) =>
          (s.name || '').toLowerCase().includes(q) ||
          (s.countryNameFa || '').toLowerCase().includes(q) ||
          localizedCountryName(s.countryCode, s.countryNameFa).toLowerCase().includes(q) ||
          (s.protocol || '').toLowerCase().includes(q)
      );
    }
    if (sortByPing) {
      list = [...list].sort((a, b) => {
        const av = a.lastPingMs > 0 ? a.lastPingMs : 999999;
        const bv = b.lastPingMs > 0 ? b.lastPingMs : 999999;
        return av - bv;
      });
    }

    const hasSelectedServer = selectedId != null && rawServers.some((s) => s.id === selectedId);
    const isCollapsed = collapsedSubIds.has(sub.id) && !q;
    const isTestingThisSub = testingBatchState.active && testingBatchState.subId === sub.id;

    const card = document.createElement('div');
    card.className = `card sub-card${hasSelectedServer ? ' sub-card-active' : ''}${sub.isStaticIp ? ' sub-card-static' : ''}`;

    // Header
    const head = document.createElement('div');
    head.className = 'sub-card-head';

    const headRight = document.createElement('div');
    headRight.className = 'sub-head-right clickable-head';
    headRight.onclick = () => {
      if (collapsedSubIds.has(sub.id)) collapsedSubIds.delete(sub.id);
      else collapsedSubIds.add(sub.id);
      renderSubscriptions();
    };

    const chev = document.createElement('span');
    chev.className = `sub-chevron-btn${isCollapsed ? ' collapsed' : ''}`;
    chev.innerHTML = '<svg viewBox="0 0 24 24" width="15" height="15" fill="none" stroke="currentColor" stroke-width="2.2" stroke-linecap="round" stroke-linejoin="round"><polyline points="6 9 12 15 18 9"></polyline></svg>';
    headRight.appendChild(chev);

    const titleBox = document.createElement('div');
    titleBox.className = 'sub-title-box';
    const titleRow = document.createElement('div');
    titleRow.className = 'sub-title-row';
    if (hasSelectedServer) {
      const dot = document.createElement('span');
      dot.className = 'sub-active-dot';
      titleRow.appendChild(dot);
    }
    const titleStrong = document.createElement('strong');
    titleStrong.className = 'sub-title-text';
    const displaySubName = localizeSubName(sub);
    setRichEmojiText(titleStrong, displaySubName);
    titleRow.appendChild(titleStrong);
    if (sub.isStaticIp) {
      const chip = document.createElement('span');
      chip.className = 'chip chip-cyan sub-static-chip';
      chip.textContent = `🔒 ${t('staticIp')}`;
      titleRow.appendChild(chip);
    }
    titleBox.appendChild(titleRow);

    const subMeta = document.createElement('div');
    subMeta.className = 'muted small-label';
    subMeta.textContent = sub.isStandalone
      ? lang === 'en'
        ? `${rawServers.length} single configs`
        : lang === 'ru'
          ? `${rawServers.length} одиночных конфигов`
          : `${toFa(rawServers.length)} کانفیگ تکی`
      : lang === 'en'
        ? `${rawServers.length} servers · ${t('lastUpdated')} ${formatRelative(sub.lastUpdatedMillis)}`
        : lang === 'ru'
          ? `${rawServers.length} серверов · ${t('lastUpdated')} ${formatRelative(sub.lastUpdatedMillis)}`
          : `${toFa(rawServers.length)} سرور · آخرین آپدیت: ${formatRelative(sub.lastUpdatedMillis)}`;
    titleBox.appendChild(subMeta);
    headRight.appendChild(titleBox);

    const actions = document.createElement('div');
    actions.className = 'sub-head-actions';

    // Per-Subscription / Standalone Group Ping Button
    const pingSubBtn = document.createElement('button');
    pingSubBtn.className = `btn btn-ping-sub${isTestingThisSub ? ' testing' : ''}`;
    pingSubBtn.type = 'button';
    pingSubBtn.dataset.subId = sub.id;
    const pingSvg = '<svg viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2.1" stroke-linecap="round" stroke-linejoin="round"><path d="M5 12.55a11 11 0 0 1 14.08 0"></path><path d="M8.53 16.11a6 6 0 0 1 6.95 0"></path><circle cx="12" cy="19.5" r="1"></circle></svg>';
    if (isTestingThisSub) {
      pingSubBtn.innerHTML = `<span class="mini-spin"></span><span>${toFa(testingBatchState.done)}/${toFa(testingBatchState.total)}</span>`;
    } else {
      pingSubBtn.innerHTML = `${pingSvg}<span>${t('pingSub')}</span>`;
    }
    pingSubBtn.onclick = async (ev) => {
      ev.stopPropagation();
      collapsedSubIds.delete(sub.id);
      const res = await window.sourcApi.testSubscriptionServers(sub.id);
      if (res && res.messageFa) showToast(res.messageFa);
    };
    actions.appendChild(pingSubBtn);

    if (!sub.isStandalone) {
      const refBtn = document.createElement('button');
      refBtn.className = 'btn btn-tonal btn-sub-update';
      refBtn.type = 'button';
      const isRef = refreshingSubIds.has(sub.id);
      refBtn.disabled = isRef;
      refBtn.textContent = isRef ? t('updatingSub') : t('updateSub');
      refBtn.onclick = (ev) => {
        ev.stopPropagation();
        refreshSubscription(sub.id);
      };
      actions.appendChild(refBtn);
    }

    const renBtn = document.createElement('button');
    renBtn.className = 'btn btn-outline btn-xs';
    renBtn.type = 'button';
    renBtn.textContent = t('subRename');
    renBtn.onclick = (ev) => {
      ev.stopPropagation();
      openRenameDialog(sub);
    };
    actions.appendChild(renBtn);

    const staticBtn = document.createElement('button');
    staticBtn.className = 'btn btn-outline btn-xs';
    staticBtn.type = 'button';
    staticBtn.textContent = sub.isStaticIp ? t('subStaticOn') : t('subStaticOff');
    staticBtn.onclick = async (ev) => {
      ev.stopPropagation();
      const res = await window.sourcApi.setSubscriptionStaticIp(sub.id, !sub.isStaticIp);
      showToast(res.messageFa);
    };
    actions.appendChild(staticBtn);

    if (!sub.isStandalone) {
      const subQrBtn = document.createElement('button');
      subQrBtn.className = 'btn btn-outline btn-xs';
      subQrBtn.type = 'button';
      subQrBtn.textContent = t('subQrCode');
      subQrBtn.onclick = (ev) => {
        ev.stopPropagation();
        openShareSubDialog(sub);
      };
      actions.appendChild(subQrBtn);

      const copyBtn = document.createElement('button');
      copyBtn.className = 'btn btn-outline btn-xs';
      copyBtn.type = 'button';
      copyBtn.textContent = t('subCopyLink');
      copyBtn.onclick = async (ev) => {
        ev.stopPropagation();
        await window.sourcApi.copyText(sub.url);
        showToast(t('subLinkCopied'));
      };
      actions.appendChild(copyBtn);
    }

    const delBtn = document.createElement('button');
    delBtn.className = 'btn btn-danger btn-xs';
    delBtn.type = 'button';
    delBtn.textContent = t('subDelete');
    delBtn.onclick = async (ev) => {
      ev.stopPropagation();
      const confirmTxt =
        lang === 'en'
          ? `Delete subscription "${displaySubName}" and all its servers?`
          : lang === 'ru'
            ? `Удалить подписку «${displaySubName}» и все её серверы?`
            : `آیا اشتراک «${displaySubName}» و سرورهای آن حذف شود؟`;
      if (confirm(confirmTxt)) {
        const res = await window.sourcApi.deleteSubscription(sub.id);
        showToast(res.messageFa);
      }
    };
    actions.appendChild(delBtn);

    head.appendChild(headRight);
    head.appendChild(actions);
    card.appendChild(head);

    if (!sub.isStandalone) {
      const qBox = document.createElement('div');
      qBox.className = 'sub-quota-box';
      const usedBytes = Math.max(0, (sub.uploadBytes || 0) + (sub.downloadBytes || 0));
      const totalBytes = Number(sub.totalBytes || 0);
      const remRatio = totalBytes > 0 ? Math.max(0, Math.min(1, (totalBytes - usedBytes) / totalBytes)) : 1;
      const dInfo = formatRemainingDays(sub.expireTimestampSeconds);
      const barTone =
        dInfo.expired || (totalBytes > 0 && remRatio < 0.15)
          ? 'danger'
          : totalBytes > 0 && remRatio < 0.35
            ? 'warn'
            : 'ok';

      const qTop = document.createElement('div');
      qTop.className = 'sub-quota-top';
      const vol = document.createElement('div');
      vol.className = 'sub-quota-vol';
      vol.textContent = formatRemainingVolume(sub.uploadBytes, sub.downloadBytes, sub.totalBytes);
      qTop.appendChild(vol);

      if (totalBytes > 0) {
        const pctSpan = document.createElement('span');
        pctSpan.className = `sub-quota-pct ${barTone}`;
        const pctVal = Math.round(remRatio * 100);
        pctSpan.textContent = lang === 'fa' ? `${toFa(pctVal)}٪` : `${pctVal}%`;
        qTop.appendChild(pctSpan);
      }
      qBox.appendChild(qTop);

      const qMeta = document.createElement('div');
      qMeta.className = 'sub-quota-meta';
      const dLine = document.createElement('span');
      dLine.className = `days-text${dInfo.expired ? ' expired' : ''}`;
      dLine.textContent = dInfo.text;
      qMeta.appendChild(dLine);
      if (sub.expireTimestampSeconds > 0) {
        const expSpan = document.createElement('span');
        expSpan.className = 'muted small-label';
        expSpan.textContent = `${t('expiry')} ${formatShamsiDate(sub.expireTimestampSeconds * 1000)}`;
        qMeta.appendChild(expSpan);
      }
      qBox.appendChild(qMeta);

      if (totalBytes > 0) {
        const track = document.createElement('div');
        track.className = 'sub-quota-bar-track';
        const fill = document.createElement('div');
        fill.className = `sub-quota-bar-fill ${barTone}`;
        fill.style.width = `${Math.round(remRatio * 100)}%`;
        track.appendChild(fill);
        qBox.appendChild(track);
      }
      card.appendChild(qBox);
    }

    if (!isCollapsed) {
      const stack = document.createElement('div');
      stack.className = 'servers-stack';
      if (list.length === 0) {
        const noRes = document.createElement('div');
        noRes.className = 'muted small-label';
        noRes.textContent = t('noServersFilter');
        stack.appendChild(noRes);
      } else {
        for (const srv of list) {
          stack.appendChild(buildServerRowElement(srv, selectedId, sub.isStandalone));
        }
      }
      card.appendChild(stack);
    }
    container.appendChild(card);
  }
}

function renderDirectBypass() {
  const settings = appState.settings || {};
  document.getElementById('directBypassMasterToggle').checked = settings.bypassIranDomains !== false;

  const chipsWrap = document.getElementById('customDomainsChips');
  chipsWrap.textContent = '';
  for (const dom of settings.customDirectDomains || []) {
    const chip = document.createElement('span');
    chip.className = 'domain-chip';
    const txt = document.createElement('span');
    txt.textContent = dom;
    const xBtn = document.createElement('button');
    xBtn.textContent = '×';
    xBtn.title = 'حذف';
    xBtn.onclick = () => window.sourcApi.removeCustomDirectDomain(dom);
    chip.append(txt, xBtn);
    chipsWrap.appendChild(chip);
  }

  const disabled = new Set(settings.disabledDirectPresetIds || []);
  const q = presetQuery.trim().toLowerCase();
  const listEl = document.getElementById('directPresetsList');
  listEl.textContent = '';

  const grouped = new Map();
  for (const p of directPresets) {
    if (q && !p.titleFa.toLowerCase().includes(q) && !p.domains.some((d) => d.includes(q))) continue;
    if (!grouped.has(p.category)) grouped.set(p.category, []);
    grouped.get(p.category).push(p);
  }

  for (const [cat, items] of grouped.entries()) {
    const card = document.createElement('div');
    card.className = 'card';
    const h = document.createElement('h4');
    h.className = 'preset-cat-title';
    h.textContent = cat;
    const grid = document.createElement('div');
    grid.className = 'preset-grid';
    for (const item of items) {
      const lbl = document.createElement('label');
      lbl.className = 'preset-item';
      const cb = document.createElement('input');
      cb.type = 'checkbox';
      cb.className = 'toggle-check';
      cb.checked = !disabled.has(item.id);
      cb.onchange = () => window.sourcApi.toggleDirectPreset(item.id, cb.checked);
      const span = document.createElement('span');
      span.textContent = item.titleFa;
      lbl.append(cb, span);
      grid.appendChild(lbl);
    }
    card.append(h, grid);
    listEl.appendChild(card);
  }
}

function renderSettings() {
  const s = appState.settings || {};
  document.getElementById('settingConnMode').value = s.connectionMode || 'system_proxy';
  document.getElementById('settingBypassLan').checked = s.bypassLan !== false;
  document.getElementById('settingStaticIp').checked = Boolean(s.staticIpAutoReconnect);
  document.getElementById('settingDns1').value = s.primaryDns || '1.1.1.1';
  document.getElementById('settingDns2').value = s.secondaryDns || '8.8.8.8';
  document.getElementById('settingFragment').checked = Boolean(s.enableFragment);
  document.getElementById('settingMux').checked = Boolean(s.enableMux);
  document.getElementById('settingLaunchStartup').checked = Boolean(s.launchOnStartup);
  document.getElementById('settingMinTray').checked = s.minimizeToTray !== false;

  const lanCheck = document.getElementById('settingLanShare');
  if (lanCheck) lanCheck.checked = Boolean(s.lanProxyShareEnabled);
  const lanBadge = document.getElementById('lanShareStatusBadge');
  if (lanBadge) {
    lanBadge.classList.toggle('hidden', !s.lanProxyShareEnabled);
    lanBadge.textContent = t('onBadge');
  }
  renderLanGuide();
  renderLanClients();
}

function renderLanClients() {
  const section = document.getElementById('lanClientsSection');
  const badge = document.getElementById('lanClientsCountBadge');
  const totalStrip = document.getElementById('lanTotalStrip');
  const totalDownEl = document.getElementById('lanTotalDown');
  const totalUpEl = document.getElementById('lanTotalUp');
  const listEl = document.getElementById('lanClientsList');
  if (!section || !listEl) return;

  const enabled = Boolean(appState.settings?.lanProxyShareEnabled);
  const stats = lanShareStats || {};
  const clients = Array.isArray(stats.clients) ? stats.clients : [];
  const activeCount = Number(stats.activeClientCount || 0);
  const visible = enabled || clients.length > 0;

  section.classList.toggle('hidden', !visible);
  section.classList.toggle('has-active', activeCount > 0);
  if (!visible) return;

  const lang = getLang();
  if (badge) {
    badge.className = `chip ${activeCount > 0 ? 'chip-emerald' : 'chip-cyan'}`;
    badge.textContent =
      lang === 'en'
        ? `${activeCount} connected`
        : lang === 'ru'
          ? `Подключено: ${activeCount}`
          : `${toFa(activeCount)} دستگاه متصل`;
  }

  const hasTotals = clients.length > 0 || (stats.totalDownloadBytes || 0) > 0 || (stats.totalUploadBytes || 0) > 0;
  if (totalStrip) totalStrip.classList.toggle('hidden', !hasTotals);
  if (hasTotals) {
    if (totalDownEl) {
      const spd = stats.totalDownloadSpeedBps > 0 ? ` (${formatSpeed(stats.totalDownloadSpeedBps)})` : '';
      totalDownEl.textContent = `↓ ${formatBytesShort(stats.totalDownloadBytes || 0)}${spd}`;
    }
    if (totalUpEl) {
      const spd = stats.totalUploadSpeedBps > 0 ? ` (${formatSpeed(stats.totalUploadSpeedBps)})` : '';
      totalUpEl.textContent = `↑ ${formatBytesShort(stats.totalUploadBytes || 0)}${spd}`;
    }
  }

  listEl.textContent = '';
  if (clients.length === 0) {
    const p = document.createElement('p');
    p.className = 'muted small-label';
    p.style.margin = '0';
    p.textContent = t('lanNoClientsYet');
    listEl.appendChild(p);
    return;
  }

  for (const client of clients) {
    const row = document.createElement('div');
    row.className = `lan-client-row${client.isActiveNow ? ' active' : ''}`;

    const top = document.createElement('div');
    top.className = 'lan-client-top';
    const dot = document.createElement('span');
    dot.className = 'lan-client-dot';
    const ipEl = document.createElement('span');
    ipEl.className = 'lan-client-ip';
    ipEl.textContent = client.ip;
    const protoEl = document.createElement('span');
    protoEl.className = 'chip chip-cyan';
    protoEl.textContent = client.protocolLabel || 'HTTP';
    const stateEl = document.createElement('span');
    stateEl.className = `chip ${client.isActiveNow ? 'chip-emerald' : ''}`;
    stateEl.textContent = client.isActiveNow ? t('lanClientActive') : t('lanClientIdle');
    top.append(dot, ipEl, protoEl, stateEl);

    const usage = document.createElement('div');
    usage.className = 'lan-client-usage';
    const downSpan = document.createElement('span');
    downSpan.className = 'lan-stat-down';
    const dSpd = client.downloadSpeedBps > 0 ? ` · ${formatSpeed(client.downloadSpeedBps)}` : '';
    downSpan.textContent = `↓ ${formatBytesShort(client.downloadBytes || 0)}${dSpd}`;
    const upSpan = document.createElement('span');
    upSpan.className = 'lan-stat-up';
    const uSpd = client.uploadSpeedBps > 0 ? ` · ${formatSpeed(client.uploadSpeedBps)}` : '';
    upSpan.textContent = `↑ ${formatBytesShort(client.uploadBytes || 0)}${uSpd}`;
    usage.append(downSpan, upSpan);

    row.append(top, usage);
    listEl.appendChild(row);
  }
}

function renderLanGuide() {
  const listEl = document.getElementById('lanGuideList');
  if (!listEl) return;
  listEl.textContent = '';
  const items = t('lanGuideItems') || [];
  for (const item of items) {
    const card = document.createElement('div');
    card.className = 'lan-guide-card';
    const h4 = document.createElement('h4');
    h4.textContent = item.title;
    const ol = document.createElement('ol');
    for (const step of item.steps || []) {
      const li = document.createElement('li');
      li.textContent = step;
      ol.appendChild(li);
    }
    card.append(h4, ol);
    listEl.appendChild(card);
  }
}

async function refreshLanShareInfo() {
  const listEl = document.getElementById('lanIpList');
  if (!listEl) return;
  try {
    const info = await window.sourcApi.getLanShareInfo();
    if (info && info.stats) {
      lanShareStats = info.stats;
      renderLanClients();
    }
    listEl.textContent = '';
    const ips = info?.ips || [];
    if (ips.length === 0) {
      const p = document.createElement('p');
      p.className = 'muted small-label';
      p.textContent = t('lanNoIp');
      listEl.appendChild(p);
      return;
    }
    for (const item of ips) {
      const row = document.createElement('div');
      row.className = 'lan-ip-row';
      const meta = document.createElement('div');
      meta.className = 'lan-ip-meta';
      const lbl = document.createElement('span');
      lbl.className = 'muted small-label';
      lbl.textContent = `${item.kind} · ${item.interfaceName}`;
      const addr = document.createElement('span');
      addr.className = 'lan-ip-addr';
      addr.textContent = `${item.ip} : ${info.httpPort}`;
      meta.append(lbl, addr);

      const copyBtn = document.createElement('button');
      copyBtn.type = 'button';
      copyBtn.className = 'btn btn-tonal btn-sm';
      copyBtn.textContent = t('lanCopyBtn');
      copyBtn.onclick = async () => {
        await window.sourcApi.copyText(item.ip);
        showToast(`${item.ip} — ${t('lanCopied')}`);
      };
      row.append(meta, copyBtn);
      listEl.appendChild(row);
    }
  } catch {
    // ignore
  }
}

function renderLogs() {
  const pre = document.getElementById('logsPre');
  pre.textContent = logs.length > 0 ? logs.join('\n') : t('logsEmpty');
  pre.scrollTop = pre.scrollHeight;
}

function renderAll() {
  const lang = appState.settings?.language || 'fa';
  if (window.SourcI18n) window.SourcI18n.setLanguage(lang);
  applyTheme();
  renderHome();
  renderSubscriptions();
  renderDirectBypass();
  renderSettings();
}

async function refreshSubscription(subId) {
  if (refreshingSubIds.has(subId)) return;
  refreshingSubIds.add(subId);
  renderHome();
  renderSubscriptions();
  try {
    const res = await window.sourcApi.refreshSubscription(subId);
    showToast(res.messageFa);
  } finally {
    refreshingSubIds.delete(subId);
    renderHome();
    renderSubscriptions();
  }
}

function openManualDialog() {
  document.getElementById('manualLinkInput').value = '';
  document.getElementById('manualNameInput').value = '';
  document.getElementById('manualImportDialog').showModal();
}

function openRenameDialog(sub) {
  renameTargetSubId = sub.id;
  document.getElementById('renameSubInput').value = sub.name;
  document.getElementById('renameSubDialog').showModal();
}

function syncConfigEditorVisibility() {
  if (!editingServer) return;
  const proto = editingServer.protocol;
  const isJson = proto === 'Xray JSON';
  const supportsTransport = ['VLESS', 'VMess', 'Trojan', 'Shadowsocks'].includes(proto);
  const supportsSecurity = supportsTransport || proto === 'HTTP' || proto === 'Hysteria2';

  document.getElementById('cfgJsonSection').classList.toggle('hidden', !isJson);
  document.getElementById('cfgStandardSection').classList.toggle('hidden', isJson);
  document.getElementById('cfgTransportSection').classList.toggle('hidden', !supportsTransport);
  document.getElementById('cfgSecuritySection').classList.toggle('hidden', !supportsSecurity);

  document.getElementById('cfgUsernameWrap').classList.toggle('hidden', !['SOCKS5', 'HTTP'].includes(proto));
  document.getElementById('cfgVlessAuthWrap').classList.toggle('hidden', proto !== 'VLESS');
  document.getElementById('cfgVmessAuthWrap').classList.toggle('hidden', proto !== 'VMess');
  document.getElementById('cfgSsMethodWrap').classList.toggle('hidden', proto !== 'Shadowsocks');
  document.getElementById('cfgHy2Wrap').classList.toggle('hidden', proto !== 'Hysteria2');
  document.getElementById('cfgWgWrap').classList.toggle('hidden', proto !== 'WireGuard');

  const uuidLabelMap = {
    VLESS: 'شناسه (UUID)',
    VMess: 'شناسه (UUID)',
    Trojan: 'رمز عبور (Password)',
    Shadowsocks: 'رمز عبور (Password)',
    Hysteria2: 'رمز احراز هویت (Auth)',
    WireGuard: 'کلید خصوصی (Private Key)',
    SOCKS5: 'رمز عبور (Password)',
    HTTP: 'رمز عبور (Password)'
  };
  document.getElementById('cfgUuidLabel').textContent = uuidLabelMap[proto] || 'شناسه / رمز عبور';

  if (supportsTransport) {
    const net = document.getElementById('cfgNetwork').value;
    document.getElementById('cfgHeaderTypeWrap').classList.toggle('hidden', !(net === 'tcp' || net === 'kcp'));
    document.getElementById('cfgHostWrap').classList.toggle('hidden', net === 'kcp');
    document.getElementById('cfgPathWrap').classList.toggle('hidden', net === 'grpc');
    document.getElementById('cfgGrpcWrap').classList.toggle('hidden', net !== 'grpc');
    document.getElementById('cfgXhttpWrap').classList.toggle('hidden', net !== 'xhttp');

    const hostLbl = { ws: 'ws host', xhttp: 'xhttp host', httpupgrade: 'httpupgrade host', grpc: 'gRPC authority' };
    document.getElementById('cfgHostLabel').textContent = hostLbl[net] || 'Host';
    document.getElementById('cfgPathLabel').textContent = net === 'ws' ? 'ws path' : net === 'kcp' ? 'mKCP seed' : 'Path';
  }

  if (supportsSecurity) {
    const isHy2 = proto === 'Hysteria2';
    const sec = isHy2 ? 'tls' : document.getElementById('cfgSecurity').value;
    document.getElementById('cfgSecSelectWrap').classList.toggle('hidden', isHy2);
    document.getElementById('cfgFpWrap').classList.toggle('hidden', isHy2 || sec === 'none');
    document.getElementById('cfgTlsFieldsWrap').classList.toggle('hidden', sec === 'none');
    document.getElementById('cfgAlpnWrap').classList.toggle('hidden', sec !== 'tls');
    document.getElementById('cfgEchWrap').classList.toggle('hidden', sec !== 'tls');
    document.getElementById('cfgRealityWrap').classList.toggle('hidden', sec !== 'reality');
    document.getElementById('cfgFragmentRow').classList.toggle('hidden', !supportsTransport);
  }
}

function findPendingQuotaAlert() {
  const subs = appState.subscriptions || [];
  const dismissedKeys = new Set(appState.settings?.dismissedQuotaAlertKeys || []);
  const now = Date.now();
  const TWO_DAYS_MS = 2 * 24 * 3600 * 1000;

  for (const sub of subs) {
    if (sub.isStandalone) continue;
    if (sessionDismissedQuotaSubIds.has(sub.id)) continue;
    const cycleKey = `${sub.id}|${sub.expireTimestampSeconds || 0}|${sub.totalBytes || 0}`;
    if (dismissedKeys.has(cycleKey)) continue;

    const lang = getLang();
    const reasons = [];
    if (sub.expireTimestampSeconds > 0) {
      const diffMs = sub.expireTimestampSeconds * 1000 - now;
      if (diffMs <= 0) {
        reasons.push(
          lang === 'en'
            ? 'This subscription has expired.'
            : lang === 'ru'
              ? 'Срок действия подписки истёк.'
              : 'مهلت زمانی اشتراک به پایان رسیده است.'
        );
      } else if (diffMs <= TWO_DAYS_MS) {
        const hours = Math.floor(diffMs / 3600000);
        const days = Math.floor(hours / 24);
        if (lang === 'en') {
          if (days >= 1) reasons.push(`Only ${days} day(s) left before expiration.`);
          else if (hours >= 1) reasons.push(`Only ${hours} hour(s) left before expiration.`);
          else reasons.push('Less than 1 hour left before expiration.');
        } else if (lang === 'ru') {
          if (days >= 1) reasons.push(`До окончания подписки осталось ${days} дн.`);
          else if (hours >= 1) reasons.push(`До окончания подписки осталось ${hours} ч.`);
          else reasons.push('До окончания подписки осталось менее 1 часа.');
        } else {
          if (days >= 1) reasons.push(`فقط ${toFa(days)} روز تا پایان اشتراک باقی مانده است.`);
          else if (hours >= 1) reasons.push(`فقط ${toFa(hours)} ساعت تا پایان اشتراک باقی مانده است.`);
          else reasons.push('کمتر از ۱ ساعت تا پایان اشتراک باقی مانده است.');
        }
      }
    }

    if (sub.totalBytes > 0) {
      const used = Math.max(0, (sub.uploadBytes || 0) + (sub.downloadBytes || 0));
      const rem = Math.max(0, sub.totalBytes - used);
      const ratio = rem / sub.totalBytes;
      if (ratio <= 0.15) {
        if (rem <= 0) {
          reasons.push(
            lang === 'en'
              ? 'Traffic quota has been depleted.'
              : lang === 'ru'
                ? 'Трафик подписки полностью израсходован.'
                : 'حجم این اشتراک به پایان رسیده است.'
          );
        } else if (lang === 'en') {
          reasons.push(`Only ${formatBytesShort(rem)} of ${formatBytesShort(sub.totalBytes)} traffic remaining.`);
        } else if (lang === 'ru') {
          reasons.push(`Осталось всего ${formatBytesShort(rem)} из ${formatBytesShort(sub.totalBytes)} трафика.`);
        } else {
          reasons.push(`فقط ${formatBytesShort(rem)} از ${formatBytesShort(sub.totalBytes)} حجم اشتراک باقی مانده است.`);
        }
      }
    }

    if (reasons.length > 0) {
      return { subId: sub.id, subName: localizeSubName(sub), cycleKey, reasons };
    }
  }
  return null;
}

function checkAndShowQuotaAlert() {
  const dlg = document.getElementById('quotaAlertDialog');
  if (!dlg || dlg.open) return;
  if (document.querySelector('dialog[open]')) return;
  const alert = findPendingQuotaAlert();
  if (!alert) return;

  activeQuotaAlert = alert;
  const lang = getLang();
  const titleEl = document.getElementById('quotaAlertSubTitle');
  const subTitleTxt =
    lang === 'en'
      ? `Subscription "${alert.subName}" is running low`
      : lang === 'ru'
        ? `Подписка «${alert.subName}» заканчивается`
        : `اشتراک «${alert.subName}» رو به اتمام است`;
  setRichEmojiText(titleEl, subTitleTxt);
  const listEl = document.getElementById('quotaAlertReasons');
  listEl.textContent = '';
  for (const r of alert.reasons) {
    const line = document.createElement('div');
    line.textContent = `• ${r}`;
    listEl.appendChild(line);
  }
  dlg.showModal();
}

function showUpdateDialog(info) {
  if (!info || !info.hasUpdate) return;
  pendingUpdateInfo = info;
  const dlg = document.getElementById('updateAlertDialog');
  if (!dlg || dlg.open) return;
  const lang = getLang();
  document.getElementById('updateAlertTitle').textContent = t('updateTitle');
  document.getElementById('updateAlertVersionSub').textContent =
    lang === 'en'
      ? `Latest: v${info.latestVersion}  ·  Installed: v${info.currentVersion}`
      : lang === 'ru'
        ? `Новая: v${info.latestVersion}  ·  Установлена: v${info.currentVersion}`
        : `نسخه جدید: v${info.latestVersion}  ·  نسخه فعلی: v${info.currentVersion}`;
  document.getElementById('updateAlertBody').textContent =
    lang === 'en'
      ? `SourcVPN v${info.latestVersion} is now available on GitHub Releases with the latest improvements and fixes.`
      : lang === 'ru'
        ? `SourcVPN v${info.latestVersion} доступна в GitHub Releases с последними улучшениями и исправлениями.`
        : `نسخه v${info.latestVersion} هم‌اکنون در گیت‌هاب در دسترس است. برای دریافت آخرین بهبودها و رفع باگ‌ها، نسخه جدید را دانلود و نصب کنید.`;
  dlg.showModal();
}

async function openShareConfigDialog(srv) {
  const res = await window.sourcApi.getServerShareQr(srv.id);
  if (!res || !res.ok) {
    showToast(res?.messageFa || 'QR error');
    return;
  }
  const titleEl = document.getElementById('shareDialogTitle');
  const descEl = document.getElementById('shareDialogDesc');
  if (titleEl) titleEl.textContent = t('shareCfgTitle');
  if (descEl) descEl.textContent = t('shareCfgDesc');
  setRichEmojiText(document.getElementById('shareCfgSubName'), res.name || srv.name);
  document.getElementById('shareCfgProtoBadge').textContent = res.protocol || srv.protocol;
  document.getElementById('shareQrContainer').innerHTML = res.qrSvg || '<span class="muted small-label">QR unavailable</span>';
  document.getElementById('shareCfgUriBox').value = res.uri || '';
  document.getElementById('shareConfigDialog').showModal();
}

async function openShareSubDialog(sub) {
  const res = await window.sourcApi.getSubShareQr(sub.id);
  if (!res || !res.ok) {
    showToast(res?.messageFa || 'QR error');
    return;
  }
  const titleEl = document.getElementById('shareDialogTitle');
  const descEl = document.getElementById('shareDialogDesc');
  if (titleEl) titleEl.textContent = t('shareSubTitle');
  if (descEl) descEl.textContent = t('shareSubDesc');
  setRichEmojiText(document.getElementById('shareCfgSubName'), res.name || sub.name);
  document.getElementById('shareCfgProtoBadge').textContent = 'SUB';
  document.getElementById('shareQrContainer').innerHTML = res.qrSvg || '<span class="muted small-label">QR unavailable</span>';
  document.getElementById('shareCfgUriBox').value = res.uri || '';
  document.getElementById('shareConfigDialog').showModal();
}

function openConfigEditorDialog(srv) {
  editingServer = { ...srv };
  document.getElementById('cfgEditProtoBadge').textContent = srv.protocol || 'VLESS';
  document.getElementById('cfgName').value = srv.name || '';
  document.getElementById('cfgRawJson').value = srv.rawOutboundJson || '';
  document.getElementById('cfgAddress').value = srv.address || '';
  document.getElementById('cfgPort').value = srv.port || 443;
  document.getElementById('cfgUsername').value = srv.username || '';
  document.getElementById('cfgUuid').value = srv.uuid || '';
  document.getElementById('cfgFlow').value = srv.flow || '';
  document.getElementById('cfgEncryption').value = srv.encryption || 'none';
  document.getElementById('cfgAlterId').value = srv.alterId || 0;
  document.getElementById('cfgVmessSec').value = srv.encryption || 'auto';
  document.getElementById('cfgSsMethod').value = srv.shadowsocksMethod || 'chacha20-ietf-poly1305';
  document.getElementById('cfgHy2Obfs').value = srv.hysteriaObfsType || '';
  document.getElementById('cfgHy2ObfsPass').value = srv.hysteriaObfsPassword || '';
  document.getElementById('cfgHy2Pin').value = srv.hysteriaPinSha256 || '';
  document.getElementById('cfgWgPub').value = srv.wireGuardPublicKey || '';
  document.getElementById('cfgWgPsk').value = srv.wireGuardPreSharedKey || '';
  document.getElementById('cfgWgAddr').value = srv.wireGuardLocalAddress || '';
  document.getElementById('cfgWgReserved').value = srv.wireGuardReserved || '';
  document.getElementById('cfgWgMtu').value = srv.wireGuardMtu || 1420;
  document.getElementById('cfgWgKeepAlive').value = srv.wireGuardKeepAlive ?? 25;
  document.getElementById('cfgNetwork').value = (srv.network || 'tcp').toLowerCase();
  document.getElementById('cfgHeaderType').value = (srv.headerType || 'none').toLowerCase();
  document.getElementById('cfgHost').value = srv.host || '';
  document.getElementById('cfgPath').value = srv.path || '';
  document.getElementById('cfgServiceName').value = srv.serviceName || '';
  document.getElementById('cfgGrpcMode').value = srv.grpcMode || 'gun';
  document.getElementById('cfgXhttpMode').value = srv.xhttpMode || 'auto';
  document.getElementById('cfgXhttpExtra').value = srv.xhttpExtra || '';
  document.getElementById('cfgFinalMask').value = srv.finalMaskJson || '';
  document.getElementById('cfgSecurity').value = (srv.security || 'none').toLowerCase();
  document.getElementById('cfgFingerprint').value = srv.fingerprint || '';
  document.getElementById('cfgSni').value = srv.sni || '';
  document.getElementById('cfgAlpn').value = srv.alpn || '';
  document.getElementById('cfgEch').value = srv.echConfigList || '';
  document.getElementById('cfgRealityPbk').value = srv.realityPublicKey || '';
  document.getElementById('cfgRealitySid').value = srv.realityShortId || '';
  document.getElementById('cfgRealitySpx').value = srv.realitySpiderX || '';
  document.getElementById('cfgFragmentToggle').checked = Boolean(srv.enableFragmentOverride);
  document.getElementById('cfgEditorError').classList.add('hidden');
  syncConfigEditorVisibility();
  document.getElementById('configEditorDialog').showModal();
}

async function handleImportClipboard() {
  const res = await window.sourcApi.importClipboard();
  showToast(res.messageFa);
}

// --- Event Wiring ---
function bindEvents() {
  // Custom Frameless Titlebar Controls
  const winMinBtn = document.getElementById('winMinBtn');
  const winMaxBtn = document.getElementById('winMaxBtn');
  const winCloseBtn = document.getElementById('winCloseBtn');
  const quickThemeBtn = document.getElementById('quickThemeBtn');
  if (winMinBtn) winMinBtn.onclick = () => window.sourcApi.windowMinimize();
  if (winMaxBtn) winMaxBtn.onclick = () => window.sourcApi.windowToggleMaximize();
  if (winCloseBtn) winCloseBtn.onclick = () => window.sourcApi.windowClose();
  if (quickThemeBtn) {
    quickThemeBtn.onclick = () => {
      const next = appState.settings?.themeMode === 'light' ? 'dark' : 'light';
      window.sourcApi.updateSettings({ themeMode: next });
    };
  }

  document.querySelectorAll('.nav-item').forEach((btn) => {
    btn.onclick = () => switchTab(btn.dataset.tab);
  });

  document.getElementById('connectHeroBtn').onclick = async () => {
    const active = ['CONNECTING', 'VERIFYING_TRAFFIC', 'CONNECTED_VERIFIED', 'CONNECTED_NO_TRAFFIC'].includes(vpnStatus.state);
    if (active) {
      await window.sourcApi.disconnectVpn();
    } else {
      const res = await window.sourcApi.connectVpn();
      if (res && !res.ok && res.errorFa) showToast(res.errorFa);
    }
  };

  document.getElementById('modeSystemProxyBtn').onclick = async () => {
    const res = await window.sourcApi.updateSettings({ connectionMode: 'system_proxy' });
    if (res && res.errorFa) showToast(res.errorFa);
  };
  document.getElementById('modeTunBtn').onclick = async () => {
    const res = await window.sourcApi.updateSettings({ connectionMode: 'tun' });
    if (res && res.errorFa) showToast(res.errorFa);
  };
  document.getElementById('relaunchAdminBtn').onclick = async () => {
    const btn = document.getElementById('relaunchAdminBtn');
    const prevText = btn.textContent;
    btn.disabled = true;
    btn.textContent = t('waitingUac');
    try {
      const res = await window.sourcApi.relaunchAdminTun();
      if (!res || !res.ok) {
        btn.disabled = false;
        btn.textContent = prevText;
        showToast(res?.messageFa || t('relaunchAdminBtn'));
      }
    } catch {
      btn.disabled = false;
      btn.textContent = prevText;
      showToast(t('relaunchAdminBtn'));
    }
  };

  document.getElementById('selectedServerCard').onclick = () => switchTab('subscriptions');
  document.getElementById('homeImportClipBtn').onclick = handleImportClipboard;
  document.getElementById('homeManualAddBtn').onclick = openManualDialog;
  document.getElementById('activeSubRefreshBtn').onclick = () => {
    const sub = getSelectedSubscription();
    if (sub) refreshSubscription(sub.id);
  };
  document.getElementById('acceptDriftBtn').onclick = async () => {
    const res = await window.sourcApi.acceptStaticLocation();
    if (res.messageFa) showToast(res.messageFa);
  };

  document.getElementById('subImportClipBtn').onclick = handleImportClipboard;
  document.getElementById('subManualAddBtn').onclick = openManualDialog;
  document.getElementById('subRefreshAllBtn').onclick = async () => {
    showToast(t('refreshingAll'));
    const res = await window.sourcApi.refreshAllSubscriptions();
    showToast(res.messageFa);
  };
  document.getElementById('testAllBtn').onclick = async () => {
    const res = await window.sourcApi.testAllServers();
    if (res && res.messageFa) showToast(res.messageFa);
  };
  document.getElementById('sortPingChip').onclick = () => {
    sortByPing = !sortByPing;
    renderSubscriptions();
  };
  document.getElementById('onlyFavChip').onclick = () => {
    onlyFavorites = !onlyFavorites;
    renderSubscriptions();
  };
  document.getElementById('serverSearchInput').oninput = (e) => {
    searchQuery = e.target.value;
    renderSubscriptions();
  };

  // Manual Import Dialog
  document.getElementById('manualConfirmBtn').onclick = async () => {
    const raw = document.getElementById('manualLinkInput').value;
    const name = document.getElementById('manualNameInput').value;
    document.getElementById('manualImportDialog').close();
    const res = await window.sourcApi.importText(raw, name);
    showToast(res.messageFa);
  };

  // Rename Dialog
  document.getElementById('renameConfirmBtn').onclick = async () => {
    const name = document.getElementById('renameSubInput').value;
    document.getElementById('renameSubDialog').close();
    if (renameTargetSubId && name.trim()) {
      const res = await window.sourcApi.renameSubscription(renameTargetSubId, name.trim());
      showToast(res.messageFa);
    }
  };

  // Share Config Dialog
  document.getElementById('shareCopyUriBtn').onclick = async () => {
    const uri = document.getElementById('shareCfgUriBox').value;
    if (uri) {
      await window.sourcApi.copyText(uri);
      showToast(t('cfgLinkCopied'));
    }
  };

  // Config Editor Dialog events
  document.getElementById('cfgNetwork').onchange = syncConfigEditorVisibility;
  document.getElementById('cfgSecurity').onchange = syncConfigEditorVisibility;
  document.getElementById('cfgSaveBtn').onclick = async () => {
    if (!editingServer) return;
    const errEl = document.getElementById('cfgEditorError');
    const showErr = (msg) => {
      errEl.textContent = msg;
      errEl.classList.remove('hidden');
    };
    errEl.classList.add('hidden');

    const proto = editingServer.protocol;
    const name = document.getElementById('cfgName').value.trim();

    if (proto === 'Xray JSON') {
      const rawJson = document.getElementById('cfgRawJson').value.trim();
      try {
        const p = JSON.parse(rawJson);
        if (!p || typeof p !== 'object' || Array.isArray(p)) throw new Error();
      } catch {
        return showErr('ساختار JSON واردشده معتبر نیست.');
      }
      const res = await window.sourcApi.updateServer({
        ...editingServer,
        name: name || editingServer.name,
        rawOutboundJson: rawJson,
        rawUri: rawJson
      });
      document.getElementById('configEditorDialog').close();
      if (res?.messageFa) showToast(res.messageFa);
      return;
    }

    const address = document.getElementById('cfgAddress').value.trim();
    const port = parseInt(document.getElementById('cfgPort').value, 10);
    if (!address) return showErr('نشانی سرور (Address) نمی‌تواند خالی باشد.');
    if (!Number.isInteger(port) || port < 1 || port > 65535) {
      return showErr('پورت باید عددی بین ۱ تا ۶۵۵۳۵ باشد.');
    }

    const finalMaskJson = document.getElementById('cfgFinalMask').value.trim();
    if (finalMaskJson) {
      try {
        const parsedMask = JSON.parse(finalMaskJson);
        if (!parsedMask || typeof parsedMask !== 'object' || Array.isArray(parsedMask)) throw new Error();
      } catch {
        return showErr('فرمت finalMask باید یک شیء JSON معتبر (با { ... }) باشد.');
      }
    }

    const payload = {
      ...editingServer,
      name: name || `${address}:${port}`,
      address,
      port,
      username: document.getElementById('cfgUsername').value.trim(),
      uuid: document.getElementById('cfgUuid').value.trim(),
      flow: document.getElementById('cfgFlow').value.trim(),
      encryption:
        proto === 'VMess'
          ? document.getElementById('cfgVmessSec').value.trim() || 'auto'
          : document.getElementById('cfgEncryption').value.trim() || 'none',
      alterId: Math.max(0, parseInt(document.getElementById('cfgAlterId').value, 10) || 0),
      shadowsocksMethod: document.getElementById('cfgSsMethod').value.trim(),
      hysteriaObfsType: document.getElementById('cfgHy2Obfs').value.trim(),
      hysteriaObfsPassword: document.getElementById('cfgHy2ObfsPass').value.trim(),
      hysteriaPinSha256: document.getElementById('cfgHy2Pin').value.trim(),
      wireGuardPublicKey: document.getElementById('cfgWgPub').value.trim(),
      wireGuardPreSharedKey: document.getElementById('cfgWgPsk').value.trim(),
      wireGuardLocalAddress: document.getElementById('cfgWgAddr').value.trim(),
      wireGuardReserved: document.getElementById('cfgWgReserved').value.trim(),
      wireGuardMtu: parseInt(document.getElementById('cfgWgMtu').value, 10) || 1420,
      wireGuardKeepAlive: parseInt(document.getElementById('cfgWgKeepAlive').value, 10) || 25,
      network: document.getElementById('cfgNetwork').value,
      headerType: document.getElementById('cfgHeaderType').value,
      host: document.getElementById('cfgHost').value.trim(),
      path: document.getElementById('cfgPath').value.trim(),
      serviceName: document.getElementById('cfgServiceName').value.trim(),
      grpcMode: document.getElementById('cfgGrpcMode').value,
      xhttpMode: document.getElementById('cfgXhttpMode').value,
      xhttpExtra: document.getElementById('cfgXhttpExtra').value.trim(),
      finalMaskJson,
      security: proto === 'Hysteria2' ? 'tls' : document.getElementById('cfgSecurity').value,
      fingerprint: document.getElementById('cfgFingerprint').value,
      sni: document.getElementById('cfgSni').value.trim(),
      alpn: document.getElementById('cfgAlpn').value.trim(),
      echConfigList: document.getElementById('cfgEch').value.trim(),
      realityPublicKey: document.getElementById('cfgRealityPbk').value.trim(),
      realityShortId: document.getElementById('cfgRealitySid').value.trim(),
      realitySpiderX: document.getElementById('cfgRealitySpx').value.trim(),
      enableFragmentOverride: document.getElementById('cfgFragmentToggle').checked
    };

    const res = await window.sourcApi.updateServer(payload);
    document.getElementById('configEditorDialog').close();
    if (res?.messageFa) showToast(res.messageFa);
  };

  // Direct Bypass
  document.getElementById('directBypassMasterToggle').onchange = (e) => {
    window.sourcApi.updateSettings({ bypassIranDomains: e.target.checked });
  };
  document.getElementById('addCustomDomainBtn').onclick = async () => {
    const inp = document.getElementById('customDomainInput');
    const res = await window.sourcApi.addCustomDirectDomain(inp.value);
    if (res.ok) inp.value = '';
    showToast(res.messageFa);
  };
  document.getElementById('presetSearchInput').oninput = (e) => {
    presetQuery = e.target.value;
    renderDirectBypass();
  };

  // Speed Test & Diagnostics & Logs
  document.getElementById('startSpeedTestBtn').onclick = () => window.sourcApi.startSpeedTest();
  document.getElementById('stopSpeedTestBtn').onclick = () => {
    window.sourcApi.stopSpeedTest();
    document.getElementById('stopSpeedTestBtn').classList.add('hidden');
    document.getElementById('startSpeedTestBtn').disabled = false;
  };
  document.getElementById('runDiagBtn').onclick = () => window.sourcApi.runDiagnostics();
  document.getElementById('copyLogsBtn').onclick = async () => {
    await window.sourcApi.copyText(logs.join('\n'));
    showToast(t('logsCopied'));
  };
  document.getElementById('clearLogsBtn').onclick = () => window.sourcApi.clearLogs();

  // Settings
  document.getElementById('settingConnMode').onchange = async (e) => {
    const res = await window.sourcApi.updateSettings({ connectionMode: e.target.value });
    if (res && res.errorFa) showToast(res.errorFa);
  };
  document.getElementById('settingBypassLan').onchange = (e) =>
    window.sourcApi.updateSettings({ bypassLan: e.target.checked });
  document.getElementById('settingStaticIp').onchange = (e) =>
    window.sourcApi.updateSettings({ staticIpAutoReconnect: e.target.checked });
  document.getElementById('saveDnsBtn').onclick = async () => {
    const d1 = document.getElementById('settingDns1').value.trim() || '1.1.1.1';
    const d2 = document.getElementById('settingDns2').value.trim() || '8.8.8.8';
    await window.sourcApi.updateSettings({ primaryDns: d1, secondaryDns: d2 });
    showToast(t('dnsSaved'));
  };
  document.getElementById('settingFragment').onchange = (e) =>
    window.sourcApi.updateSettings({ enableFragment: e.target.checked });
  document.getElementById('settingMux').onchange = (e) =>
    window.sourcApi.updateSettings({ enableMux: e.target.checked });
  document.querySelectorAll('[data-theme-choice]').forEach((btn) => {
    btn.onclick = () => window.sourcApi.updateSettings({ themeMode: btn.dataset.themeChoice });
  });
  document.querySelectorAll('[data-lang-choice]').forEach((btn) => {
    btn.onclick = () => window.sourcApi.updateSettings({ language: btn.dataset.langChoice });
  });

  // Exclusive smooth accordion behavior in Settings
  const allAccordions = document.querySelectorAll('.settings-accordion');
  allAccordions.forEach((acc) => {
    acc.addEventListener('toggle', () => {
      if (acc.open) {
        allAccordions.forEach((other) => {
          if (other !== acc && other.open) other.open = false;
        });
        if (acc.dataset.acc === 'lan') refreshLanShareInfo();
      }
    });
  });

  // LAN Share setup & guide tabs
  document.querySelectorAll('[data-lan-tab]').forEach((btn) => {
    btn.onclick = () => {
      const target = btn.dataset.lanTab;
      document.querySelectorAll('[data-lan-tab]').forEach((b) => b.classList.toggle('active', b === btn));
      document.getElementById('lanPaneSetup')?.classList.toggle('hidden', target !== 'setup');
      document.getElementById('lanPaneGuide')?.classList.toggle('hidden', target !== 'guide');
    };
  });
  const lanToggle = document.getElementById('settingLanShare');
  if (lanToggle) {
    lanToggle.onchange = async (e) => {
      await window.sourcApi.updateSettings({ lanProxyShareEnabled: e.target.checked });
      refreshLanShareInfo();
    };
  }
  const lanRefreshBtn = document.getElementById('lanRefreshIpsBtn');
  if (lanRefreshBtn) lanRefreshBtn.onclick = () => refreshLanShareInfo();
  const lanResetBtn = document.getElementById('lanResetStatsBtn');
  if (lanResetBtn) {
    lanResetBtn.onclick = async () => {
      await window.sourcApi.resetLanShareStats();
    };
  }
  const lanFwBtn = document.getElementById('lanFirewallBtn');
  if (lanFwBtn) {
    lanFwBtn.onclick = async () => {
      const res = await window.sourcApi.enableLanFirewall();
      if (res?.messageFa) showToast(res.messageFa);
    };
  }

  document.getElementById('settingLaunchStartup').onchange = (e) =>
    window.sourcApi.updateSettings({ launchOnStartup: e.target.checked });
  document.getElementById('settingMinTray').onchange = (e) =>
    window.sourcApi.updateSettings({ minimizeToTray: e.target.checked });

  const checkUpdatesBtn = document.getElementById('checkUpdatesBtn');
  if (checkUpdatesBtn) {
    checkUpdatesBtn.onclick = async () => {
      checkUpdatesBtn.disabled = true;
      checkUpdatesBtn.textContent = t('checkingUpdates');
      try {
        const res = await window.sourcApi.checkForUpdates(true);
        if (res && !res.hasUpdate && res.messageFa) {
          showToast(res.messageFa);
        }
      } finally {
        checkUpdatesBtn.disabled = false;
        checkUpdatesBtn.textContent = t('checkUpdatesBtn');
      }
    };
  }

  // Quota / Expiry Reminder Popup actions
  document.getElementById('quotaAlertRemindLaterBtn').onclick = () => {
    if (activeQuotaAlert) {
      sessionDismissedQuotaSubIds.add(activeQuotaAlert.subId);
      activeQuotaAlert = null;
    }
    document.getElementById('quotaAlertDialog').close();
  };
  document.getElementById('quotaAlertDontShowBtn').onclick = async () => {
    if (activeQuotaAlert) {
      const current = Array.isArray(appState.settings?.dismissedQuotaAlertKeys)
        ? appState.settings.dismissedQuotaAlertKeys
        : [];
      const next = Array.from(new Set([...current, activeQuotaAlert.cycleKey]));
      activeQuotaAlert = null;
      await window.sourcApi.updateSettings({ dismissedQuotaAlertKeys: next });
    }
    document.getElementById('quotaAlertDialog').close();
  };

  // GitHub Update Popup actions
  document.getElementById('updateDownloadBtn').onclick = async () => {
    const url = pendingUpdateInfo?.releaseUrl || 'https://github.com/hamed0057/sourcapp/releases/latest';
    document.getElementById('updateAlertDialog').close();
    await window.sourcApi.openExternal(url);
  };
  document.getElementById('updateIgnoreBtn').onclick = async () => {
    const ver = pendingUpdateInfo?.latestVersion || '';
    document.getElementById('updateAlertDialog').close();
    if (ver) {
      await window.sourcApi.updateSettings({ ignoredUpdateVersion: ver });
      showToast(`اعلان نسخه v${ver} غیرفعال شد.`);
    }
  };
}

// --- IPC Subscriptions ---
window.sourcApi.onStateUpdated((st) => {
  appState = st;
  renderAll();
  checkAndShowQuotaAlert();
});

window.sourcApi.onVpnStatus((st) => {
  vpnStatus = st;
  renderHome();
});

window.sourcApi.onLanShareStats((stats) => {
  lanShareStats = stats || lanShareStats;
  renderLanClients();
});

window.sourcApi.onXrayLog((line) => {
  logs.push(line);
  if (logs.length > 300) logs = logs.slice(-300);
  renderLogs();
});

window.sourcApi.onXrayLogsCleared(() => {
  logs = [];
  renderLogs();
});

window.sourcApi.onToast((msg) => showToast(msg));

window.sourcApi.onUpdateAvailable((info) => {
  showUpdateDialog(info);
});

window.sourcApi.onWindowMaximized((isMax) => {
  const sq = document.getElementById('maxIconSquare');
  const rs = document.getElementById('maxIconRestore');
  if (sq && rs) {
    sq.classList.toggle('hidden', isMax);
    rs.classList.toggle('hidden', !isMax);
  }
});

window.sourcApi.onTestAllProgress(({ active, done, total, subId = null }) => {
  testingBatchState = { active: Boolean(active), subId: subId || null, done: done || 0, total: total || 0 };
  const btn = document.getElementById('testAllBtn');
  const lang = getLang();

  if (!subId) {
    if (!active) {
      btn.textContent = t('testAll');
    } else if (lang === 'en') {
      btn.textContent = `Testing ${done} / ${total} (Cancel)`;
    } else if (lang === 'ru') {
      btn.textContent = `Тест ${done} / ${total} (Отмена)`;
    } else {
      btn.textContent = `تست ${toFa(done)} / ${toFa(total)} (لغو)`;
    }
  } else {
    btn.textContent = t('testAll');
  }

  // Update per-subscription Ping pills smoothly in-place
  const pingSvg = '<svg viewBox="0 0 24 24" width="13" height="13" fill="none" stroke="currentColor" stroke-width="2.1" stroke-linecap="round" stroke-linejoin="round"><path d="M5 12.55a11 11 0 0 1 14.08 0"></path><path d="M8.53 16.11a6 6 0 0 1 6.95 0"></path><circle cx="12" cy="19.5" r="1"></circle></svg>';
  document.querySelectorAll('.btn-ping-sub').forEach((el) => {
    const isThis = Boolean(active) && subId && el.dataset.subId === subId;
    el.classList.toggle('testing', isThis);
    if (isThis) {
      el.innerHTML = `<span class="mini-spin"></span><span>${toFa(done)}/${toFa(total)}</span>`;
    } else {
      el.innerHTML = `${pingSvg}<span>${t('pingSub')}</span>`;
    }
  });
});

window.sourcApi.onSpeedTestUpdate((res) => {
  const running = ['PING', 'DOWNLOAD', 'UPLOAD'].includes(res.phase);
  document.getElementById('startSpeedTestBtn').disabled = running;
  document.getElementById('stopSpeedTestBtn').classList.toggle('hidden', !running);
  document.getElementById('stDownVal').textContent = (res.downloadMbps || 0).toFixed(1);
  document.getElementById('stUpVal').textContent = (res.uploadMbps || 0).toFixed(1);
  document.getElementById('stPingVal').textContent =
    res.pingMs != null ? `${toFa(res.pingMs)} / ${toFa(res.jitterMs || 0)} ms` : '—';
  document.getElementById('stProgressBar').style.width = `${Math.round((res.progress || 0) * 100)}%`;
  const stBadgeLoc = localizedExitLocation(res.exitCountryCode, res.exitCityRaw, res.exitLocationDisplayFa);
  setRichEmojiText(document.getElementById('stModeBadge'), stBadgeLoc || res.serverLabel || t('speedTestTitle'));
  const phaseMap = {
    PING: t('speedPhasePing'),
    DOWNLOAD: t('speedPhaseDown'),
    UPLOAD: t('speedPhaseUp'),
    DONE: t('speedPhaseDone'),
    ERROR: res.errorMessageFa || t('speedPhaseErr')
  };
  document.getElementById('stPhaseText').textContent = phaseMap[res.phase] || '';

  const qBox = document.getElementById('stQualityBox');
  if (qBox) {
    if (res.phase === 'DONE' && res.qualityRatingKey) {
      const qMap = {
        EXCELLENT: t('qualityExcellent'),
        GOOD: t('qualityGood'),
        FAIR: t('qualityFair'),
        WEAK: t('qualityWeak')
      };
      qBox.textContent = qMap[res.qualityRatingKey] || '';
      qBox.className = `speed-quality-box ${res.qualityRatingKey}`;
    } else {
      qBox.className = 'speed-quality-box hidden';
    }
  }
});

window.sourcApi.onDiagnosticsUpdate((report) => {
  document.getElementById('runDiagBtn').disabled = Boolean(report.isRunning);
  const list = document.getElementById('diagStepsList');
  list.textContent = '';
  for (const s of report.steps || []) {
    const row = document.createElement('div');
    row.className = `diag-row ${s.status}`;
    const title = document.createElement('strong');
    title.textContent = s.titleFa;
    const sum = document.createElement('div');
    sum.textContent = s.summaryFa;
    row.append(title, sum);
    if (s.tipFa) {
      const tip = document.createElement('div');
      tip.className = 'muted small-label';
      tip.textContent = `${t('tipPrefix')} ${s.tipFa}`;
      row.appendChild(tip);
    }
    list.appendChild(row);
  }
  const verdict = document.getElementById('diagVerdictBox');
  if (!report.isRunning && report.overallSummaryFa) {
    verdict.classList.remove('hidden');
    document.getElementById('diagOverall').textContent = report.overallSummaryFa;
    document.getElementById('diagAction').textContent = report.recommendedActionFa || '';
  } else {
    verdict.classList.add('hidden');
  }
});

// Live 1-second session duration tick
setInterval(() => {
  if (
    (vpnStatus.state === 'CONNECTED_VERIFIED' || vpnStatus.state === 'CONNECTED_NO_TRAFFIC') &&
    vpnStatus.connectedSinceMillis > 0
  ) {
    document.getElementById('sessionTimer').textContent =
      `${t('sessionDuration')}: ${formatDuration(Date.now() - vpnStatus.connectedSinceMillis)}`;
  }
}, 1000);

// --- Bootstrap ---
(async () => {
  bindEvents();
  const boot = await window.sourcApi.getBootstrap();
  appState = boot.state;
  vpnStatus = boot.vpnStatus;
  if (boot.lanShareStats) lanShareStats = boot.lanShareStats;
  directPresets = boot.directPresets || [];
  logs = boot.logs || [];
  isAdmin = Boolean(boot.isAdmin);
  document.getElementById('appVersionLabel').textContent = `v${boot.appVersion}`;
  document.getElementById('xrayVersionLabel').textContent = boot.xrayVersion || 'Xray-core';
  document.getElementById('adminBadge').classList.toggle('hidden', !isAdmin);
  renderAll();
  renderLogs();
  setTimeout(checkAndShowQuotaAlert, 600);
})();
