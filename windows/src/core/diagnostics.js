'use strict';

const dns = require('dns').promises;
const net = require('net');
const https = require('https');
const { isExpired, formatRemainingVolumeSentence, toPersianDigits } = require('./jalali');
const { resolveExitLocation } = require('./xrayManager');
const { LOCAL_HTTP_PORT } = require('./xrayConfigBuilder');

function tr(lang, fa, en, ru) {
  if (lang === 'en') return en;
  if (lang === 'ru') return ru;
  return fa;
}

function fmtNum(lang, n) {
  return lang === 'fa' ? toPersianDigits(n) : String(n);
}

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

async function checkDirectInternet(lang) {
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
        const ms = Math.max(1, Date.now() - start);
        return {
          status: 'PASSED',
          summaryFa: tr(
            lang,
            `اینترنت ویندوز متصل و سالم است (${fmtNum(lang, ms)} ms).`,
            `Windows internet is online and healthy (${ms} ms).`,
            `Интернет Windows работает нормально (${ms} ms).`
          )
        };
      }
    } catch {
      // try next
    }
  }
  return {
    status: 'FAILED',
    summaryFa: tr(
      lang,
      'اتصال اینترنت ویندوز قطع است یا پاسخ نمی‌دهد.',
      'Windows internet is offline or not responding.',
      'Интернет на ПК отсутствует или не отвечает.'
    ),
    tipFa: tr(
      lang,
      'اتصال Wi-Fi، کابل شبکه یا تنظیمات DNS ویندوز را بررسی کنید.',
      'Check Wi-Fi, Ethernet cable, or Windows network settings.',
      'Проверьте Wi-Fi, кабель Ethernet или сетевые настройки Windows.'
    )
  };
}

async function checkDnsHealth(settings, lang) {
  const hosts = ['cloudflare.com', 'google.com'];
  let resolved = 0;
  let bestMs = Infinity;
  for (const host of hosts) {
    const start = Date.now();
    try {
      const r = await dns.lookup(host);
      if (r && r.address) {
        resolved++;
        bestMs = Math.min(bestMs, Math.max(1, Date.now() - start));
      }
    } catch {
      // try next
    }
  }
  const primaryDns = (settings?.primaryDns || '1.1.1.1').trim() || '1.1.1.1';
  if (resolved >= 1 && bestMs <= 1200) {
    return {
      status: 'PASSED',
      summaryFa: tr(
        lang,
        `DNS شبکه سالم است (${fmtNum(lang, bestMs)} ms) · DNS تنظیم‌شده: ${primaryDns}`,
        `DNS resolution is healthy (${bestMs} ms) · Configured DNS: ${primaryDns}`,
        `DNS работает корректно (${bestMs} ms) · DNS: ${primaryDns}`
      )
    };
  }
  if (resolved >= 1) {
    return {
      status: 'WARNING',
      summaryFa: tr(
        lang,
        `پاسخ‌گویی DNS کند است (${fmtNum(lang, bestMs)} ms).`,
        `DNS resolution is slow (${bestMs} ms).`,
        `Медленный ответ DNS (${bestMs} ms).`
      ),
      tipFa: tr(
        lang,
        'در بخش تنظیمات DNS بین 1.1.1.1 و 8.8.8.8 جابه‌جا شوید.',
        'Try switching DNS between 1.1.1.1 and 8.8.8.8 in Settings.',
        'Попробуйте сменить DNS на 1.1.1.1 или 8.8.8.8 в настройках.'
      )
    };
  }
  return {
    status: 'FAILED',
    summaryFa: tr(
      lang,
      'DNS ویندوز قادر به ترجمه دامنه‌ها نیست.',
      'Windows DNS failed to resolve domain names.',
      'DNS Windows не может разрешить домены.'
    ),
    tipFa: tr(
      lang,
      'در تنظیمات شبکه ویندوز DNS را روی 1.1.1.1 و 8.8.8.8 بگذارید.',
      'Set Windows adapter DNS to 1.1.1.1 / 8.8.8.8 and retry.',
      'Укажите DNS 1.1.1.1 / 8.8.8.8 в настройках сети Windows.'
    )
  };
}

function formatLocalizedExit(loc, lang) {
  if (!loc) return '';
  if (lang === 'fa') return loc.displayFa || '';
  const cc = String(loc.countryCode || '').trim().toUpperCase();
  let countryName = cc;
  if (cc && cc !== 'UN' && cc.length === 2) {
    try {
      countryName = new Intl.DisplayNames([lang], { type: 'region' }).of(cc) || cc;
    } catch {
      countryName = cc;
    }
  }
  const city = String(loc.cityRaw || '').trim();
  return city ? `${countryName} · ${city}` : countryName;
}

async function runDiagnostics(xrayManager, store, onProgress) {
  const settings = store.getState().settings || {};
  const lang = settings.language || 'fa';
  const server = store.getSelectedServer();
  const sub = store.getSelectedSubscription();
  const pendingTxt = tr(lang, 'در صف بررسی...', 'Pending...', 'Ожидание...');

  const steps = [
    { id: 'internet', titleFa: tr(lang, '۱. اینترنت سیستم و شبکه', '1. System Internet & Network', '1. Интернет и сеть'), status: 'PENDING', summaryFa: pendingTxt, tipFa: '' },
    { id: 'dns_health', titleFa: tr(lang, '۲. سلامت DNS و نام‌یابی دامنه', '2. DNS Health & Resolution', '2. Проверка DNS'), status: 'PENDING', summaryFa: pendingTxt, tipFa: '' },
    { id: 'subscription', titleFa: tr(lang, '۳. اعتبار و حجم اشتراک', '3. Subscription & Quota', '3. Статус подписки'), status: 'PENDING', summaryFa: pendingTxt, tipFa: '' },
    { id: 'server_reach', titleFa: tr(lang, '۴. دسترسی به سرور VPN', '4. VPN Server Reachability', '4. Доступность сервера'), status: 'PENDING', summaryFa: pendingTxt, tipFa: '' },
    { id: 'traffic_pass', titleFa: tr(lang, '۵. عبور واقعی ترافیک از سرور', '5. Real Xray Traffic Check', '5. Проверка трафика Xray'), status: 'PENDING', summaryFa: pendingTxt, tipFa: '' }
  ];

  const emit = (running = true, overall = '', action = '') => {
    onProgress({
      isRunning: running,
      steps: steps.map((s) => ({ ...s })),
      overallSummaryFa: overall,
      recommendedActionFa: action,
      serverName: server?.name || tr(lang, 'انتخاب نشده', 'Not selected', 'Не выбран'),
      subscriptionName: sub?.name || tr(lang, 'بدون اشتراک', 'No subscription', 'Без подписки')
    });
  };

  // Step 1: Internet
  steps[0] = { ...steps[0], status: 'RUNNING', summaryFa: tr(lang, 'در حال بررسی اینترنت ویندوز...', 'Checking internet...', 'Проверка интернета...') };
  emit();
  const netRes = await checkDirectInternet(lang);
  steps[0] = { ...steps[0], ...netRes };
  emit();

  if (netRes.status === 'FAILED') {
    steps[1] = { ...steps[1], status: 'FAILED', summaryFa: tr(lang, 'بدون اینترنت امکان تست DNS نیست', 'Skipped — offline', 'Пропущено') };
    steps[2] = { ...steps[2], status: 'WARNING', summaryFa: tr(lang, 'به دلیل قطع اینترنت بررسی نشد', 'Skipped — offline', 'Пропущено') };
    steps[3] = { ...steps[3], status: 'FAILED', summaryFa: tr(lang, 'بدون اینترنت امکان دسترسی به سرور نیست', 'Cannot reach server offline', 'Нет доступа') };
    steps[4] = { ...steps[4], status: 'FAILED', summaryFa: tr(lang, 'ترافیک عبور نمی‌کند', 'No traffic', 'Нет трафика') };
    emit(
      false,
      tr(lang, 'اینترنت سیستم شما قطع است.', 'Your system internet is offline.', 'Интернет на компьютере отсутствует.'),
      tr(lang, 'ابتدا اتصال شبکه ویندوز را برقرار کرده و دوباره تست بگیرید.', 'Restore your network connection and retry.', 'Восстановите интернет и повторите проверку.')
    );
    return;
  }

  // Step 2: DNS Health
  steps[1] = { ...steps[1], status: 'RUNNING', summaryFa: tr(lang, 'در حال بررسی سلامت DNS...', 'Testing DNS resolution...', 'Проверка DNS...') };
  emit();
  const dnsRes = await checkDnsHealth(settings, lang);
  steps[1] = { ...steps[1], ...dnsRes };
  emit();

  // Step 3: Subscription
  steps[2] = { ...steps[2], status: 'RUNNING', summaryFa: tr(lang, 'در حال بررسی وضعیت اشتراک...', 'Checking subscription...', 'Проверка подписки...') };
  emit();
  if (!server) {
    steps[2] = { ...steps[2], status: 'FAILED', summaryFa: tr(lang, 'هیچ سروری انتخاب نشده است.', 'No server selected.', 'Сервер не выбран.') };
    steps[3] = { ...steps[3], status: 'FAILED', summaryFa: tr(lang, 'ابتدا اشتراک یا کانفیگ اضافه کنید.', 'Add a subscription or config first.', 'Сначала добавьте подписку.') };
    steps[4] = { ...steps[4], status: 'FAILED', summaryFa: tr(lang, 'ترافیک قابل بررسی نیست.', 'Traffic cannot be tested.', 'Трафик не проверен.') };
    emit(
      false,
      tr(lang, 'هنوز سروری انتخاب نکرده‌اید.', 'No server selected yet.', 'Сервер ещё не выбран.'),
      tr(lang, 'از تب «اشتراک‌ها» لینک اشتراک یا کانفیگ خود را اضافه کنید.', 'Import your link in the Subscriptions tab.', 'Добавьте подписку во вкладке «Подписки».')
    );
    return;
  }
  if (!sub || sub.isStandalone) {
    steps[2] = {
      ...steps[2],
      status: 'PASSED',
      summaryFa: tr(
        lang,
        `کانفیگ تکی آماده اتصال (${server.protocol} · ${server.securitySummary}).`,
        `Standalone config ready (${server.protocol} · ${server.securitySummary}).`,
        `Отдельный конфиг готов (${server.protocol} · ${server.securitySummary}).`
      )
    };
  } else if (isExpired(sub.expireTimestampSeconds)) {
    steps[2] = {
      ...steps[2],
      status: 'FAILED',
      summaryFa: tr(lang, `مدت اشتراک «${sub.name}» به پایان رسیده است.`, `Subscription "${sub.name}" has expired.`, `Подписка «${sub.name}» истекла.`),
      tipFa: tr(lang, 'پس از تمدید اشتراک، دکمه «آپدیت اشتراک» را بزنید.', 'Renew and click Update Sub.', 'Продлите и нажмите «Обновить».')
    };
  } else if (sub.totalBytes > 0 && sub.uploadBytes + sub.downloadBytes >= sub.totalBytes) {
    steps[2] = {
      ...steps[2],
      status: 'FAILED',
      summaryFa: tr(lang, `حجم اشتراک «${sub.name}» تمام شده است.`, `Quota for "${sub.name}" is exhausted.`, `Трафик подписки «${sub.name}» закончился.`),
      tipFa: tr(lang, 'پس از شارژ اشتراک، دکمه «آپدیت اشتراک» را بزنید.', 'Recharge and click Update Sub.', 'Пополните и обновите подписку.')
    };
  } else {
    steps[2] = {
      ...steps[2],
      status: 'PASSED',
      summaryFa: tr(
        lang,
        `اشتراک معتبر است (${formatRemainingVolumeSentence(sub.uploadBytes, sub.downloadBytes, sub.totalBytes)}).`,
        'Subscription is active and valid.',
        'Подписка активна и действительна.'
      )
    };
  }
  emit();

  // Step 4: Server Reachability
  steps[3] = { ...steps[3], status: 'RUNNING', summaryFa: tr(lang, `در حال بررسی پاسخ‌گویی سرور ${server.name}...`, `Checking reachability to ${server.name}...`, `Проверка сервера ${server.name}...`) };
  emit();
  const isUdpOnly =
    server.protocol === 'Hysteria2' ||
    server.protocol === 'WireGuard' ||
    server.protocol === 'Xray JSON' ||
    ['kcp', 'mkcp'].includes((server.network || '').toLowerCase());

  if (server.protocol === 'Xray JSON' && server.address === 'xray-json') {
    steps[3] = { ...steps[3], status: 'PASSED', summaryFa: tr(lang, 'کانفیگ سفارشی Xray JSON شناسایی شد.', 'Custom Xray JSON detected.', 'Обнаружен Xray JSON.') };
  } else {
    let ip = null;
    try {
      const lookup = await dns.lookup(server.address);
      ip = lookup.address;
    } catch {
      ip = null;
    }
    if (!ip) {
      steps[3] = {
        ...steps[3],
        status: 'FAILED',
        summaryFa: tr(lang, 'آدرس سرور توسط DNS پیدا نشد.', 'Server hostname could not be resolved.', 'Не удалось найти адрес сервера через DNS.'),
        tipFa: tr(lang, 'دکمه «آپدیت اشتراک» را بزنید یا DNS ویندوز را بررسی کنید.', 'Click Update Sub or check DNS.', 'Обновите подписку или проверьте DNS.')
      };
    } else if (isUdpOnly) {
      steps[3] = {
        ...steps[3],
        status: 'PASSED',
        summaryFa: tr(
          lang,
          `سرور ${server.protocol} (بستر UDP) شناسایی شد؛ تست نهایی در مرحله بعد انجام می‌شود.`,
          `${server.protocol} (UDP) endpoint resolved; verified next.`,
          `Сервер ${server.protocol} (UDP) найден; проверка далее.`
        )
      };
    } else {
      const rtt = await tcpPing(ip, server.port);
      if (rtt > 0) {
        steps[3] = {
          ...steps[3],
          status: 'PASSED',
          summaryFa: tr(
            lang,
            `سرور در دسترس است (پینگ پایه ${fmtNum(lang, rtt)} ms).`,
            `Server is reachable (TCP ping ${rtt} ms).`,
            `Сервер доступен (TCP-пинг ${rtt} ms).`
          )
        };
      } else {
        steps[3] = {
          ...steps[3],
          status: 'FAILED',
          summaryFa: tr(lang, 'سرور روی این پورت پاسخ نمی‌دهد یا توسط شبکه محدود شده است.', 'Server/port did not respond or is blocked.', 'Сервер/порт не отвечает или заблокирован.'),
          tipFa: tr(lang, 'ابتدا «آپدیت اشتراک» را بزنید یا سرور دیگری را امتحان کنید.', 'Update subscription or try another server.', 'Обновите подписку или выберите другой сервер.')
        };
      }
    }
  }
  emit();

  // Step 5: Real Traffic via Xray
  steps[4] = { ...steps[4], status: 'RUNNING', summaryFa: tr(lang, 'در حال تست عبور واقعی ترافیک از هسته Xray...', 'Testing real traffic through Xray...', 'Проверка реального трафика Xray...') };
  emit();
  let passed = false;
  if (xrayManager.isLocalProxyReady() && xrayManager.status.activeServerId === server.id) {
    const start = Date.now();
    const proxyPort = xrayManager.activeInternalHttpPort || LOCAL_HTTP_PORT;
    const loc = await resolveExitLocation(true, proxyPort);
    if (loc) {
      passed = true;
      const ms = Math.max(1, Date.now() - start);
      const locDisplay = formatLocalizedExit(loc, lang);
      steps[4] = {
        ...steps[4],
        status: 'PASSED',
        summaryFa: tr(
          lang,
          `ترافیک با موفقیت عبور می‌کند · موقعیت: ${locDisplay} (${fmtNum(lang, ms)} ms).`,
          `Traffic passes smoothly · Exit: ${locDisplay} (${ms} ms).`,
          `Трафик проходит успешно · Локация: ${locDisplay} (${ms} ms).`
        )
      };
    }
  }
  if (!passed) {
    const xrayMs = await xrayManager.testServerRealDelay(server);
    if (xrayMs > 0) {
      passed = true;
      steps[4] = {
        ...steps[4],
        status: 'PASSED',
        summaryFa: tr(
          lang,
          `عبور ترافیک از هسته Xray تایید شد (پینگ واقعی ${fmtNum(lang, xrayMs)} ms).`,
          `Xray traffic verified (real delay ${xrayMs} ms).`,
          `Трафик через Xray подтверждён (${xrayMs} ms).`
        )
      };
    } else {
      steps[4] = {
        ...steps[4],
        status: 'FAILED',
        summaryFa: tr(lang, 'ترافیک اینترنت از این سرور عبور نمی‌کند.', 'Internet traffic is not passing through this server.', 'Интернет-трафик не проходит через сервер.'),
        tipFa: tr(
          lang,
          'ساعت ویندوز را روی تنظیم خودکار بگذارید، اشتراک را آپدیت کنید یا سرور دیگری انتخاب کنید.',
          'Enable Windows Automatic Time sync, update subscription, or switch servers.',
          'Проверьте автосинхронизацию времени, обновите подписку или смените сервер.'
        )
      };
    }
  }

  let overall = tr(
    lang,
    'همه‌چیز سالم است! اینترنت، DNS، سرور و عبور ترافیک تایید شدند.',
    'Everything is healthy! Internet, DNS, Server & Traffic verified.',
    'Всё отлично! Интернет, DNS, сервер и трафик работают.'
  );
  let action = tr(
    lang,
    'می‌توانید با خیال راحت از اتصال استفاده کنید.',
    'You are ready to browse securely or run Speed Test.',
    'Можно спокойно пользоваться или запустить тест скорости.'
  );
  if (steps[1].status === 'FAILED') {
    overall = tr(lang, 'DNS سیستم دچار اختلال است.', 'System DNS resolution failed.', 'Сбой DNS системы.');
    action = tr(lang, 'DNS کارت شبکه ویندوز را روی 1.1.1.1 تنظیم کنید.', 'Set Windows DNS to 1.1.1.1 / 8.8.8.8.', 'Установите DNS 1.1.1.1 / 8.8.8.8 в Windows.');
  } else if (steps[2].status === 'FAILED') {
    overall = tr(lang, 'مشکل از وضعیت حجم یا اعتبار اشتراک است.', 'Subscription quota or validity issue.', 'Проблема со сроком или трафиком подписки.');
    action = tr(lang, 'پس از تمدید اشتراک، دکمه «آپدیت اشتراک» را بزنید.', 'Renew and click Update Sub.', 'Продлите подписку и обновите её.');
  } else if (steps[3].status === 'FAILED') {
    overall = tr(lang, 'سیستم شما به سرور VPN دسترسی ندارد.', 'Cannot reach the VPN server.', 'Нет доступа к серверу VPN.');
    action = tr(lang, 'دکمه «آپدیت اشتراک» را بزنید یا سرور دیگری را امتحان کنید.', 'Update subscription or test another server.', 'Обновите подписку или выберите другой сервер.');
  } else if (steps[4].status === 'FAILED') {
    overall = tr(lang, 'دسترسی به سرور وجود دارد اما ترافیک عبور نمی‌کند.', 'Server reachable, but tunnel traffic blocked.', 'Сервер доступен, но трафик не проходит.');
    action = tr(lang, 'تنظیم خودکار تاریخ و ساعت ویندوز را چک کنید و سرور دیگری را تست بگیرید.', 'Check Automatic Date/Time and try another server.', 'Проверьте авто-время Windows и выберите другой сервер.');
  }
  emit(false, overall, action);
}

module.exports = { runDiagnostics };
