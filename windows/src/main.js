'use strict';

const path = require('path');
const {
  app,
  BrowserWindow,
  Tray,
  Menu,
  ipcMain,
  clipboard,
  nativeImage,
  shell,
  screen,
  powerMonitor
} = require('electron');

const { AppStore } = require('./core/store');
const { serializeServerUri } = require('./core/configParser');
const qrcodeGenerator = require('qrcode-generator');
if (qrcodeGenerator.stringToBytesFuncs && qrcodeGenerator.stringToBytesFuncs['UTF-8']) {
  qrcodeGenerator.stringToBytes = qrcodeGenerator.stringToBytesFuncs['UTF-8'];
}
const { XrayManager } = require('./core/xrayManager');
const { LOCAL_HTTP_PORT, LOCAL_SOCKS_PORT } = require('./core/xrayConfigBuilder');
const { SpeedTestRunner } = require('./core/speedTest');
const { runDiagnostics } = require('./core/diagnostics');
const directBypass = require('./core/directBypass');
const windowsProxy = require('./core/windowsProxy');
const updateChecker = require('./core/updateChecker');

let gotLock = app.requestSingleInstanceLock();
if (!gotLock && process.argv.includes('--auto-connect-tun')) {
  // Retry briefly while the previous non-elevated instance releases its lock during UAC relaunch
  try {
    const sab = new SharedArrayBuffer(4);
    const i32 = new Int32Array(sab);
    for (let i = 0; i < 20 && !gotLock; i++) {
      Atomics.wait(i32, 0, 0, 150);
      gotLock = app.requestSingleInstanceLock();
    }
  } catch {
    // fallback if SharedArrayBuffer is unavailable
  }
}
if (!gotLock) {
  app.quit();
  process.exit(0);
}

let mainWindow = null;
let tray = null;
let store = null;
let xrayManager = null;
let speedTestRunner = new SpeedTestRunner();
let isQuitting = false;
let isAdmin = false;
let testingAllAborted = false;
let isTestingAll = false;

function getBinDir() {
  if (app.isPackaged) {
    return path.join(process.resourcesPath, 'bin');
  }
  const archFolder = process.arch === 'ia32' ? 'ia32' : 'x64';
  return path.join(__dirname, '..', 'resources', 'bin', archFolder);
}

function getAssetDir() {
  if (app.isPackaged) {
    return path.join(process.resourcesPath, 'bin');
  }
  return path.join(__dirname, '..', 'resources', 'bin', 'shared');
}

function getAssetsDir() {
  return path.join(__dirname, '..', 'assets');
}

function sendToRenderer(channel, payload) {
  if (mainWindow && !mainWindow.isDestroyed()) {
    mainWindow.webContents.send(channel, payload);
  }
}

function updateTrayMenu() {
  if (!tray) return;
  const status = xrayManager ? xrayManager.status : { state: 'DISCONNECTED' };
  const connected = ['CONNECTED_VERIFIED', 'CONNECTED_NO_TRAFFIC', 'CONNECTING', 'VERIFYING_TRAFFIC'].includes(status.state);
  const settings = store ? store.getState().settings : { connectionMode: 'system_proxy' };
  const mode = settings.connectionMode || 'system_proxy';
  const serverName = status.activeServerName || store?.getSelectedServer()?.name || 'بدون سرور';

  const statusText =
    status.state === 'CONNECTED_VERIFIED'
      ? `متصل · ${serverName}`
      : status.state === 'CONNECTING' || status.state === 'VERIFYING_TRAFFIC'
        ? 'در حال اتصال...'
        : 'قطع';

  tray.setToolTip(`SourcVPN — ${statusText}`);

  const menu = Menu.buildFromTemplate([
    { label: `SourcVPN (${statusText})`, enabled: false },
    { type: 'separator' },
    {
      label: connected ? 'قطع اتصال VPN' : 'اتصال سریع VPN',
      click: () => {
        if (connected) {
          xrayManager.disconnect();
        } else {
          const sel = store.getSelectedServer();
          if (sel) xrayManager.connect(sel.id);
          else showMainWindow();
        }
      }
    },
    { type: 'separator' },
    {
      label: 'حالت اتصال: پروکسی سیستم (System Proxy)',
      type: 'radio',
      checked: mode === 'system_proxy',
      click: async () => {
        store.updateSettings({ connectionMode: 'system_proxy' });
        sendToRenderer('state-updated', store.getState());
        if (connected) await xrayManager.connect(store.getSelectedServer()?.id);
        updateTrayMenu();
      }
    },
    {
      label: 'حالت اتصال: کل سیستم و بازی‌ها (TUN)',
      type: 'radio',
      checked: mode === 'tun',
      click: async () => {
        store.updateSettings({ connectionMode: 'tun' });
        sendToRenderer('state-updated', store.getState());
        if (connected) await xrayManager.connect(store.getSelectedServer()?.id);
        updateTrayMenu();
      }
    },
    { type: 'separator' },
    { label: 'باز کردن برنامه', click: () => showMainWindow() },
    {
      label: 'خروج کامل',
      click: async () => {
        isQuitting = true;
        if (xrayManager) await xrayManager.disconnect();
        app.quit();
      }
    }
  ]);
  tray.setContextMenu(menu);
}

function showMainWindow() {
  if (!mainWindow) return;
  if (mainWindow.isMinimized()) mainWindow.restore();
  mainWindow.show();
  mainWindow.focus();
  if (xrayManager) xrayManager.setWindowVisible(true);
}

function createTray() {
  const iconPath = path.join(getAssetsDir(), 'tray.png');
  const icon = nativeImage.createFromPath(iconPath);
  tray = new Tray(icon);
  tray.on('click', () => {
    if (mainWindow && mainWindow.isVisible()) {
      mainWindow.hide();
      if (xrayManager) xrayManager.setWindowVisible(false);
    } else {
      showMainWindow();
    }
  });
  tray.on('double-click', () => showMainWindow());
  updateTrayMenu();
}

function createWindow() {
  const workArea = screen.getPrimaryDisplay().workAreaSize;
  const initWidth = Math.min(980, Math.max(460, Math.floor(workArea.width * 0.78)));
  const initHeight = Math.min(700, Math.max(540, Math.floor(workArea.height * 0.86)));

  mainWindow = new BrowserWindow({
    width: initWidth,
    height: initHeight,
    minWidth: 400,
    minHeight: 520,
    frame: false,
    title: 'SourcVPN',
    icon: path.join(getAssetsDir(), 'icon.ico'),
    backgroundColor: '#060916',
    autoHideMenuBar: true,
    show: false,
    webPreferences: {
      preload: path.join(__dirname, 'preload.js'),
      contextIsolation: true,
      nodeIntegration: false,
      sandbox: false
    }
  });

  mainWindow.setMenuBarVisibility(false);
  mainWindow.loadFile(path.join(__dirname, '..', 'renderer', 'index.html'));

  mainWindow.once('ready-to-show', () => {
    mainWindow.show();
  });

  mainWindow.on('maximize', () => sendToRenderer('window-maximized', true));
  mainWindow.on('unmaximize', () => sendToRenderer('window-maximized', false));

  mainWindow.on('show', () => {
    if (xrayManager) xrayManager.setWindowVisible(true);
  });

  mainWindow.on('minimize', () => {
    if (xrayManager) xrayManager.setWindowVisible(false);
  });

  mainWindow.on('restore', () => {
    if (xrayManager) xrayManager.setWindowVisible(true);
  });

  mainWindow.on('hide', () => {
    if (xrayManager) xrayManager.setWindowVisible(false);
  });

  mainWindow.on('close', (e) => {
    if (!isQuitting && store?.getState()?.settings?.minimizeToTray !== false) {
      e.preventDefault();
      mainWindow.hide();
      if (xrayManager) xrayManager.setWindowVisible(false);
    }
  });
}

function extractDeepLinkFromArgv(argv) {
  const schemes = ['sourcvpn://', 'v2box://', 'v2rayng://', 'vless://', 'vmess://', 'trojan://', 'ss://', 'hy2://', 'hysteria2://', 'wireguard://', 'wg://', 'socks://', 'socks5://'];
  return (argv || []).find((a) => schemes.some((s) => String(a || '').toLowerCase().startsWith(s))) || null;
}

async function handleDeepLink(uri) {
  if (!uri || !store) return;
  showMainWindow();
  const res = await store.importFromText(uri, null, xrayManager?.isLocalProxyReady() || false);
  sendToRenderer('state-updated', store.getState());
  sendToRenderer('toast', res.messageFa);
}

app.on('second-instance', (_event, argv) => {
  showMainWindow();
  const link = extractDeepLinkFromArgv(argv);
  if (link) handleDeepLink(link);
});

app.whenReady().then(async () => {
  isAdmin = await windowsProxy.isRunningAsAdmin();
  await windowsProxy.cleanupStaleProxyOnStartup();

  const userDataDir = app.getPath('userData');
  store = new AppStore(userDataDir);
  xrayManager = new XrayManager(getBinDir(), userDataDir, store, getAssetDir());
  await xrayManager.cleanupOrphanXray();

  // Recover active VPN connection automatically when laptop wakes from Sleep/Hibernate
  powerMonitor.on('resume', () => {
    if (xrayManager) xrayManager.handleSystemResume();
  });

  xrayManager.on('status', (st) => {
    sendToRenderer('vpn-status', st);
    updateTrayMenu();
  });
  xrayManager.on('log', (line) => sendToRenderer('xray-log', line));
  xrayManager.on('logs-cleared', () => sendToRenderer('xray-logs-cleared'));
  xrayManager.on('state-changed', (st) => sendToRenderer('state-updated', st));
  xrayManager.on('lan-share-stats', (stats) => sendToRenderer('lan-share-stats', stats));

  // Register custom protocol handler cleanly
  if (app.isPackaged) {
    app.setAsDefaultProtocolClient('sourcvpn');
  }

  registerIpcHandlers();
  createWindow();
  createTray();

  // Check if launched via deep link or auto-connect after UAC relaunch for TUN
  const initLink = extractDeepLinkFromArgv(process.argv);
  if (initLink) {
    setTimeout(() => handleDeepLink(initLink), 800);
  }
  const pendingAutoTun = Boolean(store.getState().settings.pendingAutoConnectTun);
  if (pendingAutoTun) {
    store.updateSettings({ pendingAutoConnectTun: false });
  }
  if ((process.argv.includes('--auto-connect-tun') || pendingAutoTun) && isAdmin) {
    setTimeout(() => {
      store.updateSettings({ connectionMode: 'tun' });
      sendToRenderer('state-updated', store.getState());
      const sel = store.getSelectedServer();
      if (sel) xrayManager.connect(sel.id);
    }, 900);
  }

  // Silently check GitHub Releases for newer SourcVPN Windows versions after startup
  setTimeout(async () => {
    try {
      const res = await updateChecker.checkLatestRelease(app.getVersion(), xrayManager.isLocalProxyReady());
      if (res && res.hasUpdate) {
        const ignored = String(store.getState().settings.ignoredUpdateVersion || '').trim();
        if (ignored.toLowerCase() !== String(res.latestVersion || '').toLowerCase()) {
          sendToRenderer('update-available', res);
        }
      }
    } catch {
      // silent background check
    }
  }, 3500);
});

app.on('before-quit', () => {
  isQuitting = true;
  if (xrayManager) xrayManager.shutdownSync();
});

process.on('SIGINT', () => {
  if (xrayManager) xrayManager.shutdownSync();
  process.exit(0);
});

process.on('SIGTERM', () => {
  if (xrayManager) xrayManager.shutdownSync();
  process.exit(0);
});

process.on('exit', () => {
  if (xrayManager) xrayManager.shutdownSync();
});

function registerIpcHandlers() {
  ipcMain.handle('window-minimize', () => {
    if (mainWindow && !mainWindow.isDestroyed()) mainWindow.minimize();
  });

  ipcMain.handle('window-toggle-maximize', () => {
    if (!mainWindow || mainWindow.isDestroyed()) return;
    if (mainWindow.isMaximized()) mainWindow.unmaximize();
    else mainWindow.maximize();
  });

  ipcMain.handle('window-close', () => {
    if (mainWindow && !mainWindow.isDestroyed()) mainWindow.close();
  });

  ipcMain.handle('get-bootstrap', async () => {
    const xrayVersion = await xrayManager.getXrayVersion();
    return {
      appVersion: app.getVersion(),
      xrayVersion,
      isAdmin,
      state: store.getState(),
      vpnStatus: xrayManager.status,
      lanShareStats: xrayManager.getLanShareStats(),
      logs: xrayManager.logs,
      directPresets: directBypass.PRESETS
    };
  });

  ipcMain.handle('connect-vpn', async (_e, serverId) => {
    const state = store.getState();
    const sel = serverId
      ? state.servers.find((s) => s.id === serverId)
      : store.getSelectedServer();
    if (!sel) return { ok: false, errorFa: 'ابتدا یک اشتراک یا کانفیگ اضافه کنید.' };
    const sub = state.subscriptions.find((s) => s.id === sel.subscriptionId);
    const targetId =
      sub && sub.isStaticIp && sub.pinnedServerId && state.servers.some((s) => s.id === sub.pinnedServerId)
        ? sub.pinnedServerId
        : sel.id;
    return xrayManager.connect(targetId);
  });

  ipcMain.handle('disconnect-vpn', async () => {
    await xrayManager.disconnect();
    return { ok: true };
  });

  ipcMain.handle('relaunch-admin-tun', async () => {
    store.updateSettings({ connectionMode: 'tun', pendingAutoConnectTun: true });
    await xrayManager.disconnect();
    // Use PORTABLE_EXECUTABLE_FILE when running Portable build so UAC launches the permanent .exe, never %TEMP%
    const exePath =
      (app.isPackaged && process.env.PORTABLE_EXECUTABLE_FILE) ||
      process.execPath;
    const args = app.isPackaged
      ? ['--auto-connect-tun']
      : [path.join(__dirname, '..'), '--auto-connect-tun'];

    // Release single-instance lock BEFORE elevating so the new admin instance opens immediately without colliding
    app.releaseSingleInstanceLock();
    const res = await windowsProxy.relaunchAsAdmin(exePath, args);
    if (res && res.ok) {
      isQuitting = true;
      setTimeout(() => {
        app.quit();
        setTimeout(() => app.exit(0), 600);
      }, 250);
      return { ok: true };
    }

    // UAC cancelled or failed: stay open cleanly and restore lock
    app.requestSingleInstanceLock();
    store.updateSettings({ pendingAutoConnectTun: false });
    return {
      ok: false,
      messageFa: 'اجرای با دسترسی مدیر لغو شد. برای فعال‌سازی TUN، پنجره تایید ویندوز (UAC) را تایید کنید.'
    };
  });

  ipcMain.handle('import-clipboard', async () => {
    const text = clipboard.readText() || '';
    if (!text.trim()) return { success: false, messageFa: 'کلیپ‌بورد خالی است. ابتدا لینک اشتراک یا کانفیگ را کپی کنید.' };
    const res = await store.importFromText(text, null, xrayManager.isLocalProxyReady());
    sendToRenderer('state-updated', store.getState());
    return res;
  });

  ipcMain.handle('import-text', async (_e, { rawText, customName }) => {
    const res = await store.importFromText(rawText, customName || null, xrayManager.isLocalProxyReady());
    sendToRenderer('state-updated', store.getState());
    return res;
  });

  ipcMain.handle('refresh-subscription', async (_e, subId) => {
    const res = await store.refreshSubscription(subId, null, xrayManager.isLocalProxyReady());
    sendToRenderer('state-updated', store.getState());
    return res;
  });

  ipcMain.handle('refresh-all-subscriptions', async () => {
    const res = await store.refreshAllSubscriptions(xrayManager.isLocalProxyReady());
    sendToRenderer('state-updated', store.getState());
    return res;
  });

  ipcMain.handle('select-server', async (_e, serverId) => {
    const wasActive = ['CONNECTED_VERIFIED', 'CONNECTED_NO_TRAFFIC', 'CONNECTING', 'VERIFYING_TRAFFIC'].includes(
      xrayManager.status.state
    );
    const target = store.selectServer(serverId);
    sendToRenderer('state-updated', store.getState());
    if (target && wasActive) {
      await xrayManager.connect(target.id);
      return { ok: true, messageFa: `در حال اتصال به «${target.name}»...` };
    }
    return { ok: true, messageFa: target ? `سرور «${target.name}» انتخاب شد.` : '' };
  });

  ipcMain.handle('toggle-favorite', async (_e, serverId) => {
    store.toggleFavorite(serverId);
    sendToRenderer('state-updated', store.getState());
    return { ok: true };
  });

  ipcMain.handle('rename-subscription', async (_e, { subId, name }) => {
    store.renameSubscription(subId, name);
    sendToRenderer('state-updated', store.getState());
    return { ok: true, messageFa: 'نام اشتراک ذخیره شد.' };
  });

  ipcMain.handle('set-subscription-static-ip', async (_e, { subId, enabled }) => {
    store.setSubscriptionStaticIp(subId, enabled);
    sendToRenderer('state-updated', store.getState());
    return {
      ok: true,
      messageFa: enabled ? 'حفظ IP ثابت برای این اشتراک فعال شد.' : 'حفظ IP ثابت غیرفعال شد.'
    };
  });

  ipcMain.handle('delete-subscription', async (_e, subId) => {
    if (xrayManager.status.activeSubscriptionId === subId) {
      await xrayManager.disconnect();
    }
    store.deleteSubscription(subId);
    sendToRenderer('state-updated', store.getState());
    return { ok: true, messageFa: 'اشتراک حذف شد.' };
  });

  ipcMain.handle('update-server', async (_e, serverObj) => {
    const updated = store.updateServer(serverObj);
    if (!updated) return { ok: false, messageFa: 'سرور مورد نظر یافت نشد.' };
    sendToRenderer('state-updated', store.getState());
    const wasActive =
      xrayManager.status.activeServerId === updated.id &&
      ['CONNECTED_VERIFIED', 'CONNECTED_NO_TRAFFIC', 'CONNECTING', 'VERIFYING_TRAFFIC'].includes(xrayManager.status.state);
    if (wasActive) {
      await xrayManager.connect(updated.id);
      return { ok: true, messageFa: `تغییرات ذخیره شد؛ در حال اتصال مجدد به «${updated.name}»...` };
    }
    return { ok: true, messageFa: `تغییرات کانفیگ «${updated.name}» ذخیره شد.` };
  });

  ipcMain.handle('get-server-share-qr', async (_e, serverId) => {
    const srv = store.getState().servers.find((s) => s.id === serverId);
    if (!srv) return { ok: false, messageFa: 'سرور مورد نظر یافت نشد.' };
    const uri = serializeServerUri(srv);
    let qrSvg = '';
    try {
      const qr = qrcodeGenerator(0, 'M');
      qr.addData(uri, 'Byte');
      qr.make();
      qrSvg = qr.createSvgTag({ cellSize: 5, margin: 3, scalable: true });
    } catch {
      qrSvg = '';
    }
    return { ok: true, uri, qrSvg, name: srv.name, protocol: srv.protocol };
  });

  ipcMain.handle('get-sub-share-qr', async (_e, subId) => {
    const sub = store.getState().subscriptions.find((s) => s.id === subId);
    if (!sub || sub.isStandalone || !sub.url) {
      return { ok: false, messageFa: 'این اشتراک لینک قابل اشتراک‌گذاری ندارد.' };
    }
    let qrSvg = '';
    try {
      const qr = qrcodeGenerator(0, 'M');
      qr.addData(sub.url, 'Byte');
      qr.make();
      qrSvg = qr.createSvgTag({ cellSize: 5, margin: 3, scalable: true });
    } catch {
      qrSvg = '';
    }
    return { ok: true, uri: sub.url, qrSvg, name: sub.name, protocol: 'SUB' };
  });

  ipcMain.handle('get-lan-share-info', async () => {
    const settings = store.getState().settings || {};
    const ips = windowsProxy.detectLocalLanAddresses();
    return {
      ips,
      httpPort: LOCAL_HTTP_PORT,
      socksPort: LOCAL_SOCKS_PORT,
      isAdmin,
      enabled: Boolean(settings.lanProxyShareEnabled),
      isConnected: xrayManager ? xrayManager.isLocalProxyReady() : false,
      stats: xrayManager ? xrayManager.getLanShareStats() : null
    };
  });

  ipcMain.handle('reset-lan-share-stats', async () => {
    if (xrayManager) xrayManager.resetLanShareStats();
    return { ok: true };
  });

  ipcMain.handle('enable-lan-firewall', async () => {
    const lang = store.getState().settings?.language || 'fa';
    if (!isAdmin) {
      return {
        ok: false,
        needsAdmin: true,
        messageFa:
          lang === 'en'
            ? 'Run SourcVPN as Administrator to add the Windows Firewall rule automatically.'
            : lang === 'ru'
              ? 'Запустите SourcVPN от имени администратора для настройки брандмауэра Windows.'
              : 'برای باز کردن خودکار پورت در فایروال ویندوز، برنامه را با دسترسی مدیر (Run as Administrator) اجرا کنید.'
      };
    }
    const res = await windowsProxy.allowLanProxyFirewallRules(LOCAL_HTTP_PORT, LOCAL_SOCKS_PORT);
    if (res.ok) {
      return {
        ok: true,
        messageFa:
          lang === 'en'
            ? 'Windows Firewall rule added for ports 10809 & 10808 (Private network).'
            : lang === 'ru'
              ? 'Правило брандмауэра Windows добавлено для портов 10809 и 10808 (частная сеть).'
              : 'پورت‌های 10809 و 10808 با موفقیت در فایروال ویندوز (شبکه خصوصی) باز شدند.'
      };
    }
    return {
      ok: false,
      messageFa:
        lang === 'en'
          ? 'Could not configure Windows Firewall rule.'
          : lang === 'ru'
            ? 'Не удалось добавить правило брандмауэра Windows.'
            : 'خطا در ثبت قانون فایروال ویندوز.'
    };
  });

  ipcMain.handle('delete-server', async (_e, serverId) => {
    if (xrayManager.status.activeServerId === serverId) {
      await xrayManager.disconnect();
    }
    store.deleteServer(serverId);
    sendToRenderer('state-updated', store.getState());
    return { ok: true, messageFa: 'سرور حذف شد.' };
  });

  ipcMain.handle('copy-text', async (_e, text) => {
    clipboard.writeText(String(text || ''));
    return { ok: true };
  });

  ipcMain.handle('update-settings', async (_e, patch) => {
    const prevSettings = store.getState().settings;
    const prevMode = prevSettings.connectionMode;
    const prevLanShare = Boolean(prevSettings.lanProxyShareEnabled);
    const updated = store.updateSettings(patch);
    if (Object.prototype.hasOwnProperty.call(patch, 'launchOnStartup') && app.isPackaged) {
      try {
        app.setLoginItemSettings({ openAtLogin: Boolean(updated.launchOnStartup) });
      } catch {
        // ignore
      }
    }
    sendToRenderer('state-updated', store.getState());
    updateTrayMenu();
    const wasActive = ['CONNECTED_VERIFIED', 'CONNECTED_NO_TRAFFIC'].includes(xrayManager.status.state);
    const modeChanged = patch.connectionMode && patch.connectionMode !== prevMode;
    const lanShareChanged =
      Object.prototype.hasOwnProperty.call(patch, 'lanProxyShareEnabled') &&
      Boolean(updated.lanProxyShareEnabled) !== prevLanShare;
    if ((modeChanged || lanShareChanged) && wasActive) {
      const sel = store.getSelectedServer();
      if (sel) {
        return xrayManager.connect(sel.id);
      }
    }
    return { ok: true, settings: updated };
  });

  ipcMain.handle('add-custom-direct-domain', async (_e, rawDomain) => {
    const norm = directBypass.normalizeDomainInput(rawDomain);
    if (!norm) return { ok: false, messageFa: 'دامنه واردشده معتبر نیست (مثلاً bank.ir یا example.com).' };
    const current = store.getState().settings.customDirectDomains || [];
    if (current.includes(norm)) return { ok: false, messageFa: 'این دامنه از قبل در لیست وجود دارد.' };
    store.updateSettings({ customDirectDomains: [norm, ...current] });
    sendToRenderer('state-updated', store.getState());
    return { ok: true, messageFa: `دامنه ${norm} اضافه شد.` };
  });

  ipcMain.handle('remove-custom-direct-domain', async (_e, domain) => {
    const current = store.getState().settings.customDirectDomains || [];
    store.updateSettings({ customDirectDomains: current.filter((d) => d !== domain) });
    sendToRenderer('state-updated', store.getState());
    return { ok: true };
  });

  ipcMain.handle('toggle-direct-preset', async (_e, { presetId, enabled }) => {
    const disabled = new Set(store.getState().settings.disabledDirectPresetIds || []);
    if (enabled) disabled.delete(presetId);
    else disabled.add(presetId);
    store.updateSettings({ disabledDirectPresetIds: Array.from(disabled) });
    sendToRenderer('state-updated', store.getState());
    return { ok: true };
  });

  ipcMain.handle('test-single-server', async (_e, serverId) => {
    const srv = store.getState().servers.find((s) => s.id === serverId);
    if (!srv) return { ok: false, pingMs: -1 };
    const ms = await xrayManager.testServerRealDelay(srv);
    store.updateServerPing(srv.id, ms);
    sendToRenderer('state-updated', store.getState());
    return { ok: true, pingMs: ms };
  });

  ipcMain.handle('test-all-servers', async () => {
    if (isTestingAll) {
      testingAllAborted = true;
      return { ok: true, cancelled: true };
    }
    const servers = [...store.getState().servers];
    if (servers.length === 0) return { ok: false, messageFa: 'سروری برای تست وجود ندارد.' };
    isTestingAll = true;
    testingAllAborted = false;
    let done = 0;
    const total = servers.length;
    const results = {};
    const concurrency = 4;
    let cursor = 0;

    sendToRenderer('test-all-progress', { active: true, done: 0, total });

    const workers = Array.from({ length: Math.min(concurrency, total) }, async () => {
      while (!testingAllAborted) {
        const idx = cursor++;
        if (idx >= servers.length) break;
        const srv = servers[idx];
        const ms = await xrayManager.testServerRealDelay(srv);
        results[srv.id] = ms;
        done++;
        sendToRenderer('test-all-progress', { active: true, done, total });
        if (done % 3 === 0 || done === total) {
          store.updateServerPingsBatch(results);
          sendToRenderer('state-updated', store.getState());
        }
      }
    });

    await Promise.all(workers);
    store.updateServerPingsBatch(results);
    sendToRenderer('state-updated', store.getState());
    isTestingAll = false;
    sendToRenderer('test-all-progress', { active: false, done, total });
    const okCount = Object.values(results).filter((v) => v > 0).length;
    return {
      ok: true,
      messageFa: `تست پایان یافت: ${okCount} از ${total} سرور پاسخ دادند.`
    };
  });

  ipcMain.handle('start-speed-test', async () => {
    speedTestRunner.cancel();
    speedTestRunner = new SpeedTestRunner();
    const viaVpn = xrayManager.isLocalProxyReady();
    const label = xrayManager.status.activeServerName || store.getSelectedServer()?.name || '';
    const lang = store.getState().settings?.language || 'fa';
    speedTestRunner.run(viaVpn, label, (res) => sendToRenderer('speed-test-update', res), lang);
    return { ok: true };
  });

  ipcMain.handle('stop-speed-test', async () => {
    speedTestRunner.cancel();
    return { ok: true };
  });

  ipcMain.handle('run-diagnostics', async () => {
    runDiagnostics(xrayManager, store, (report) => sendToRenderer('diagnostics-update', report));
    return { ok: true };
  });

  ipcMain.handle('accept-static-location', async () => {
    const st = xrayManager.status;
    if (st.activeSubscriptionId && st.exitLocationKey && st.exitLocationDisplayFa) {
      store.recordPinnedStaticLocation(st.activeSubscriptionId, st.exitLocationKey, st.exitLocationDisplayFa);
      xrayManager.updateStatus({
        staticLocationChanged: false,
        expectedPinnedLocationFa: st.exitLocationDisplayFa
      });
      sendToRenderer('state-updated', store.getState());
      return { ok: true, messageFa: `موقعیت ثابت جدید (${st.exitLocationDisplayFa}) ذخیره شد.` };
    }
    return { ok: false };
  });

  ipcMain.handle('clear-logs', async () => {
    xrayManager.clearLogs();
    return { ok: true };
  });

  ipcMain.handle('check-for-updates', async (_e, manual = false) => {
    const res = await updateChecker.checkLatestRelease(app.getVersion(), xrayManager.isLocalProxyReady());
    if (res && res.hasUpdate) {
      const ignored = String(store.getState().settings.ignoredUpdateVersion || '').trim();
      if (manual || ignored.toLowerCase() !== String(res.latestVersion || '').toLowerCase()) {
        sendToRenderer('update-available', res);
      }
      return { ok: true, hasUpdate: true, ...res };
    }
    if (res && res.error) {
      return { ok: false, hasUpdate: false, messageFa: 'بررسی نسخه جدید ناموفق بود. اتصال اینترنت را بررسی کنید.' };
    }
    return {
      ok: true,
      hasUpdate: false,
      messageFa: `شما در حال استفاده از آخرین نسخه SourcVPN (v${app.getVersion()}) هستید.`
    };
  });

  ipcMain.handle('open-external', async (_e, url) => {
    if (typeof url === 'string' && /^https:\/\//i.test(url)) {
      await shell.openExternal(url);
    }
    return { ok: true };
  });
}
