'use strict';

const dns = require('dns').promises;
const net = require('net');
const https = require('https');
const { isExpired, formatRemainingVolumeSentence, toPersianDigits } = require('./jalali');
const { resolveExitLocation } = require('./xrayManager');
const { LOCAL_HTTP_PORT } = require('./xrayConfigBuilder');

function tcpPing(ip, port, timeoutMs = 4000) {
  return new Promise((resolve) => {
    const start = Date.now();
    const sock = net.createConnection({ host: ip, port, timeout: timeoutMs }, () => {
      const rtt = Math.max(1, Date.now() - start);
      sock.destroy();
      resolve(rtt);
    });
    sock.on('error', () => {
      sock.destroy();
      resolve(-1);
    });
    sock.on('timeout', () => {
      sock.destroy();
      resolve(-1);
    });
  });
}

async function checkDirectInternet() {
  const urls = [
    'https://connectivitycheck.gstatic.com/generate_204',
    'https://captive.apple.com/hotspot-detect.html',
    'https://www.aparat.com/'
  ];
  for (const url of urls) {
    const start = Date.now();
    try {
      const ok = await new Promise((resolve) => {
        const req = https.request(url, { method: 'HEAD', timeout: 5000 }, (res) => {
          res.resume();
          resolve(res.statusCode >= 200 && res.statusCode < 400);
        });
        req.on('error', () => resolve(false));
        req.on('timeout', () => {
          req.destroy();
          resolve(false);
        });
        req.end();
      });
      if (ok) {
        return {
          status: 'PASSED',
          summaryFa: `اینترنت ویندوز متصل و سالم است (${toPersianDigits(Date.now() - start)} ms).`
        };
      }
    } catch {
      // try next
    }
  }
  return {
    status: 'FAILED',
    summaryFa: 'اتصال اینترنت ویندوز قطع است یا پاسخ نمی‌دهد.',
    tipFa: 'اتصال Wi-Fi، کابل شبکه یا تنظیمات DNS ویندوز را بررسی کنید.'
  };
}

async function runDiagnostics(xrayManager, store, onProgress) {
  const server = store.getSelectedServer();
  const sub = store.getSelectedSubscription();

  const steps = [
    { id: 'internet', titleFa: '۱. اینترنت سیستم و شبکه', status: 'PENDING', summaryFa: 'در صف بررسی...', tipFa: '' },
    { id: 'subscription', titleFa: '۲. اعتبار و حجم اشتراک', status: 'PENDING', summaryFa: 'در صف بررسی...', tipFa: '' },
    { id: 'server_reach', titleFa: '۳. دسترسی به سرور VPN', status: 'PENDING', summaryFa: 'در صف بررسی...', tipFa: '' },
    { id: 'traffic_pass', titleFa: '۴. عبور واقعی ترافیک از سرور', status: 'PENDING', summaryFa: 'در صف بررسی...', tipFa: '' }
  ];

  const emit = (running = true, overall = '', action = '') => {
    onProgress({
      isRunning: running,
      steps: steps.map((s) => ({ ...s })),
      overallSummaryFa: overall,
      recommendedActionFa: action,
      serverName: server?.name || 'انتخاب نشده',
      subscriptionName: sub?.name || 'بدون اشتراک'
    });
  };

  // Step 1
  steps[0] = { ...steps[0], status: 'RUNNING', summaryFa: 'در حال بررسی اینترنت ویندوز...' };
  emit();
  const netRes = await checkDirectInternet();
  steps[0] = { ...steps[0], ...netRes };
  emit();

  if (netRes.status === 'FAILED') {
    steps[1] = { ...steps[1], status: 'WARNING', summaryFa: 'به دلیل قطع اینترنت بررسی نشد' };
    steps[2] = { ...steps[2], status: 'FAILED', summaryFa: 'بدون اینترنت امکان دسترسی به سرور نیست' };
    steps[3] = { ...steps[3], status: 'FAILED', summaryFa: 'ترافیک عبور نمی‌کند' };
    emit(false, 'اینترنت سیستم شما قطع است.', 'ابتدا اتصال شبکه ویندوز را برقرار کرده و دوباره تست بگیرید.');
    return;
  }

  // Step 2
  steps[1] = { ...steps[1], status: 'RUNNING', summaryFa: 'در حال بررسی وضعیت اشتراک...' };
  emit();
  if (!server) {
    steps[1] = { ...steps[1], status: 'FAILED', summaryFa: 'هیچ سروری انتخاب نشده است.' };
    steps[2] = { ...steps[2], status: 'FAILED', summaryFa: 'ابتدا اشتراک یا کانفیگ اضافه کنید.' };
    steps[3] = { ...steps[3], status: 'FAILED', summaryFa: 'ترافیک قابل بررسی نیست.' };
    emit(false, 'هنوز سروری انتخاب نکرده‌اید.', 'از تب «اشتراک‌ها» لینک اشتراک یا کانفیگ خود را اضافه کنید.');
    return;
  }
  if (!sub || sub.isStandalone) {
    steps[1] = {
      ...steps[1],
      status: 'PASSED',
      summaryFa: `کانفیگ تکی آماده اتصال (${server.protocol} · ${server.securitySummary}).`
    };
  } else if (isExpired(sub.expireTimestampSeconds)) {
    steps[1] = {
      ...steps[1],
      status: 'FAILED',
      summaryFa: `مدت اشتراک «${sub.name}» به پایان رسیده است.`,
      tipFa: 'پس از تمدید اشتراک، دکمه «آپدیت اشتراک» را بزنید.'
    };
  } else if (sub.totalBytes > 0 && sub.uploadBytes + sub.downloadBytes >= sub.totalBytes) {
    steps[1] = {
      ...steps[1],
      status: 'FAILED',
      summaryFa: `حجم اشتراک «${sub.name}» تمام شده است.`,
      tipFa: 'پس از شارژ اشتراک، دکمه «آپدیت اشتراک» را بزنید.'
    };
  } else {
    steps[1] = {
      ...steps[1],
      status: 'PASSED',
      summaryFa: `اشتراک معتبر است (${formatRemainingVolumeSentence(sub.uploadBytes, sub.downloadBytes, sub.totalBytes)}).`
    };
  }
  emit();

  // Step 3
  steps[2] = { ...steps[2], status: 'RUNNING', summaryFa: `در حال بررسی پاسخ‌گویی سرور ${server.name}...` };
  emit();
  const isUdpOnly =
    server.protocol === 'Hysteria2' ||
    server.protocol === 'WireGuard' ||
    server.protocol === 'Xray JSON' ||
    ['kcp', 'mkcp'].includes((server.network || '').toLowerCase());

  if (server.protocol === 'Xray JSON' && server.address === 'xray-json') {
    steps[2] = { ...steps[2], status: 'PASSED', summaryFa: 'کانفیگ سفارشی Xray JSON شناسایی شد.' };
  } else {
    let ip = null;
    try {
      const lookup = await dns.lookup(server.address);
      ip = lookup.address;
    } catch {
      ip = null;
    }
    if (!ip) {
      steps[2] = {
        ...steps[2],
        status: 'FAILED',
        summaryFa: 'آدرس سرور توسط DNS پیدا نشد.',
        tipFa: 'دکمه «آپدیت اشتراک» را بزنید یا DNS ویندوز را بررسی کنید.'
      };
    } else if (isUdpOnly) {
      steps[2] = {
        ...steps[2],
        status: 'PASSED',
        summaryFa: `سرور ${server.protocol} (بستر UDP) شناسایی شد؛ تست نهایی در مرحله بعد انجام می‌شود.`
      };
    } else {
      const rtt = await tcpPing(ip, server.port);
      if (rtt > 0) {
        steps[2] = {
          ...steps[2],
          status: 'PASSED',
          summaryFa: `سرور در دسترس است (پینگ پایه ${toPersianDigits(rtt)} ms).`
        };
      } else {
        steps[2] = {
          ...steps[2],
          status: 'FAILED',
          summaryFa: 'سرور روی این پورت پاسخ نمی‌دهد یا توسط شبکه محدود شده است.',
          tipFa: 'ابتدا «آپدیت اشتراک» را بزنید یا سرور دیگری را امتحان کنید.'
        };
      }
    }
  }
  emit();

  // Step 4
  steps[3] = { ...steps[3], status: 'RUNNING', summaryFa: 'در حال تست عبور واقعی ترافیک از هسته Xray...' };
  emit();
  let passed = false;
  if (xrayManager.isLocalProxyReady() && xrayManager.status.activeServerId === server.id) {
    const start = Date.now();
    const loc = await resolveExitLocation(true, LOCAL_HTTP_PORT);
    if (loc) {
      passed = true;
      steps[3] = {
        ...steps[3],
        status: 'PASSED',
        summaryFa: `ترافیک با موفقیت عبور می‌کند · موقعیت: ${loc.displayFa} (${toPersianDigits(Date.now() - start)} ms).`
      };
    }
  }
  if (!passed) {
    const xrayMs = await xrayManager.testServerRealDelay(server);
    if (xrayMs > 0) {
      passed = true;
      steps[3] = {
        ...steps[3],
        status: 'PASSED',
        summaryFa: `عبور ترافیک از هسته Xray تایید شد (پینگ واقعی ${toPersianDigits(xrayMs)} ms).`
      };
    } else {
      steps[3] = {
        ...steps[3],
        status: 'FAILED',
        summaryFa: 'ترافیک اینترنت از این سرور عبور نمی‌کند.',
        tipFa: 'ساعت ویندوز را روی تنظیم خودکار بگذارید، اشتراک را آپدیت کنید یا سرور دیگری انتخاب کنید.'
      };
    }
  }

  let overall = 'همه‌چیز سالم است! اینترنت، سرور و عبور ترافیک تایید شدند.';
  let action = 'می‌توانید با خیال راحت از اتصال استفاده کنید.';
  if (steps[1].status === 'FAILED') {
    overall = 'مشکل از وضعیت حجم یا اعتبار اشتراک است.';
    action = 'پس از تمدید اشتراک، دکمه «آپدیت اشتراک» را بزنید.';
  } else if (steps[2].status === 'FAILED') {
    overall = 'سیستم شما به سرور VPN دسترسی ندارد.';
    action = 'دکمه «آپدیت اشتراک» را بزنید یا سرور دیگری را امتحان کنید.';
  } else if (steps[3].status === 'FAILED') {
    overall = 'دسترسی به سرور وجود دارد اما ترافیک عبور نمی‌کند.';
    action = 'تنظیم خودکار تاریخ و ساعت ویندوز را چک کنید و سرور دیگری را تست بگیرید.';
  }
  emit(false, overall, action);
}

module.exports = { runDiagnostics };
