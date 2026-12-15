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

// Prevent D3D11/DirectComposition black-screen issues on Intel UHD GPUs, Windows 11 24H2-26H2, RDP & VMs
app.disableHardwareAcceleration();
app.commandLine.appendSwitch('disable-gpu-compositing');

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
let testingTargetSubId = null;
let activeBatchPingPromise = null;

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

function trWin(fa, en, ru) {
  const lang = store ? store.getState()?.settings?.language || 'fa' : 'fa';
  if (lang === 'en') return en;
  if (lang === 'ru') return ru;
  return fa;
}

function updateTrayMenu() {
  if (!tray) return;
  const status = xrayManager ? xrayManager.status : { state: 'DISCONNECTED' };
  const connected = ['CONNECTED_VERIFIED', 'CONNECTED_NO_TRAFFIC', 'CONNECTING', 'VERIFYING_TRAFFIC'].includes(status.state);
  const settings = store ? store.getState().settings : { connectionMode: 'system_proxy' };
  const mode = settings.connectionMode || 'system_proxy';
  const serverName =
    status.activeServerName ||
    store?.getSelectedServer()?.name ||
    trWin('بدون سرور', 'No server', 'Нет сервера');

  const statusText =
    status.state === 'CONNECTED_VERIFIED'
      ? `${trWin('متصل', 'Connected', 'Подключено')} · ${serverName}`
      : status.state === 'CONNECTING' || status.state === 'VERIFYING_TRAFFIC'
        ? trWin('در حال اتصال...', 'Connecting...', 'Подключение...')
        : trWin('قطع', 'Disconnected', 'Отключено');

  tray.setToolTip(`SourcVPN — ${statusText}`);

  const menu = Menu.buildFromTemplate([
    { label: `SourcVPN (${statusText})`, enabled: false },
    { type: 'separator' },
    {
      label: connected
        ? trWin('قطع اتصال VPN', 'Disconnect VPN', 'Отключить VPN')
        : trWin('اتصال سریع VPN', 'Quick Connect VPN', 'Быстрое подключение VPN'),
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
      label: trWin('حالت اتصال: پروکسی سیستم (System Proxy)', 'Mode: System Proxy', 'Режим: Системный прокси'),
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
      label: trWin('حالت اتصال: کل سیستم و بازی‌ها (TUN)', 'Mode: Full System & Games (TUN)', 'Режим: Вся система и игры (TUN)'),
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
    { label: trWin('باز کردن برنامه', 'Open SourcVPN', 'Открыть SourcVPN'), click: () => showMainWindow() },
    {
      label: trWin('خروج کامل', 'Quit Completely', 'Выйти полностью'),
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
  const indexHtmlPath = path.join(__dirname, '..', 'renderer', 'index.html');
  mainWindow.loadFile(indexHtmlPath);

  let hasShownInitial = false;
  const revealInitialWindow = () => {
    if (hasShownInitial || !mainWindow || mainWindow.isDestroyed()) return;
    hasShownInitial = true;
    mainWindow.show();
  };
  mainWindow.once('ready-to-show', revealInitialWindow);
  setTimeout(revealInitialWindow, 2500);

  mainWindow.webContents.on('render-process-gone', (_event, details) => {
    if (!isQuitting && details.reason !== 'clean-exit' && mainWindow && !mainWindow.isDestroyed()) {
      setTimeout(() => {
        if (mainWindow && !mainWindow.isDestroyed()) {
          mainWindow.loadFile(indexHtmlPath);
        }
      }, 400);
    }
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
    if (!sel) {
      return {
        ok: false,
        errorFa: trWin(
          'ابتدا یک اشتراک یا کانفیگ اضافه کنید.',
          'Please add a subscription or config first.',
          'Сначала добавьте подписку или конфиг.'
        )
      };
    }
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
      messageFa: trWin(
        'اجرای با دسترسی مدیر لغو شد. برای فعال‌سازی TUN، پنجره تایید ویندوز (UAC) را تایید کنید.',
        'Administrator relaunch cancelled. Approve the Windows UAC prompt to enable TUN.',
        'Запуск от имени администратора отменён. Подтвердите запрос UAC для режима TUN.'
      )
    };
  });

  ipcMain.handle('import-clipboard', async () => {
    const text = clipboard.readText() || '';
    if (!text.trim()) {
      return {
        success: false,
        messageFa: trWin(
          'کلیپ‌بورد خالی است. ابتدا لینک اشتراک یا کانفیگ را کپی کنید.',
          'Clipboard is empty. Copy a subscription or config link first.',
          'Буфер обмена пуст. Сначала скопируйте ссылку подписки или конфига.'
        )
      };
    }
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
      return {
        ok: true,
        messageFa: trWin(`در حال اتصال به «${target.name}»...`, `Connecting to "${target.name}"...`, `Подключение к «${target.name}»...`)
      };
    }
    return {
      ok: true,
      messageFa: target
        ? trWin(`سرور «${target.name}» انتخاب شد.`, `Selected server "${target.name}".`, `Выбран сервер «${target.name}».`)
        : ''
    };
  });

  ipcMain.handle('toggle-favorite', async (_e, serverId) => {
    store.toggleFavorite(serverId);
    sendToRenderer('state-updated', store.getState());
    return { ok: true };
  });

  ipcMain.handle('rename-subscription', async (_e, { subId, name }) => {
    store.renameSubscription(subId, name);
    sendToRenderer('state-updated', store.getState());
    return { ok: true, messageFa: trWin('نام اشتراک ذخیره شد.', 'Subscription renamed.', 'Название подписки сохранено.') };
  });

  ipcMain.handle('set-subscription-static-ip', async (_e, { subId, enabled }) => {
    store.setSubscriptionStaticIp(subId, enabled);
    sendToRenderer('state-updated', store.getState());
    return {
      ok: true,
      messageFa: enabled
        ? trWin('حفظ IP ثابت برای این اشتراک فعال شد.', 'Static IP lock enabled.', 'Защита статичного IP включена.')
        : trWin('حفظ IP ثابت غیرفعال شد.', 'Static IP lock disabled.', 'Защита статичного IP отключена.')
    };
  });

  ipcMain.handle('delete-subscription', async (_e, subId) => {
    if (xrayManager.status.activeSubscriptionId === subId) {
      await xrayManager.disconnect();
    }
    store.deleteSubscription(subId);
    sendToRenderer('state-updated', store.getState());
    return { ok: true, messageFa: trWin('اشتراک حذف شد.', 'Subscription deleted.', 'Подписка удалена.') };
  });

  ipcMain.handle('update-server', async (_e, serverObj) => {
    const updated = store.updateServer(serverObj);
    if (!updated) return { ok: false, messageFa: trWin('سرور مورد نظر یافت نشد.', 'Server not found.', 'Сервер не найден.') };
    sendToRenderer('state-updated', store.getState());
    const wasActive =
      xrayManager.status.activeServerId === updated.id &&
      ['CONNECTED_VERIFIED', 'CONNECTED_NO_TRAFFIC', 'CONNECTING', 'VERIFYING_TRAFFIC'].includes(xrayManager.status.state);
    if (wasActive) {
      await xrayManager.connect(updated.id);
      return {
        ok: true,
        messageFa: trWin(
          `تغییرات ذخیره شد؛ در حال اتصال مجدد به «${updated.name}»...`,
          `Saved; reconnecting to "${updated.name}"...`,
          `Сохранено; переподключение к «${updated.name}»...`
        )
      };
    }
    return {
      ok: true,
      messageFa: trWin(`تغییرات کانفیگ «${updated.name}» ذخیره شد.`, `Config "${updated.name}" saved.`, `Конфиг «${updated.name}» сохранён.`)
    };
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
    return { ok: true, messageFa: trWin('سرور حذف شد.', 'Server deleted.', 'Сервер удалён.') };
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
    if (!norm) {
      return {
        ok: false,
        messageFa: trWin('دامنه واردشده معتبر نیست (مثلاً bank.ir یا example.com).', 'Invalid domain (e.g. bank.ir or example.com).', 'Некорректный домен (напр. example.com).')
      };
    }
    const current = store.getState().settings.customDirectDomains || [];
    if (current.includes(norm)) {
      return {
        ok: false,
        messageFa: trWin('این دامنه از قبل در لیست وجود دارد.', 'This domain is already in the list.', 'Этот домен уже добавлен.')
      };
    }
    store.updateSettings({ customDirectDomains: [norm, ...current] });
    sendToRenderer('state-updated', store.getState());
    return {
      ok: true,
      messageFa: trWin(`دامنه ${norm} اضافه شد.`, `Added domain ${norm}.`, `Домен ${norm} добавлен.`)
    };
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

  async function runBatchPing(servers, targetSubId = null, subLabel = '') {
    if (isTestingAll && testingTargetSubId === targetSubId) {
      testingAllAborted = true;
      return { ok: true, cancelled: true };
    }
    if (isTestingAll && activeBatchPingPromise) {
      testingAllAborted = true;
      try {
        await activeBatchPingPromise;
      } catch {
        // ignore previous batch cancellation
      }
    }
    if (!servers || servers.length === 0) {
      return {
        ok: false,
        messageFa: targetSubId
          ? trWin('سروری در این گروه برای تست وجود ندارد.', 'No servers in this group to test.', 'В этой группе нет серверов для проверки.')
          : trWin('سروری برای تست وجود ندارد.', 'No servers to test.', 'Нет серверов для проверки.')
      };
    }

    isTestingAll = true;
    testingTargetSubId = targetSubId;
    testingAllAborted = false;
    let done = 0;
    const total = servers.length;
    const results = {};
    const concurrency = 4;
    const flushEvery = targetSubId ? 2 : 3;
    let cursor = 0;

    sendToRenderer('test-all-progress', { active: true, done: 0, total, subId: targetSubId });

    const runPromise = (async () => {
      const workers = Array.from({ length: Math.min(concurrency, total) }, async () => {
        while (!testingAllAborted) {
          const idx = cursor++;
          if (idx >= servers.length) break;
          const srv = servers[idx];
          const ms = await xrayManager.testServerRealDelay(srv);
          results[srv.id] = ms;
          done++;
          sendToRenderer('test-all-progress', { active: true, done, total, subId: targetSubId });
          if (done % flushEvery === 0 || done === total) {
            store.updateServerPingsBatch(results);
            sendToRenderer('state-updated', store.getState());
          }
        }
      });
      await Promise.all(workers);
      store.updateServerPingsBatch(results);
      sendToRenderer('state-updated', store.getState());
      const wasAborted = testingAllAborted;
      isTestingAll = false;
      testingTargetSubId = null;
      sendToRenderer('test-all-progress', { active: false, done, total, subId: targetSubId });
      return wasAborted;
    })();

    activeBatchPingPromise = runPromise;
    const wasAborted = await runPromise;
    if (activeBatchPingPromise === runPromise) {
      activeBatchPingPromise = null;
    }
    if (wasAborted) {
      return { ok: true, cancelled: true };
    }
    const okCount = Object.values(results).filter((v) => v > 0).length;
    if (targetSubId && subLabel) {
      return {
        ok: true,
        messageFa: trWin(
          `تست پینگ «${subLabel}» پایان یافت: ${okCount} از ${total} سرور پاسخ دادند.`,
          `Ping complete (${subLabel}): ${okCount} of ${total} servers responded.`,
          `Пинг завершён (${subLabel}): ответили ${okCount} из ${total} серверов.`
        )
      };
    }
    return {
      ok: true,
      messageFa: trWin(
        `تست پایان یافت: ${okCount} از ${total} سرور پاسخ دادند.`,
        `Test complete: ${okCount} of ${total} servers responded.`,
        `Тест завершён: ответили ${okCount} из ${total} серверов.`
      )
    };
  }

  ipcMain.handle('test-all-servers', async () => {
    const servers = [...store.getState().servers];
    return runBatchPing(servers, null, '');
  });

  ipcMain.handle('test-subscription-servers', async (_e, subId) => {
    const st = store.getState();
    const sub = st.subscriptions.find((s) => s.id === subId);
    const servers = st.servers.filter((s) => s.subscriptionId === subId);
    const label = sub
      ? sub.isStandalone
        ? trWin('کانفیگ‌های تکی', 'Single Configs', 'Одиночные конфиги')
        : sub.name
      : '';
    return runBatchPing(servers, subId, label);
  });

  ipcMain.handle('start-speed-test', async () => {
    speedTestRunner.cancel();
    speedTestRunner = new SpeedTestRunner();
    const viaVpn = xrayManager.isLocalProxyReady();
    const label = xrayManager.status.activeServerName || store.getSelectedServer()?.name || '';
    const lang = store.getState().settings?.language || 'fa';
    const proxyPort = xrayManager.activeInternalHttpPort || LOCAL_HTTP_PORT;
    speedTestRunner.run(viaVpn, label, (res) => sendToRenderer('speed-test-update', res), lang, proxyPort);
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
      return {
        ok: true,
        messageFa: trWin(
          `موقعیت ثابت جدید (${st.exitLocationDisplayFa}) ذخیره شد.`,
          'New static location saved.',
          'Новая статичная локация сохранена.'
        )
      };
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
      return {
        ok: false,
        hasUpdate: false,
        messageFa: trWin(
          'بررسی نسخه جدید ناموفق بود. اتصال اینترنت را بررسی کنید.',
          'Update check failed. Please check your internet connection.',
          'Не удалось проверить обновления. Проверьте подключение.'
        )
      };
    }
    return {
      ok: true,
      hasUpdate: false,
      messageFa: trWin(
        `شما در حال استفاده از آخرین نسخه SourcVPN (v${app.getVersion()}) هستید.`,
        `You are already on the latest SourcVPN (v${app.getVersion()}).`,
        `У вас установлена последняя версия SourcVPN (v${app.getVersion()}).`
      )
    };
  });

  ipcMain.handle('open-external', async (_e, url) => {
    if (typeof url === 'string' && /^https:\/\//i.test(url)) {
      await shell.openExternal(url);
    }
    return { ok: true };
  });
}
