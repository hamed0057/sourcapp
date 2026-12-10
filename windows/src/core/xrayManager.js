'use strict';

const fs = require('fs');
const path = require('path');
const net = require('net');
const http = require('http');
const https = require('https');
const tls = require('tls');
const { spawn, execFile } = require('child_process');
const { EventEmitter } = require('events');
const {
  LOCAL_SOCKS_PORT,
  LOCAL_HTTP_PORT,
  INTERNAL_SOCKS_PORT,
  INTERNAL_HTTP_PORT,
  LOCAL_API_PORT,
  getInternalHttpPort,
  buildWindowsVpnConfig,
  buildProbeConfig
} = require('./xrayConfigBuilder');
const { LanShareRelay } = require('./lanShareRelay');
const { countryByCode } = require('./configParser');
const { toPersianDigits } = require('./jalali');
const windowsProxy = require('./windowsProxy');

const CITY_FA_MAP = {
  frankfurt: 'فرانکفورت',
  'frankfurt am main': 'فرانکفورت',
  falkenstein: 'فالکنشتاین',
  nuremberg: 'نورنبرگ',
  munich: 'مونیخ',
  berlin: 'برلین',
  amsterdam: 'آمستردام',
  helsinki: 'هلسینکی',
  istanbul: 'استانبول',
  london: 'لندن',
  paris: 'پاریس',
  dubai: 'دبی',
  stockholm: 'استکهلم',
  zurich: 'زوریخ',
  geneva: 'ژنو',
  vienna: 'وین',
  warsaw: 'ورشو',
  milan: 'میلان',
  madrid: 'مادرید',
  'new york': 'نیویورک',
  dallas: 'دالاس',
  miami: 'میامی',
  'los angeles': 'لس‌آنجلس',
  toronto: 'تورنتو',
  singapore: 'سنگاپور',
  tokyo: 'توکیو',
  moscow: 'مسکو',
  bucharest: 'بخارست',
  tehran: 'تهران'
};

function findFreePort() {
  return new Promise((resolve, reject) => {
    const srv = net.createServer();
    srv.unref();
    srv.on('error', reject);
    srv.listen(0, '127.0.0.1', () => {
      const { port } = srv.address();
      srv.close(() => resolve(port));
    });
  });
}

function proxyHttpsGet(urlStr, proxyPort, timeoutMs = 6000) {
  return new Promise((resolve, reject) => {
    const u = new URL(urlStr);
    const targetPort = u.port ? parseInt(u.port, 10) : 443;
    const startedAt = Date.now();

    const connectReq = http.request({
      host: '127.0.0.1',
      port: proxyPort,
      method: 'CONNECT',
      path: `${u.hostname}:${targetPort}`,
      timeout: timeoutMs
    });

    connectReq.on('connect', (res, socket) => {
      if (res.statusCode !== 200) {
        socket.destroy();
        return reject(new Error(`CONNECT ${res.statusCode}`));
      }
      const tlsSock = tls.connect({
        socket,
        servername: u.hostname,
        rejectUnauthorized: true
      });
      const req = https.request(
        {
          createConnection: () => tlsSock,
          hostname: u.hostname,
          port: targetPort,
          path: u.pathname + u.search,
          method: 'GET',
          headers: {
            Host: u.host,
            'User-Agent': 'SourcVPN/3.2',
            Connection: 'close'
          },
          timeout: timeoutMs
        },
        (resp) => {
          const chunks = [];
          resp.on('data', (c) => chunks.push(c));
          resp.on('end', () => {
            resolve({
              statusCode: resp.statusCode || 0,
              latencyMs: Math.max(1, Date.now() - startedAt),
              body: Buffer.concat(chunks).toString('utf8')
            });
          });
        }
      );
      req.on('error', reject);
      req.on('timeout', () => req.destroy(new Error('timeout')));
      req.end();
    });

    connectReq.on('error', reject);
    connectReq.on('timeout', () => connectReq.destroy(new Error('connect timeout')));
    connectReq.end();
  });
}

async function resolveExitLocation(viaProxy = true, proxyPort = LOCAL_HTTP_PORT) {
  const endpoints = [
    { url: 'https://ipwho.is/', parse: (j) => (j.success !== false && j.country_code ? { cc: j.country_code, city: j.city || '' } : null) },
    { url: 'https://ipapi.co/json/', parse: (j) => (j.country_code ? { cc: j.country_code, city: j.city || '' } : null) }
  ];

  for (const ep of endpoints) {
    try {
      const resp = viaProxy
        ? await proxyHttpsGet(ep.url, proxyPort, 6000)
        : await new Promise((resolve, reject) => {
            const req = https.get(ep.url, { timeout: 6000, headers: { 'User-Agent': 'SourcVPN/3.2' } }, (r) => {
              const chunks = [];
              r.on('data', (c) => chunks.push(c));
              r.on('end', () => resolve({ statusCode: r.statusCode, body: Buffer.concat(chunks).toString('utf8') }));
            });
            req.on('error', reject);
            req.on('timeout', () => req.destroy(new Error('timeout')));
          });
      if (resp.statusCode >= 200 && resp.statusCode < 300) {
        const json = JSON.parse(resp.body);
        const info = ep.parse(json);
        if (info && info.cc) {
          const c = countryByCode(info.cc);
          const cityRaw = String(info.city || '').trim();
          const cityLower = cityRaw.toLowerCase();
          const cityBase = cityLower.split('/')[0].split(',')[0].trim().replace(/\.+$/, '');
          const cityFa = CITY_FA_MAP[cityLower] || CITY_FA_MAP[cityBase] || cityRaw;
          const displayFa = cityFa ? `${c.nameFa} · ${cityFa}` : c.nameFa;
          const locationKey = cityRaw ? `${c.code}|${cityBase || cityLower}` : c.code;
          return { countryCode: c.code, cityRaw, displayFa, locationKey };
        }
      }
    } catch {
      // try next
    }
  }
  return null;
}

class XrayManager extends EventEmitter {
  constructor(binDir, userDataDir, store, assetDir = binDir) {
    super();
    this.binDir = binDir;
    this.assetDir = assetDir || binDir;
    this.userDataDir = userDataDir;
    this.store = store;
    this.xrayPath = path.join(binDir, 'xray.exe');
    this.runtimeConfigPath = path.join(userDataDir, 'xray_runtime.json');
    this.proc = null;
    this.statsTimer = null;
    this.statsInFlight = false;
    this.autoReconnectTimer = null;
    this.autoReconnectAttempts = 0;
    this.userRequestedStop = false;
    this.lastConnectedServerId = null;
    this.sessionGen = 0;
    this.windowVisible = true;
    this.lastTxBytes = 0;
    this.lastRxBytes = 0;
    this.lastStatsTime = 0;
    this.logs = [];
    this.activeInternalHttpPort = LOCAL_HTTP_PORT;
    this.status = this.makeDisconnectedStatus();
    this.lanRelay = new LanShareRelay();
    this.lanRelay.on('stats', (stats) => this.emit('lan-share-stats', stats));
    this.lanRelay.on('log', (line) => this.appendLog(line));
  }

  getLanShareStats() {
    return this.lanRelay.getStats();
  }

  resetLanShareStats() {
    this.lanRelay.resetStats();
  }

  /**
   * Cleans up any orphaned SourcVPN xray.exe left behind by a previous hard crash or Task Manager kill,
   * ensuring Wintun adapter & local ports 10808/10809 are never blocked.
   */
  cleanupOrphanXray() {
    if (process.platform !== 'win32') return Promise.resolve();
    const targetEsc = this.xrayPath.replace(/'/g, "''");
    const ps = `Get-CimInstance Win32_Process -Filter "Name='xray.exe'" -ErrorAction SilentlyContinue | Where-Object { $_.ExecutablePath -eq '${targetEsc}' } | ForEach-Object { Stop-Process -Id $_.ProcessId -Force -ErrorAction SilentlyContinue }`;
    return new Promise((resolve) => {
      execFile(
        'powershell.exe',
        ['-NoProfile', '-NonInteractive', '-ExecutionPolicy', 'Bypass', '-Command', ps],
        { windowsHide: true, timeout: 4000 },
        () => resolve()
      );
    });
  }

  makeDisconnectedStatus(errorMessageFa = null) {
    return {
      state: errorMessageFa ? 'ERROR' : 'DISCONNECTED',
      activeServerId: null,
      activeServerName: '',
      activeSubscriptionId: null,
      connectionMode: this.store.getState().settings.connectionMode || 'system_proxy',
      isStaticIpLocked: false,
      verifiedLatencyMs: null,
      exitCountryCode: null,
      exitCityRaw: null,
      exitLocationDisplayFa: null,
      exitLocationKey: null,
      expectedPinnedLocationFa: null,
      staticLocationChanged: false,
      downloadSpeedBps: 0,
      uploadSpeedBps: 0,
      sessionDownloadBytes: 0,
      sessionUploadBytes: 0,
      connectedSinceMillis: 0,
      statusDetailFa: errorMessageFa || 'اتصال برقرار نیست',
      errorMessageFa
    };
  }

  appendLog(msg) {
    const now = new Date();
    const hh = String(now.getHours()).padStart(2, '0');
    const mm = String(now.getMinutes()).padStart(2, '0');
    const ss = String(now.getSeconds()).padStart(2, '0');
    const line = `[${hh}:${mm}:${ss}] ${msg}`;
    this.logs.push(line);
    if (this.logs.length > 300) this.logs = this.logs.slice(-300);
    this.emit('log', line);
  }

  clearLogs() {
    this.logs = [];
    this.emit('logs-cleared');
  }

  setWindowVisible(visible) {
    this.windowVisible = Boolean(visible);
  }

  isLocalProxyReady() {
    return (
      this.proc !== null &&
      ['VERIFYING_TRAFFIC', 'CONNECTED_VERIFIED', 'CONNECTED_NO_TRAFFIC'].includes(this.status.state)
    );
  }

  updateStatus(patch) {
    this.status = { ...this.status, ...patch };
    this.emit('status', this.status);
  }

  getXrayVersion() {
    return new Promise((resolve) => {
      execFile(this.xrayPath, ['version'], { windowsHide: true, timeout: 4000 }, (err, stdout) => {
        if (err) return resolve('Xray-core');
        const firstLine = String(stdout || '').split(/\r?\n/)[0] || 'Xray-core';
        const m = /Xray\s+[\d.]+/.exec(firstLine);
        resolve(m ? m[0] : 'Xray-core');
      });
    });
  }

  collectForceProxyHosts() {
    const hosts = new Set();
    for (const sub of this.store.getState().subscriptions) {
      if (!sub.isStandalone && sub.url) {
        try {
          const u = new URL(sub.url);
          if (u.hostname) hosts.add(u.hostname.toLowerCase());
        } catch {
          // ignore
        }
      }
    }
    return Array.from(hosts);
  }

  async connect(serverId, isAutoRetry = false) {
    const gen = ++this.sessionGen;
    this.userRequestedStop = false;
    if (this.autoReconnectTimer) {
      clearTimeout(this.autoReconnectTimer);
      this.autoReconnectTimer = null;
    }
    if (!isAutoRetry) {
      this.autoReconnectAttempts = 0;
    }

    const state = this.store.getState();
    const targetServer =
      state.servers.find((s) => s.id === serverId) ||
      this.store.getSelectedServer();

    if (!targetServer) {
      this.status = this.makeDisconnectedStatus('ابتدا یک اشتراک یا کانفیگ اضافه کنید.');
      this.emit('status', this.status);
      return { ok: false, errorFa: this.status.errorMessageFa };
    }

    if (!fs.existsSync(this.xrayPath)) {
      const msg = 'فایل هسته xray.exe یافت نشد. ممکن است آنتی‌ویروس آن را قرنطینه کرده باشد.';
      this.status = this.makeDisconnectedStatus(msg);
      this.emit('status', this.status);
      return { ok: false, errorFa: msg };
    }

    const mode = state.settings.connectionMode || 'system_proxy';
    if (mode === 'tun') {
      const wintunPath = path.join(this.binDir, 'wintun.dll');
      if (!fs.existsSync(wintunPath)) {
        const msg = 'فایل درایور wintun.dll یافت نشد. برنامه را مجدداً نصب کنید.';
        this.status = this.makeDisconnectedStatus(msg);
        this.emit('status', this.status);
        return { ok: false, errorFa: msg };
      }
      const isAdmin = await windowsProxy.isRunningAsAdmin();
      if (!isAdmin) {
        const msg = 'برای فعال‌سازی حالت TUN (تونل کل سیستم و بازی‌ها)، برنامه باید با دسترسی مدیر (Administrator) اجرا شود.';
        this.appendLog('TUN requires Administrator privilege.');
        this.status = this.makeDisconnectedStatus(msg);
        this.emit('status', this.status);
        return { ok: false, needsAdmin: true, errorFa: msg };
      }
    }

    this.lastConnectedServerId = targetServer.id;
    await this.stopCoreOnly();
    if (mode === 'tun') {
      await this.cleanupOrphanXray();
      await new Promise((r) => setTimeout(r, 250));
    }

    const sub = state.subscriptions.find((s) => s.id === targetServer.subscriptionId) || null;
    const staticLocked = Boolean(sub?.isStaticIp || state.settings.staticIpAutoReconnect);

    this.status = {
      ...this.makeDisconnectedStatus(),
      state: 'CONNECTING',
      activeServerId: targetServer.id,
      activeServerName: targetServer.name,
      activeSubscriptionId: sub?.id || null,
      connectionMode: mode,
      isStaticIpLocked: staticLocked,
      expectedPinnedLocationFa: sub?.pinnedLocationLabelFa || null,
      statusDetailFa: mode === 'tun' ? 'در حال راه‌اندازی تونل TUN و هسته Xray...' : 'در حال راه‌اندازی هسته Xray...'
    };
    this.emit('status', this.status);

    this.appendLog(`Connecting (${mode}) to ${targetServer.name} [${targetServer.protocol} ${targetServer.address}:${targetServer.port}]`);

    try {
      const cfg = buildWindowsVpnConfig(targetServer, state.settings, {
        mode,
        forceProxyHosts: this.collectForceProxyHosts(),
        enableStatsApi: true
      });
      fs.mkdirSync(this.userDataDir, { recursive: true });
      fs.writeFileSync(this.runtimeConfigPath, JSON.stringify(cfg, null, 2), 'utf8');

      const child = spawn(this.xrayPath, ['run', '-c', this.runtimeConfigPath], {
        cwd: this.binDir,
        windowsHide: true,
        env: { ...process.env, XRAY_LOCATION_ASSET: this.assetDir }
      });
      this.proc = child;

      let startupStderr = '';
      child.stdout.on('data', (chunk) => {
        String(chunk)
          .split(/\r?\n/)
          .filter((l) => l && !l.includes('127.0.0.1:10810'))
          .forEach((l) => this.appendLog(`Xray: ${l}`));
      });
      child.stderr.on('data', (chunk) => {
        const txt = String(chunk);
        startupStderr += txt;
        txt
          .split(/\r?\n/)
          .filter((l) => l && !l.includes('127.0.0.1:10810'))
          .forEach((l) => this.appendLog(`Xray[err]: ${l}`));
      });
      child.on('exit', async (code) => {
        if (this.proc === child) {
          this.proc = null;
          this.stopStatsPolling();
          await this.lanRelay.stop();
          this.activeInternalHttpPort = LOCAL_HTTP_PORT;
          await windowsProxy.disableSystemProxy();
          if (gen === this.sessionGen && !this.userRequestedStop && this.status.state !== 'DISCONNECTED') {
            const wasRunningLong = this.status.connectedSinceMillis > 0 && Date.now() - this.status.connectedSinceMillis > 8000;
            if (wasRunningLong && this.autoReconnectAttempts < 3 && this.lastConnectedServerId) {
              this.autoReconnectAttempts++;
              const backoffMs = this.autoReconnectAttempts === 1 ? 2000 : this.autoReconnectAttempts === 2 ? 5000 : 10000;
              this.appendLog(`Xray exited unexpectedly (code ${code}) — auto-recovering attempt ${this.autoReconnectAttempts}/3 in ${backoffMs}ms...`);
              this.updateStatus({
                state: 'CONNECTING',
                statusDetailFa: `قطع ناگهانی؛ در حال بازیابی خودکار اتصال (${toPersianDigits(this.autoReconnectAttempts)}/۳)...`
              });
              this.autoReconnectTimer = setTimeout(() => {
                if (!this.userRequestedStop) {
                  this.connect(this.lastConnectedServerId, true);
                }
              }, backoffMs);
            } else {
              const friendly = this.mapFriendlyError(startupStderr, code);
              this.status = this.makeDisconnectedStatus(friendly);
              this.emit('status', this.status);
            }
          }
        }
      });

      // Wait for internal HTTP port to listen (TUN creation takes slightly longer on Windows)
      const internalHttpPort = getInternalHttpPort(state.settings);
      this.activeInternalHttpPort = internalHttpPort;
      await this.waitForLocalPort(internalHttpPort, mode === 'tun' ? 6000 : 3500, child);
      if (gen !== this.sessionGen || this.proc !== child) return { ok: false };

      if (state.settings.lanProxyShareEnabled) {
        await this.lanRelay.start(LOCAL_HTTP_PORT, INTERNAL_HTTP_PORT, LOCAL_SOCKS_PORT, INTERNAL_SOCKS_PORT);
      } else {
        await this.lanRelay.stop();
      }

      if (mode === 'system_proxy') {
        await windowsProxy.enableSystemProxy(internalHttpPort);
        this.appendLog(`Windows System Proxy enabled -> 127.0.0.1:${internalHttpPort}`);
      } else {
        await windowsProxy.disableSystemProxy();
        this.appendLog('Windows native Wintun TUN interface active.');
      }

      const connectedSince = Date.now();
      this.lastTxBytes = 0;
      this.lastRxBytes = 0;
      this.lastStatsTime = connectedSince;

      this.updateStatus({
        state: 'VERIFYING_TRAFFIC',
        connectedSinceMillis: connectedSince,
        statusDetailFa: 'در حال بررسی عبور واقعی ترافیک و موقعیت سرور...'
      });

      this.startStatsPolling(gen);
      this.verifyTraffic(gen, targetServer, sub, staticLocked, state.settings, internalHttpPort);
      return { ok: true };
    } catch (err) {
      if (gen !== this.sessionGen || this.userRequestedStop) {
        return { ok: false };
      }
      await this.stopCoreOnly();
      const friendly = this.mapFriendlyError(err.message);
      this.status = this.makeDisconnectedStatus(friendly);
      this.emit('status', this.status);
      return { ok: false, errorFa: friendly };
    }
  }

  waitForLocalPort(port, timeoutMs, child) {
    return new Promise((resolve, reject) => {
      const deadline = Date.now() + timeoutMs;
      const attempt = () => {
        if (child.exitCode !== null) {
          return reject(new Error('هسته Xray متوقف شد. تنظیمات کانفیگ را بررسی کنید.'));
        }
        const sock = net.createConnection({ host: '127.0.0.1', port }, () => {
          sock.destroy();
          resolve();
        });
        sock.on('error', () => {
          sock.destroy();
          if (Date.now() > deadline) {
            reject(new Error('پورت داخلی Xray در زمان مجاز آماده نشد.'));
          } else {
            setTimeout(attempt, 120);
          }
        });
      };
      setTimeout(attempt, 150);
    });
  }

  async verifyTraffic(gen, server, sub, staticLocked, settings, proxyPort = LOCAL_HTTP_PORT) {
    const urls = Array.from(
      new Set([settings.testUrl || 'https://www.gstatic.com/generate_204', 'https://cp.cloudflare.com/generate_204'])
    );
    let delayMs = null;
    for (const url of urls) {
      if (gen !== this.sessionGen) return;
      try {
        const res = await proxyHttpsGet(url, proxyPort, 7000);
        if (res.statusCode >= 200 && res.statusCode < 400) {
          delayMs = res.latencyMs;
          break;
        }
      } catch (e) {
        this.appendLog(`Verify probe failed (${url}): ${e.message}`);
      }
    }

    const exitLoc = await resolveExitLocation(true, proxyPort);
    if (gen !== this.sessionGen) return;

    const trafficOk = delayMs !== null || exitLoc !== null;
    if (trafficOk) {
      this.autoReconnectAttempts = 0;
      const finalPing = delayMs || 0;
      if (finalPing > 0) {
        this.store.updateServerPing(server.id, finalPing);
        this.emit('state-changed', this.store.getState());
      }

      let staticChanged = false;
      let expectedLabel = sub?.pinnedLocationLabelFa || null;
      if (staticLocked && sub && exitLoc) {
        if (!sub.pinnedLocationKey) {
          this.store.recordPinnedStaticLocation(sub.id, exitLoc.locationKey, exitLoc.displayFa);
          expectedLabel = exitLoc.displayFa;
        } else if (sub.pinnedLocationKey.toLowerCase() !== exitLoc.locationKey.toLowerCase()) {
          staticChanged = true;
        }
      }

      const modeBadge = this.status.connectionMode === 'tun' ? 'TUN' : 'پروکسی سیستم';
      const detail = staticChanged
        ? 'متصل · هشدار تغییر موقعیت (کشور/شهر)'
        : `متصل (${modeBadge}) · عبور ترافیک تایید شد${finalPing > 0 ? ` (${toPersianDigits(finalPing)} ms)` : ''}`;

      this.appendLog(`Traffic verified! Latency=${finalPing}ms, Location=${exitLoc?.displayFa || 'unknown'}`);
      this.updateStatus({
        state: 'CONNECTED_VERIFIED',
        verifiedLatencyMs: finalPing > 0 ? finalPing : null,
        exitCountryCode: exitLoc?.countryCode || null,
        exitCityRaw: exitLoc?.cityRaw || null,
        exitLocationDisplayFa: exitLoc?.displayFa || null,
        exitLocationKey: exitLoc?.locationKey || null,
        expectedPinnedLocationFa: expectedLabel,
        staticLocationChanged: staticChanged,
        statusDetailFa: detail
      });
    } else {
      this.appendLog('Connected, but traffic verification failed.');
      this.updateStatus({
        state: 'CONNECTED_NO_TRAFFIC',
        statusDetailFa: 'هسته فعال است اما ترافیک از سرور عبور نمی‌کند'
      });
    }
  }

  startStatsPolling(gen) {
    this.stopStatsPolling();
    this.statsInFlight = false;
    this.statsTimer = setInterval(() => {
      if (gen !== this.sessionGen || !this.proc || !this.windowVisible || this.statsInFlight) return;
      this.statsInFlight = true;
      execFile(
        this.xrayPath,
        ['api', 'statsquery', `--server=127.0.0.1:${LOCAL_API_PORT}`, '-pattern', 'outbound>>>proxy>>>traffic'],
        { cwd: this.binDir, windowsHide: true, timeout: 2500 },
        (err, stdout) => {
          this.statsInFlight = false;
          if (err || gen !== this.sessionGen) return;
          try {
            const parsed = JSON.parse(stdout);
            let up = 0;
            let down = 0;
            for (const item of parsed.stat || []) {
              const name = String(item.name || '');
              const val = Number(item.value) || 0;
              if (name.endsWith('uplink')) up = val;
              else if (name.endsWith('downlink')) down = val;
            }
            const now = Date.now();
            const deltaMs = now - this.lastStatsTime;
            const isStaleDelta = deltaMs > 15000;
            const sec = Math.max(0.5, deltaMs / 1000);
            const upSpeed = isStaleDelta ? 0 : Math.max(0, Math.round((up - this.lastTxBytes) / sec));
            const downSpeed = isStaleDelta ? 0 : Math.max(0, Math.round((down - this.lastRxBytes) / sec));
            this.lastTxBytes = up;
            this.lastRxBytes = down;
            this.lastStatsTime = now;
            this.updateStatus({
              uploadSpeedBps: upSpeed,
              downloadSpeedBps: downSpeed,
              sessionUploadBytes: up,
              sessionDownloadBytes: down
            });
          } catch {
            // ignore transient stats parse error
          }
        }
      );
    }, 3000);
  }

  stopStatsPolling() {
    if (this.statsTimer) {
      clearInterval(this.statsTimer);
      this.statsTimer = null;
    }
    this.statsInFlight = false;
  }

  async handleSystemResume() {
    const wasActive =
      !this.userRequestedStop &&
      this.lastConnectedServerId &&
      ['CONNECTED_VERIFIED', 'CONNECTED_NO_TRAFFIC', 'CONNECTING', 'VERIFYING_TRAFFIC'].includes(this.status.state);
    if (!wasActive) return;
    this.appendLog('System resumed from Sleep/Hibernate — re-anchoring active VPN session...');
    await new Promise((r) => setTimeout(r, 2500));
    if (!this.userRequestedStop && this.lastConnectedServerId) {
      await this.connect(this.lastConnectedServerId, true);
    }
  }

  async stopCoreOnly() {
    this.stopStatsPolling();
    await this.lanRelay.stop();
    this.activeInternalHttpPort = LOCAL_HTTP_PORT;
    await windowsProxy.disableSystemProxy();
    if (this.proc) {
      const p = this.proc;
      this.proc = null;
      await new Promise((resolve) => {
        let done = false;
        const finish = () => {
          if (!done) {
            done = true;
            resolve();
          }
        };
        p.once('exit', finish);
        try {
          p.kill();
        } catch {
          finish();
        }
        setTimeout(() => {
          try {
            p.kill('SIGKILL');
          } catch {
            // ignore
          }
          finish();
        }, 1200);
      });
    }
  }

  async disconnect() {
    this.userRequestedStop = true;
    this.sessionGen++;
    if (this.autoReconnectTimer) {
      clearTimeout(this.autoReconnectTimer);
      this.autoReconnectTimer = null;
    }
    this.appendLog('Disconnecting VPN session.');
    await this.stopCoreOnly();
    this.status = this.makeDisconnectedStatus();
    this.emit('status', this.status);
  }

  shutdownSync() {
    this.userRequestedStop = true;
    this.sessionGen++;
    if (this.autoReconnectTimer) {
      clearTimeout(this.autoReconnectTimer);
      this.autoReconnectTimer = null;
    }
    this.stopStatsPolling();
    this.lanRelay.stopSync();
    this.activeInternalHttpPort = LOCAL_HTTP_PORT;
    windowsProxy.disableSystemProxySync();
    if (this.proc) {
      try {
        this.proc.kill();
      } catch {
        // ignore
      }
      this.proc = null;
    }
  }

  /**
   * Real end-to-end latency probe using a temporary isolated Xray instance on a free localhost port.
   */
  async testServerRealDelay(server) {
    const settings = this.store.getState().settings;
    let probePort;
    let tempCfg = null;
    let child = null;
    try {
      probePort = await findFreePort();
      tempCfg = path.join(this.userDataDir, `probe_${probePort}_${Date.now()}.json`);
      const cfg = buildProbeConfig(server, settings, probePort);
      fs.mkdirSync(this.userDataDir, { recursive: true });
      fs.writeFileSync(tempCfg, JSON.stringify(cfg), 'utf8');

      child = spawn(this.xrayPath, ['run', '-c', tempCfg], {
        cwd: this.binDir,
        windowsHide: true,
        env: { ...process.env, XRAY_LOCATION_ASSET: this.assetDir }
      });

      await this.waitForLocalPort(probePort, 2500, child);
      const probeUrl = settings.testUrl || 'https://www.gstatic.com/generate_204';
      try {
        const res = await proxyHttpsGet(probeUrl, probePort, 5000);
        if (res.statusCode >= 200 && res.statusCode < 400) return res.latencyMs;
      } catch {
        const res2 = await proxyHttpsGet('https://cp.cloudflare.com/generate_204', probePort, 5000);
        if (res2.statusCode >= 200 && res2.statusCode < 400) return res2.latencyMs;
      }
      return -1;
    } catch {
      return -1;
    } finally {
      if (child) {
        try {
          child.kill();
        } catch {
          // ignore
        }
      }
      if (tempCfg) {
        try {
          fs.unlinkSync(tempCfg);
        } catch {
          // ignore
        }
      }
    }
  }

  mapFriendlyError(raw, code = null) {
    const m = String(raw || '').toLowerCase();
    if (m.includes('wintun') || m.includes('access is denied') || m.includes('elevation')) {
      return 'برای حالت TUN برنامه باید با دسترسی مدیر (Run as Administrator) اجرا شود.';
    }
    if (m.includes('reality') || m.includes('publickey')) {
      return 'تنظیمات REALITY این کانفیگ ناقص است. اشتراک را آپدیت کنید.';
    }
    if (m.includes('address already in use') || m.includes('only one usage of each socket')) {
      return 'پورت داخلی (10808/10809) توسط برنامه دیگری اشغال شده است.';
    }
    if (m.includes('failed to load config') || m.includes('config')) {
      return 'ساختار این کانفیگ با هسته Xray سازگار نیست.';
    }
    if (raw && raw.trim()) return raw.trim().split(/\r?\n/)[0].slice(0, 180);
    return code ? `هسته Xray با کد خطای ${code} متوقف شد.` : 'خطا در برقراری اتصال VPN.';
  }
}

module.exports = {
  XrayManager,
  resolveExitLocation,
  proxyHttpsGet
};
