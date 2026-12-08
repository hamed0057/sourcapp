'use strict';

const PERSIAN_MONTHS = [
  'فروردین', 'اردیبهشت', 'خرداد',
  'تیر', 'مرداد', 'شهریور',
  'مهر', 'آبان', 'آذر',
  'دی', 'بهمن', 'اسفند'
];

const PERSIAN_DIGITS = ['۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹'];

function toPersianDigits(input) {
  const str = String(input ?? '');
  let out = '';
  for (let i = 0; i < str.length; i++) {
    const c = str.charCodeAt(i);
    if (c >= 48 && c <= 57) {
      out += PERSIAN_DIGITS[c - 48];
    } else {
      out += str[i];
    }
  }
  return out;
}

function gregorianToJalali(gy, gm, gd) {
  const gdm = [0, 31, 59, 90, 120, 151, 181, 212, 243, 273, 304, 334];
  const gy2 = gm > 2 ? gy + 1 : gy;
  let days =
    355666 +
    365 * gy +
    Math.floor((gy2 + 3) / 4) -
    Math.floor((gy2 + 99) / 100) +
    Math.floor((gy2 + 399) / 400) +
    gd +
    gdm[gm - 1];
  let jy = -1595 + 33 * Math.floor(days / 12053);
  days %= 12053;
  jy += 4 * Math.floor(days / 1461);
  days %= 1461;
  if (days > 365) {
    jy += Math.floor((days - 1) / 365);
    days = (days - 1) % 365;
  }
  let jm;
  let jd;
  if (days < 186) {
    jm = 1 + Math.floor(days / 31);
    jd = 1 + (days % 31);
  } else {
    jm = 7 + Math.floor((days - 186) / 30);
    jd = 1 + ((days - 186) % 30);
  }
  return { year: jy, month: jm, day: jd };
}

function fromEpochMillis(epochMillis) {
  // Use Asia/Tehran (+03:30) offset cleanly
  const tehranMs = epochMillis + 3.5 * 3600 * 1000;
  const d = new Date(tehranMs);
  const base = gregorianToJalali(d.getUTCFullYear(), d.getUTCMonth() + 1, d.getUTCDate());
  return {
    ...base,
    hour: d.getUTCHours(),
    minute: d.getUTCMinutes()
  };
}

function pad2(n) {
  return String(n).padStart(2, '0');
}

function formatDateNumeric(epochMillis) {
  if (!epochMillis || epochMillis <= 0) return 'نامحدود';
  const j = fromEpochMillis(epochMillis);
  return toPersianDigits(`${String(j.year).padStart(4, '0')}/${pad2(j.month)}/${pad2(j.day)}`);
}

function formatDateTime(epochMillis) {
  if (!epochMillis || epochMillis <= 0) return 'هرگز';
  const j = fromEpochMillis(epochMillis);
  return toPersianDigits(
    `${String(j.year).padStart(4, '0')}/${pad2(j.month)}/${pad2(j.day)} - ${pad2(j.hour)}:${pad2(j.minute)}`
  );
}

function formatRelativeLastUpdated(lastUpdatedMillis, nowMillis = Date.now()) {
  if (!lastUpdatedMillis || lastUpdatedMillis <= 0) return 'به‌روزرسانی نشده';
  const diffSec = Math.max(0, Math.floor((nowMillis - lastUpdatedMillis) / 1000));
  if (diffSec < 60) return 'لحظاتی پیش';
  if (diffSec < 3600) return `${toPersianDigits(Math.floor(diffSec / 60))} دقیقه پیش`;
  if (diffSec < 86400) return `${toPersianDigits(Math.floor(diffSec / 3600))} ساعت پیش`;
  return formatDateTime(lastUpdatedMillis);
}

function isExpired(expireEpochSeconds, nowMillis = Date.now()) {
  return Boolean(expireEpochSeconds && expireEpochSeconds > 0 && expireEpochSeconds * 1000 <= nowMillis);
}

function formatRemainingDays(expireEpochSeconds, nowMillis = Date.now()) {
  if (!expireEpochSeconds || expireEpochSeconds <= 0) return 'مدت نامحدود';
  const diffMs = expireEpochSeconds * 1000 - nowMillis;
  if (diffMs <= 0) return 'منقضی شده';
  const totalHours = Math.floor(diffMs / (1000 * 3600));
  const days = Math.floor(totalHours / 24);
  if (days >= 1) return `${toPersianDigits(days)} روز تا پایان`;
  if (totalHours >= 1) return `${toPersianDigits(totalHours)} ساعت تا پایان`;
  return 'کمتر از ۱ ساعت تا پایان';
}

function formatSmartNumber(value) {
  const rounded = Math.round(value * 10) / 10;
  if (Math.abs(rounded - Math.trunc(rounded)) < 0.05) {
    return String(Math.trunc(rounded));
  }
  return rounded.toFixed(1);
}

function formatDataSizeShort(bytes) {
  const safe = Math.max(0, Number(bytes) || 0);
  const kb = 1024;
  const mb = kb * 1024;
  const gb = mb * 1024;
  const tb = gb * 1024;
  let raw;
  if (safe >= tb) raw = `${formatSmartNumber(safe / tb)} ترابایت`;
  else if (safe >= gb) raw = `${formatSmartNumber(safe / gb)} گیگ`;
  else if (safe >= mb) raw = `${formatSmartNumber(safe / mb)} مگ`;
  else if (safe >= kb) raw = `${formatSmartNumber(safe / kb)} کیلوبایت`;
  else raw = `${safe} بایت`;
  return toPersianDigits(raw);
}

function formatRemainingVolumeSentence(uploadBytes, downloadBytes, totalBytes) {
  const used = Math.max(0, Number(uploadBytes) || 0) + Math.max(0, Number(downloadBytes) || 0);
  const total = Math.max(0, Number(totalBytes) || 0);
  if (total <= 0) {
    return used > 0 ? `حجم نامحدود (${formatDataSizeShort(used)} مصرف‌شده)` : 'حجم نامحدود';
  }
  const remaining = Math.max(0, total - used);
  if (remaining === 0) return `حجم تمام شده (از ${formatDataSizeShort(total)})`;
  return `${formatDataSizeShort(remaining)} از ${formatDataSizeShort(total)} باقی مونده`;
}

function formatSpeed(bytesPerSecond) {
  const safe = Math.max(0, Number(bytesPerSecond) || 0);
  let raw;
  if (safe >= 1024 * 1024) raw = `${(safe / (1024 * 1024)).toFixed(1)} MB/s`;
  else if (safe >= 1024) raw = `${Math.round(safe / 1024)} KB/s`;
  else raw = `${Math.round(safe)} B/s`;
  return `\u2066${raw}\u2069`;
}

function formatDuration(durationMillis) {
  const totalSec = Math.max(0, Math.floor((Number(durationMillis) || 0) / 1000));
  const h = Math.floor(totalSec / 3600);
  const m = Math.floor((totalSec % 3600) / 60);
  const s = totalSec % 60;
  return toPersianDigits(`${pad2(h)}:${pad2(m)}:${pad2(s)}`);
}

module.exports = {
  PERSIAN_MONTHS,
  toPersianDigits,
  gregorianToJalali,
  fromEpochMillis,
  formatDateNumeric,
  formatDateTime,
  formatRelativeLastUpdated,
  isExpired,
  formatRemainingDays,
  formatDataSizeShort,
  formatRemainingVolumeSentence,
  formatSpeed,
  formatDuration
};
