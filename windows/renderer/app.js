'use strict';

// --- Minimal Persian / Jalali Formatters for Renderer ---
const FA_DIGITS = ['۰', '۱', '۲', '۳', '۴', '۵', '۶', '۷', '۸', '۹'];

function toFa(v) {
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
  if (!epochMs || epochMs <= 0) return 'نامحدود';
  const d = new Date(epochMs + 3.5 * 3600 * 1000);
  const j = gregorianToJalali(d.getUTCFullYear(), d.getUTCMonth() + 1, d.getUTCDate());
  return toFa(`${String(j.year).padStart(4, '0')}/${String(j.month).padStart(2, '0')}/${String(j.day).padStart(2, '0')}`);
}

function formatRelative(ms) {
  if (!ms || ms <= 0) return 'به‌روزرسانی نشده';
  const diff = Math.max(0, Math.floor((Date.now() - ms) / 1000));
  if (diff < 60) return 'لحظاتی پیش';
  if (diff < 3600) return `${toFa(Math.floor(diff / 60))} دقیقه پیش`;
  if (diff < 86400) return `${toFa(Math.floor(diff / 3600))} ساعت پیش`;
  return formatShamsiDate(ms);
}

function formatBytesShort(bytes) {
  const b = Math.max(0, Number(bytes) || 0);
  const kb = 1024;
  const mb = kb * 1024;
  const gb = mb * 1024;
  const tb = gb * 1024;
  const fmt = (n) => {
    const r = Math.round(n * 10) / 10;
    return Math.abs(r - Math.trunc(r)) < 0.05 ? String(Math.trunc(r)) : r.toFixed(1);
  };
  if (b >= tb) return toFa(`${fmt(b / tb)} ترابایت`);
  if (b >= gb) return toFa(`${fmt(b / gb)} گیگ`);
  if (b >= mb) return toFa(`${fmt(b / mb)} مگ`);
  if (b >= kb) return toFa(`${fmt(b / kb)} کیلوبایت`);
  return toFa(`${b} بایت`);
}

function formatRemainingVolume(up, down, total) {
  const used = Math.max(0, up || 0) + Math.max(0, down || 0);
  if (!total || total <= 0) return used > 0 ? `حجم نامحدود (${formatBytesShort(used)} مصرف‌شده)` : 'حجم نامحدود';
  const rem = Math.max(0, total - used);
  if (rem === 0) return `حجم تمام شده (از ${formatBytesShort(total)})`;
  return `${formatBytesShort(rem)} از ${formatBytesShort(total)} باقی مونده`;
}

function formatRemainingDays(expireSec) {
  if (!expireSec || expireSec <= 0) return { text: 'مدت نامحدود', expired: false };
  const diff = expireSec * 1000 - Date.now();
  if (diff <= 0) return { text: 'منقضی شده', expired: true };
  const hours = Math.floor(diff / 3600000);
  const days = Math.floor(hours / 24);
  if (days >= 1) return { text: `${toFa(days)} روز تا پایان`, expired: false };
  if (hours >= 1) return { text: `${toFa(hours)} ساعت تا پایان`, expired: false };
  return { text: 'کمتر از ۱ ساعت تا پایان', expired: false };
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

// --- App State ---
let appState = { subscriptions: [], servers: [], selectedServerId: null, settings: {} };
let vpnStatus = { state: 'DISCONNECTED', statusDetailFa: 'اتصال برقرار نیست' };
let directPresets = [];
let logs = [];
let isAdmin = false;
let sortByPing = false;
let onlyFavorites = false;
let searchQuery = '';
let presetQuery = '';
let refreshingSubIds = new Set();
let renameTargetSubId = null;
let toastTimer = null;

function showToast(msg) {
  if (!msg) return;
  const el = document.getElementById('toast');
  el.textContent = msg;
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
    el.textContent = 'قطع';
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
    label.textContent = 'متصل';
  } else if (st === 'CONNECTED_NO_TRAFFIC') {
    wrap.classList.add('state-warn');
    pill.classList.add('state-warn');
    if (tbDot) tbDot.classList.add('state-warn');
    label.textContent = 'بدون ترافیک';
  } else if (st === 'CONNECTING' || st === 'VERIFYING_TRAFFIC') {
    wrap.classList.add('state-busy');
    pill.classList.add('state-busy');
    if (tbDot) tbDot.classList.add('state-busy');
    label.textContent = st === 'VERIFYING_TRAFFIC' ? 'بررسی ترافیک' : 'اتصال...';
  } else if (st === 'ERROR') {
    wrap.classList.add('state-error');
    pill.classList.add('state-error');
    if (tbDot) tbDot.classList.add('state-error');
    label.textContent = 'اتصال';
  } else {
    wrap.classList.add('state-disconnected');
    pill.classList.add('state-disconnected');
    if (tbDot) tbDot.classList.add('state-disconnected');
    label.textContent = 'اتصال';
  }

  document.getElementById('statusDetailText').textContent = vpnStatus.statusDetailFa || 'اتصال برقرار نیست';

  const isConn = st === 'CONNECTED_VERIFIED' || st === 'CONNECTED_NO_TRAFFIC';
  const timerEl = document.getElementById('sessionTimer');
  timerEl.classList.toggle('hidden', !(isConn && vpnStatus.connectedSinceMillis > 0));
  if (isConn && vpnStatus.connectedSinceMillis > 0) {
    timerEl.textContent = `مدت اتصال: ${formatDuration(Date.now() - vpnStatus.connectedSinceMillis)}`;
  }

  const telCard = document.getElementById('telemetryCard');
  telCard.classList.toggle('hidden', !isConn);
  if (isConn) {
    document.getElementById('downSpeedVal').textContent = formatSpeed(vpnStatus.downloadSpeedBps);
    document.getElementById('upSpeedVal').textContent = formatSpeed(vpnStatus.uploadSpeedBps);
    document.getElementById('downTotalVal').textContent = formatBytesShort(vpnStatus.sessionDownloadBytes);
    document.getElementById('upTotalVal').textContent = formatBytesShort(vpnStatus.sessionUploadBytes);

    const locRow = document.getElementById('exitLocRow');
    if (vpnStatus.exitLocationDisplayFa) {
      locRow.classList.remove('hidden');
      document.getElementById('exitLocVal').textContent = vpnStatus.exitLocationDisplayFa;
    } else {
      locRow.classList.add('hidden');
    }

    const driftBox = document.getElementById('staticDriftBox');
    if (vpnStatus.isStaticIpLocked && vpnStatus.staticLocationChanged) {
      driftBox.classList.remove('hidden');
      document.getElementById('staticDriftText').textContent =
        `هشدار تغییر کشور/شهر: موقعیت ثابت قبلی (${vpnStatus.expectedPinnedLocationFa || 'نامشخص'}) بوده است.`;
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
    document.getElementById('selectedServerFlag').textContent =
      srv.countryCode && srv.countryCode !== 'UN' ? srv.countryCode : 'GL';
    document.getElementById('selectedServerName').textContent = srv.name;
    document.getElementById('selectedServerCountry').textContent = srv.countryNameFa || '';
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
    document.getElementById('activeSubName').textContent = sub.name;
    document.getElementById('activeSubUpdated').textContent = `آخرین به‌روزرسانی: ${formatRelative(sub.lastUpdatedMillis)}`;
    const refreshBtn = document.getElementById('activeSubRefreshBtn');
    const isRef = refreshingSubIds.has(sub.id);
    refreshBtn.disabled = isRef;
    refreshBtn.textContent = isRef ? 'در حال آپدیت...' : 'آپدیت اشتراک';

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
      sub.expireTimestampSeconds > 0 ? `انقضا: ${formatShamsiDate(sub.expireTimestampSeconds * 1000)}` : '';
  } else {
    subCard.classList.add('hidden');
  }
}

function renderSubscriptions() {
  document.getElementById('subsSummarySubtitle').textContent =
    `${toFa(appState.subscriptions.length)} اشتراک · ${toFa(appState.servers.length)} سرور`;
  document.getElementById('sortPingChip').classList.toggle('active', sortByPing);
  document.getElementById('onlyFavChip').classList.toggle('active', onlyFavorites);

  const container = document.getElementById('subsContainer');
  container.textContent = '';

  if (appState.subscriptions.length === 0) {
    const empty = document.createElement('div');
    empty.className = 'card onboarding-card';
    empty.innerHTML = '<h3>لیست اشتراک‌ها خالی است</h3><p class="muted">لینک اشتراک یا کانفیگ را کپی کرده و «افزودن از کلیپ‌بورد» را بزنید.</p>';
    container.appendChild(empty);
    return;
  }

  const selectedId = getSelectedServer()?.id;
  const q = searchQuery.trim().toLowerCase();

  for (const sub of appState.subscriptions) {
    const rawServers = appState.servers.filter((s) => s.subscriptionId === sub.id);
    let list = onlyFavorites ? rawServers.filter((s) => s.isFavorite) : rawServers;
    if (q) {
      list = list.filter(
        (s) =>
          (s.name || '').toLowerCase().includes(q) ||
          (s.countryNameFa || '').toLowerCase().includes(q) ||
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

    const card = document.createElement('div');
    card.className = 'card';

    // Header
    const head = document.createElement('div');
    head.className = 'sub-card-head';

    const headRight = document.createElement('div');
    headRight.className = 'sub-head-right';
    const titleBox = document.createElement('div');
    const titleStrong = document.createElement('strong');
    titleStrong.textContent = sub.name;
    titleBox.appendChild(titleStrong);
    if (sub.isStaticIp) {
      const chip = document.createElement('span');
      chip.className = 'chip chip-cyan';
      chip.style.marginInlineStart = '6px';
      chip.textContent = '🔒 IP ثابت';
      titleBox.appendChild(chip);
    }
    const subMeta = document.createElement('div');
    subMeta.className = 'muted small-label';
    subMeta.textContent = `${toFa(rawServers.length)} سرور · آخرین آپدیت: ${formatRelative(sub.lastUpdatedMillis)}`;
    titleBox.appendChild(subMeta);
    headRight.appendChild(titleBox);

    const actions = document.createElement('div');
    actions.className = 'sub-head-actions';

    if (!sub.isStandalone) {
      const refBtn = document.createElement('button');
      refBtn.className = 'btn btn-tonal btn-sm';
      const isRef = refreshingSubIds.has(sub.id);
      refBtn.disabled = isRef;
      refBtn.textContent = isRef ? 'آپدیت...' : 'آپدیت اشتراک';
      refBtn.onclick = () => refreshSubscription(sub.id);
      actions.appendChild(refBtn);
    }

    const renBtn = document.createElement('button');
    renBtn.className = 'btn btn-outline btn-sm';
    renBtn.textContent = 'تغییر نام';
    renBtn.onclick = () => openRenameDialog(sub);
    actions.appendChild(renBtn);

    const staticBtn = document.createElement('button');
    staticBtn.className = 'btn btn-outline btn-sm';
    staticBtn.textContent = sub.isStaticIp ? 'لغو IP ثابت' : 'IP ثابت';
    staticBtn.onclick = async () => {
      const res = await window.sourcApi.setSubscriptionStaticIp(sub.id, !sub.isStaticIp);
      showToast(res.messageFa);
    };
    actions.appendChild(staticBtn);

    if (!sub.isStandalone) {
      const copyBtn = document.createElement('button');
      copyBtn.className = 'btn btn-outline btn-sm';
      copyBtn.textContent = 'کپی لینک';
      copyBtn.onclick = async () => {
        await window.sourcApi.copyText(sub.url);
        showToast('لینک اشتراک کپی شد.');
      };
      actions.appendChild(copyBtn);
    }

    const delBtn = document.createElement('button');
    delBtn.className = 'btn btn-danger btn-sm';
    delBtn.textContent = 'حذف';
    delBtn.onclick = async () => {
      if (confirm(`آیا اشتراک «${sub.name}» و سرورهای آن حذف شود؟`)) {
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
      const vol = document.createElement('div');
      vol.style.fontWeight = '700';
      vol.textContent = formatRemainingVolume(sub.uploadBytes, sub.downloadBytes, sub.totalBytes);
      qBox.appendChild(vol);
      const dInfo = formatRemainingDays(sub.expireTimestampSeconds);
      const dLine = document.createElement('div');
      dLine.className = `days-text${dInfo.expired ? ' expired' : ''}`;
      dLine.textContent =
        sub.expireTimestampSeconds > 0
          ? `${dInfo.text} · انقضا ${formatShamsiDate(sub.expireTimestampSeconds * 1000)}`
          : dInfo.text;
      qBox.appendChild(dLine);
      card.appendChild(qBox);
    }

    const stack = document.createElement('div');
    stack.className = 'servers-stack';
    if (list.length === 0) {
      const noRes = document.createElement('div');
      noRes.className = 'muted small-label';
      noRes.textContent = 'سروری مطابق فیلتر فعلی نیست.';
      stack.appendChild(noRes);
    } else {
      for (const srv of list) {
        const row = document.createElement('div');
        row.className = `server-row${srv.id === selectedId ? ' selected' : ''}`;
        row.onclick = async () => {
          const res = await window.sourcApi.selectServer(srv.id);
          if (res.messageFa) showToast(res.messageFa);
        };

        const flag = document.createElement('div');
        flag.className = 'srv-flag';
        flag.textContent = srv.countryCode && srv.countryCode !== 'UN' ? srv.countryCode : 'GL';

        const main = document.createElement('div');
        main.className = 'srv-main';
        const nm = document.createElement('div');
        nm.className = 'srv-name ellipsis';
        nm.textContent = (srv.id === selectedId ? '✓ ' : '') + srv.name;
        const subRow = document.createElement('div');
        subRow.className = 'srv-sub';
        const cn = document.createElement('span');
        cn.textContent = srv.countryNameFa || '';
        const dot = document.createElement('span');
        dot.textContent = '•';
        const pr = document.createElement('span');
        pr.className = 'proto-txt';
        pr.textContent = `${srv.protocol} · ${srv.securitySummary}`;
        subRow.append(cn, dot, pr);
        main.append(nm, subRow);

        const pingBtn = document.createElement('span');
        pingBtn.className = 'ping-badge';
        pingBtn.title = 'کلیک برای تست پینگ واقعی';
        applyPingBadge(pingBtn, srv.lastPingMs);
        pingBtn.onclick = async (e) => {
          e.stopPropagation();
          pingBtn.textContent = '...';
          await window.sourcApi.testSingleServer(srv.id);
        };

        const favBtn = document.createElement('button');
        favBtn.className = `icon-btn${srv.isFavorite ? ' fav-on' : ''}`;
        favBtn.textContent = srv.isFavorite ? '★' : '☆';
        favBtn.title = 'علاقه‌مندی';
        favBtn.onclick = async (e) => {
          e.stopPropagation();
          await window.sourcApi.toggleFavorite(srv.id);
        };

        row.append(flag, main, pingBtn, favBtn);

        if (sub.isStandalone) {
          const dBtn = document.createElement('button');
          dBtn.className = 'icon-btn';
          dBtn.textContent = '✕';
          dBtn.title = 'حذف کانفیگ';
          dBtn.onclick = async (e) => {
            e.stopPropagation();
            await window.sourcApi.deleteServer(srv.id);
          };
          row.appendChild(dBtn);
        }

        stack.appendChild(row);
      }
    }
    card.appendChild(stack);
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
}

function renderLogs() {
  const pre = document.getElementById('logsPre');
  pre.textContent = logs.length > 0 ? logs.join('\n') : 'لاگی ثبت نشده است.';
  pre.scrollTop = pre.scrollHeight;
}

function renderAll() {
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
  document.getElementById('relaunchAdminBtn').onclick = () => window.sourcApi.relaunchAdminTun();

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
    showToast('در حال به‌روزرسانی همه اشتراک‌ها...');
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
    showToast('لاگ‌ها کپی شدند.');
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
    showToast('تنظیمات DNS ذخیره شد.');
  };
  document.getElementById('settingFragment').onchange = (e) =>
    window.sourcApi.updateSettings({ enableFragment: e.target.checked });
  document.getElementById('settingMux').onchange = (e) =>
    window.sourcApi.updateSettings({ enableMux: e.target.checked });
  document.querySelectorAll('[data-theme-choice]').forEach((btn) => {
    btn.onclick = () => window.sourcApi.updateSettings({ themeMode: btn.dataset.themeChoice });
  });
  document.getElementById('settingLaunchStartup').onchange = (e) =>
    window.sourcApi.updateSettings({ launchOnStartup: e.target.checked });
  document.getElementById('settingMinTray').onchange = (e) =>
    window.sourcApi.updateSettings({ minimizeToTray: e.target.checked });
}

// --- IPC Subscriptions ---
window.sourcApi.onStateUpdated((st) => {
  appState = st;
  renderAll();
});

window.sourcApi.onVpnStatus((st) => {
  vpnStatus = st;
  renderHome();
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

window.sourcApi.onWindowMaximized((isMax) => {
  const sq = document.getElementById('maxIconSquare');
  const rs = document.getElementById('maxIconRestore');
  if (sq && rs) {
    sq.classList.toggle('hidden', isMax);
    rs.classList.toggle('hidden', !isMax);
  }
});

window.sourcApi.onTestAllProgress(({ active, done, total }) => {
  const btn = document.getElementById('testAllBtn');
  btn.textContent = active ? `تست ${toFa(done)} / ${toFa(total)} (لغو)` : 'تست پینگ همه';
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
  document.getElementById('stModeBadge').textContent = res.exitLocationDisplayFa || res.serverLabel || 'تست سرعت';
  const phaseMap = {
    PING: 'در حال اندازه‌گیری پینگ...',
    DOWNLOAD: 'در حال تست سرعت دانلود...',
    UPLOAD: 'در حال تست سرعت آپلود...',
    DONE: 'تست سرعت با موفقیت انجام شد.',
    ERROR: res.errorMessageFa || 'خطا در تست سرعت'
  };
  document.getElementById('stPhaseText').textContent = phaseMap[res.phase] || '';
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
      tip.textContent = `راهنما: ${s.tipFa}`;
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
      `مدت اتصال: ${formatDuration(Date.now() - vpnStatus.connectedSinceMillis)}`;
  }
}, 1000);

// --- Bootstrap ---
(async () => {
  bindEvents();
  const boot = await window.sourcApi.getBootstrap();
  appState = boot.state;
  vpnStatus = boot.vpnStatus;
  directPresets = boot.directPresets || [];
  logs = boot.logs || [];
  isAdmin = Boolean(boot.isAdmin);
  document.getElementById('appVersionLabel').textContent = `v${boot.appVersion}`;
  document.getElementById('xrayVersionLabel').textContent = boot.xrayVersion || 'Xray-core';
  document.getElementById('adminBadge').classList.toggle('hidden', !isAdmin);
  renderAll();
  renderLogs();
})();
