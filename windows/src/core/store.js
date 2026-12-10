'use strict';

const fs = require('fs');
const path = require('path');
const http = require('http');
const https = require('https');
const tls = require('tls');
const crypto = require('crypto');
const {
  STANDALONE_SUB_ID,
  detectCountry,
  buildSecuritySummary,
  serializeServerUri,
  normalizeSubscriptionUrl,
  parseImportInput,
  parseSubscriptionBody,
  parseSubscriptionHeaders,
  sanitizeHeaderTitle,
  looksLikeUrlOrDomain,
  nextCleanSubscriptionName
} = require('./configParser');
const { LOCAL_HTTP_PORT } = require('./xrayConfigBuilder');

const DEFAULT_SETTINGS = {
  connectionMode: 'system_proxy', // 'system_proxy' | 'tun'
  autoUpdateEnabled: true,
  autoUpdateIntervalHours: 12,
  bypassIranDomains: true,
  bypassLan: true,
  primaryDns: '1.1.1.1',
  secondaryDns: '8.8.8.8',
  themeMode: 'dark', // 'dark' | 'light'
  enableMux: false,
  enableFragment: false,
  staticIpAutoReconnect: false,
  lanProxyShareEnabled: false,
  language: 'fa', // 'fa' | 'en' | 'ru'
  launchOnStartup: false,
  minimizeToTray: true,
  testUrl: 'https://www.gstatic.com/generate_204',
  disabledDirectPresetIds: [],
  customDirectDomains: [],
  dismissedQuotaAlertKeys: [],
  ignoredUpdateVersion: ''
};

class AppStore {
  constructor(userDataDir) {
    this.userDataDir = userDataDir;
    this.stateFile = path.join(userDataDir, 'sourcvpn_state.json');
    this.tempFile = path.join(userDataDir, 'sourcvpn_state.json.tmp');
    this.state = this.load();
  }

  load() {
    try {
      if (!fs.existsSync(this.stateFile)) {
        return { subscriptions: [], servers: [], selectedServerId: null, settings: { ...DEFAULT_SETTINGS } };
      }
      const parsed = JSON.parse(fs.readFileSync(this.stateFile, 'utf8'));
      const settings = {
        ...DEFAULT_SETTINGS,
        ...(parsed.settings || {}),
        disabledDirectPresetIds: Array.isArray(parsed.settings?.disabledDirectPresetIds)
          ? parsed.settings.disabledDirectPresetIds
          : [],
        customDirectDomains: Array.isArray(parsed.settings?.customDirectDomains)
          ? parsed.settings.customDirectDomains
          : [],
        dismissedQuotaAlertKeys: Array.isArray(parsed.settings?.dismissedQuotaAlertKeys)
          ? parsed.settings.dismissedQuotaAlertKeys
          : [],
        ignoredUpdateVersion: String(parsed.settings?.ignoredUpdateVersion || ''),
        lanProxyShareEnabled: Boolean(parsed.settings?.lanProxyShareEnabled),
        language: ['fa', 'en', 'ru'].includes(parsed.settings?.language) ? parsed.settings.language : 'fa'
      };
      return {
        subscriptions: Array.isArray(parsed.subscriptions) ? parsed.subscriptions : [],
        servers: Array.isArray(parsed.servers) ? parsed.servers : [],
        selectedServerId: parsed.selectedServerId || null,
        settings
      };
    } catch {
      return { subscriptions: [], servers: [], selectedServerId: null, settings: { ...DEFAULT_SETTINGS } };
    }
  }

  save() {
    try {
      fs.mkdirSync(this.userDataDir, { recursive: true });
      const json = JSON.stringify(this.state, null, 2);
      fs.writeFileSync(this.tempFile, json, 'utf8');
      fs.renameSync(this.tempFile, this.stateFile);
    } catch {
      try {
        fs.writeFileSync(this.stateFile, JSON.stringify(this.state, null, 2), 'utf8');
      } catch {
        // ignore
      }
    }
  }

  getState() {
    return this.state;
  }

  getSelectedServer() {
    return (
      this.state.servers.find((s) => s.id === this.state.selectedServerId) ||
      this.state.servers[0] ||
      null
    );
  }

  getSelectedSubscription() {
    const srv = this.getSelectedServer();
    if (!srv) return null;
    return this.state.subscriptions.find((sub) => sub.id === srv.subscriptionId) || null;
  }

  updateSettings(patch) {
    this.state.settings = { ...this.state.settings, ...patch };
    this.save();
    return this.state.settings;
  }

  selectServer(serverId) {
    const target = this.state.servers.find((s) => s.id === serverId);
    if (!target) return null;
    this.state.selectedServerId = target.id;
    for (const sub of this.state.subscriptions) {
      if (sub.id === target.subscriptionId && sub.isStaticIp) {
        const changed = sub.pinnedServerId && sub.pinnedServerId !== serverId;
        sub.pinnedServerId = serverId;
        if (changed) {
          sub.pinnedLocationKey = null;
          sub.pinnedLocationLabelFa = null;
        }
      }
    }
    this.save();
    return target;
  }

  toggleFavorite(serverId) {
    const srv = this.state.servers.find((s) => s.id === serverId);
    if (srv) {
      srv.isFavorite = !srv.isFavorite;
      this.save();
    }
  }

  updateServerPing(serverId, pingMs) {
    const srv = this.state.servers.find((s) => s.id === serverId);
    if (srv) {
      srv.lastPingMs = pingMs;
      this.save();
    }
  }

  updateServerPingsBatch(mapObj) {
    let touched = false;
    for (const srv of this.state.servers) {
      if (Object.prototype.hasOwnProperty.call(mapObj, srv.id)) {
        srv.lastPingMs = mapObj[srv.id];
        touched = true;
      }
    }
    if (touched) this.save();
  }

  renameSubscription(subId, newName) {
    const clean = String(newName || '').trim();
    if (!clean) return;
    const sub = this.state.subscriptions.find((s) => s.id === subId);
    if (sub) {
      sub.name = clean;
      sub.isCustomName = true;
      this.save();
    }
  }

  setSubscriptionStaticIp(subId, enabled) {
    const sub = this.state.subscriptions.find((s) => s.id === subId);
    if (!sub) return;
    const subServers = this.state.servers.filter((s) => s.subscriptionId === subId);
    const preferredPin =
      (this.state.selectedServerId && subServers.some((s) => s.id === this.state.selectedServerId)
        ? this.state.selectedServerId
        : subServers[0]?.id) || null;
    sub.isStaticIp = Boolean(enabled);
    sub.pinnedServerId = enabled ? (sub.pinnedServerId || preferredPin) : null;
    if (!enabled) {
      sub.pinnedLocationKey = null;
      sub.pinnedLocationLabelFa = null;
    }
    this.save();
  }

  recordPinnedStaticLocation(subId, locKey, locLabelFa) {
    const sub = this.state.subscriptions.find((s) => s.id === subId);
    if (sub && sub.isStaticIp) {
      sub.pinnedLocationKey = locKey;
      sub.pinnedLocationLabelFa = locLabelFa;
      this.save();
    }
  }

  deleteSubscription(subId) {
    this.state.subscriptions = this.state.subscriptions.filter((s) => s.id !== subId);
    this.state.servers = this.state.servers.filter((s) => s.subscriptionId !== subId);
    if (!this.state.servers.some((s) => s.id === this.state.selectedServerId)) {
      this.state.selectedServerId = this.state.servers[0]?.id || null;
    }
    this.save();
  }

  updateServer(edited) {
    if (!edited || !edited.id) return null;
    const idx = this.state.servers.findIndex((s) => s.id === edited.id);
    if (idx < 0) return null;
    const prev = this.state.servers[idx];
    const cleanAddr = String(edited.address ?? prev.address ?? '').trim();
    const cleanPort = Math.min(65535, Math.max(1, parseInt(edited.port, 10) || prev.port || 443));
    const cleanName = String(edited.name ?? prev.name ?? '').trim() || `${cleanAddr}:${cleanPort}`;
    const cleanNet = String(edited.network ?? prev.network ?? 'tcp').trim().toLowerCase() || 'tcp';
    const cleanSec = String(edited.security ?? prev.security ?? 'none').trim().toLowerCase() || 'none';
    const cleanHeader = String(edited.headerType ?? prev.headerType ?? 'none').trim().toLowerCase() || 'none';
    const c = detectCountry(cleanName, cleanAddr);

    let summary = buildSecuritySummary(cleanNet, cleanSec, cleanHeader);
    if (prev.protocol === 'Hysteria2') {
      summary = String(edited.hysteriaObfsType || '').toLowerCase() === 'salamander' ? 'QUIC · Salamander' : 'QUIC · TLS';
    } else if (prev.protocol === 'WireGuard') {
      summary = 'UDP · WG';
    } else if (prev.protocol === 'SOCKS5') {
      summary = 'SOCKS5';
    } else if (prev.protocol === 'HTTP') {
      summary = cleanSec === 'tls' ? 'HTTPS' : 'HTTP';
    } else if (prev.protocol === 'Xray JSON') {
      summary = prev.securitySummary || 'JSON';
    }

    const updated = {
      ...prev,
      ...edited,
      id: prev.id,
      subscriptionId: prev.subscriptionId,
      protocol: prev.protocol,
      name: cleanName,
      address: cleanAddr,
      port: cleanPort,
      network: cleanNet,
      security: cleanSec,
      headerType: cleanHeader,
      countryCode: c.code,
      countryNameFa: c.nameFa,
      flagEmoji: c.flag,
      securitySummary: summary,
      lastPingMs: null
    };
    updated.rawUri = serializeServerUri(updated);
    this.state.servers[idx] = updated;
    this.save();
    return updated;
  }

  deleteServer(serverId) {
    this.state.servers = this.state.servers.filter((s) => s.id !== serverId);
    if (this.state.selectedServerId === serverId) {
      this.state.selectedServerId = this.state.servers[0]?.id || null;
    }
    this.save();
  }

  async importFromText(rawText, customNameOverride = null, useLocalProxy = false) {
    const parsed = parseImportInput(rawText);
    if (parsed.type === 'invalid') {
      return { success: false, messageFa: parsed.reasonFa };
    }
    if (parsed.type === 'configs') {
      return this.importDirectConfigs(parsed.configs);
    }
    return this.addOrUpdateSubscriptionUrl(
      parsed.url,
      customNameOverride || parsed.suggestedName || null,
      useLocalProxy
    );
  }

  importDirectConfigs(incoming) {
    let added = 0;
    let updated = 0;
    let firstId = null;

    let standalone = this.state.subscriptions.find((s) => s.id === STANDALONE_SUB_ID);
    if (!standalone) {
      standalone = {
        id: STANDALONE_SUB_ID,
        name: 'کانفیگ‌های تکی',
        isCustomName: true,
        url: '',
        isStandalone: true,
        uploadBytes: 0,
        downloadBytes: 0,
        totalBytes: 0,
        hasQuotaInfo: false,
        expireTimestampSeconds: 0,
        lastUpdatedMillis: Date.now(),
        updateIntervalHours: 12,
        isStaticIp: false,
        pinnedServerId: null,
        lastError: null
      };
      this.state.subscriptions.push(standalone);
    } else {
      standalone.lastUpdatedMillis = Date.now();
    }

    for (const cfg of incoming) {
      if (!firstId) firstId = cfg.id;
      const idx = this.state.servers.findIndex((s) => s.id === cfg.id);
      if (idx >= 0) {
        const prev = this.state.servers[idx];
        this.state.servers[idx] = { ...cfg, isFavorite: prev.isFavorite, lastPingMs: prev.lastPingMs };
        updated++;
      } else {
        this.state.servers.push(cfg);
        added++;
      }
    }

    if (!this.state.selectedServerId && firstId) {
      this.state.selectedServerId = firstId;
    }
    this.save();

    const msg =
      added > 0 && updated > 0
        ? `${added} کانفیگ جدید اضافه و ${updated} کانفیگ به‌روزرسانی شد.`
        : added > 0
          ? `${added} کانفیگ با موفقیت اضافه شد.`
          : `${updated} کانفیگ موجود به‌روزرسانی شد.`;
    return { success: true, messageFa: msg };
  }

  async addOrUpdateSubscriptionUrl(rawUrl, customName = null, useLocalProxy = false) {
    const normalized = normalizeSubscriptionUrl(rawUrl);
    const existing = this.state.subscriptions.find(
      (s) => !s.isStandalone && normalizeSubscriptionUrl(s.url).toLowerCase() === normalized.toLowerCase()
    );
    if (existing) {
      return this.refreshSubscription(existing.id, customName, useLocalProxy, true);
    }

    const newSubId = `sub_${crypto.randomBytes(4).toString('hex')}`;
    const fetched = await fetchRemoteSubscription(normalized, newSubId, useLocalProxy);
    if (!fetched.ok) {
      return { success: false, messageFa: fetched.errorFa };
    }

    const safeHeaderTitle = sanitizeHeaderTitle(fetched.headers.title, normalized);
    const usedNames = new Set(this.state.subscriptions.map((s) => s.name));
    const resolvedName =
      (customName && customName.trim()) || safeHeaderTitle || nextCleanSubscriptionName(usedNames);

    const newGroup = {
      id: newSubId,
      name: resolvedName,
      isCustomName: Boolean(customName && customName.trim()),
      url: normalized,
      isStandalone: false,
      uploadBytes: fetched.headers.uploadBytes,
      downloadBytes: fetched.headers.downloadBytes,
      totalBytes: fetched.headers.totalBytes,
      hasQuotaInfo: fetched.headers.hasQuotaInfo,
      expireTimestampSeconds: fetched.headers.expireTimestampSeconds,
      lastUpdatedMillis: Date.now(),
      updateIntervalHours: fetched.headers.updateIntervalHours || this.state.settings.autoUpdateIntervalHours,
      isStaticIp: false, // Default OFF until user explicitly enables it
      pinnedServerId: null,
      pinnedLocationKey: null,
      pinnedLocationLabelFa: null,
      lastError: null
    };

    this.state.subscriptions.unshift(newGroup);
    this.state.servers.push(...fetched.servers);
    if (!this.state.selectedServerId && fetched.servers[0]) {
      this.state.selectedServerId = fetched.servers[0].id;
    }
    this.save();
    return {
      success: true,
      messageFa: `اشتراک «${resolvedName}» با ${fetched.servers.length} سرور اضافه شد.`
    };
  }

  async refreshSubscription(subId, customNameOverride = null, useLocalProxy = false, wasDuplicate = false) {
    const sub = this.state.subscriptions.find((s) => s.id === subId);
    if (!sub) return { success: false, messageFa: 'اشتراک مورد نظر پیدا نشد.' };
    if (sub.isStandalone || !sub.url) return { success: false, messageFa: 'این گروه لینک اشتراک ندارد.' };

    const fetched = await fetchRemoteSubscription(sub.url, sub.id, useLocalProxy);
    if (!fetched.ok) {
      sub.lastError = fetched.errorFa;
      this.save();
      return { success: false, messageFa: `${fetched.errorFa} (سرورهای قبلی حفظ شدند)` };
    }

    const prevMap = new Map(
      this.state.servers.filter((s) => s.subscriptionId === subId).map((s) => [s.id, s])
    );
    const merged = fetched.servers.map((srv) => {
      const old = prevMap.get(srv.id);
      return old ? { ...srv, isFavorite: old.isFavorite, lastPingMs: old.lastPingMs } : srv;
    });

    const safeHeaderTitle = sanitizeHeaderTitle(fetched.headers.title, sub.url);
    const otherNames = new Set(this.state.subscriptions.filter((s) => s.id !== subId).map((s) => s.name));
    const existingClean = !sub.isCustomName && looksLikeUrlOrDomain(sub.name, sub.url) ? null : sub.name;
    const resolvedName =
      (customNameOverride && customNameOverride.trim()) ||
      (sub.isCustomName ? sub.name : null) ||
      safeHeaderTitle ||
      existingClean ||
      nextCleanSubscriptionName(otherNames);

    sub.name = resolvedName;
    if (customNameOverride && customNameOverride.trim()) sub.isCustomName = true;
    if (fetched.headers.hasQuotaInfo) {
      sub.uploadBytes = fetched.headers.uploadBytes;
      sub.downloadBytes = fetched.headers.downloadBytes;
      sub.totalBytes = fetched.headers.totalBytes;
      sub.hasQuotaInfo = true;
      sub.expireTimestampSeconds = fetched.headers.expireTimestampSeconds;
    }
    sub.lastUpdatedMillis = Date.now();
    if (fetched.headers.updateIntervalHours) sub.updateIntervalHours = fetched.headers.updateIntervalHours;
    sub.lastError = null;

    const others = this.state.servers.filter((s) => s.subscriptionId !== subId);
    this.state.servers = [...others, ...merged];
    if (!this.state.servers.some((s) => s.id === this.state.selectedServerId)) {
      if (!sub.isStaticIp) {
        this.state.selectedServerId = merged[0]?.id || this.state.servers[0]?.id || null;
      }
    }
    this.save();

    const prefix = wasDuplicate ? 'اشتراک تکراری شناسایی و به‌روز شد' : `اشتراک «${resolvedName}» به‌روزرسانی شد`;
    return { success: true, messageFa: `${prefix} (${merged.length} سرور).` };
  }

  async refreshAllSubscriptions(useLocalProxy = false) {
    const remotes = this.state.subscriptions.filter((s) => !s.isStandalone && s.url);
    if (remotes.length === 0) {
      return { success: false, messageFa: 'اشتراک آنلاینی برای به‌روزرسانی وجود ندارد.' };
    }
    let ok = 0;
    let fail = 0;
    for (const s of remotes) {
      const r = await this.refreshSubscription(s.id, null, useLocalProxy);
      if (r.success) ok++;
      else fail++;
    }
    return fail === 0
      ? { success: true, messageFa: `همه ${ok} اشتراک با موفقیت به‌روزرسانی شدند.` }
      : { success: ok > 0, messageFa: `${ok} اشتراک به‌روز شد و ${fail} اشتراک خطا داشت (سرورهای قبلی حفظ شدند).` };
  }
}

function httpGetRaw(targetUrl, useLocalProxy = false, redirectsLeft = 4) {
  return new Promise((resolve, reject) => {
    const u = new URL(targetUrl);
    const isHttps = u.protocol === 'https:';
    const headers = {
      'User-Agent': 'SourcVPN/3.1 (Windows; v2rayNG compatible)',
      Accept: '*/*',
      Host: u.host
    };

    const handleResponse = (res) => {
      if (res.statusCode >= 300 && res.statusCode < 400 && res.headers.location && redirectsLeft > 0) {
        res.resume();
        const nextUrl = new URL(res.headers.location, targetUrl).toString();
        httpGetRaw(nextUrl, useLocalProxy, redirectsLeft - 1).then(resolve).catch(reject);
        return;
      }
      const chunks = [];
      res.on('data', (c) => chunks.push(c));
      res.on('end', () => {
        resolve({
          statusCode: res.statusCode || 0,
          headers: res.headers || {},
          body: Buffer.concat(chunks).toString('utf8')
        });
      });
    };

    if (useLocalProxy) {
      if (isHttps) {
        const port = u.port ? parseInt(u.port, 10) : 443;
        const connectReq = http.request({
          host: '127.0.0.1',
          port: LOCAL_HTTP_PORT,
          method: 'CONNECT',
          path: `${u.hostname}:${port}`,
          timeout: 12000
        });
        connectReq.on('connect', (res, socket) => {
          if (res.statusCode !== 200) {
            socket.destroy();
            return reject(new Error(`Proxy CONNECT failed (${res.statusCode})`));
          }
          const tlsSocket = tls.connect({
            socket,
            servername: u.hostname,
            rejectUnauthorized: false
          });
          const req = https.request(
            {
              createConnection: () => tlsSocket,
              hostname: u.hostname,
              port,
              path: u.pathname + u.search,
              method: 'GET',
              headers,
              timeout: 15000
            },
            handleResponse
          );
          req.on('error', reject);
          req.on('timeout', () => {
            req.destroy(new Error('Request timeout'));
          });
          req.end();
        });
        connectReq.on('error', reject);
        connectReq.on('timeout', () => connectReq.destroy(new Error('Proxy connect timeout')));
        connectReq.end();
      } else {
        const req = http.request(
          {
            host: '127.0.0.1',
            port: LOCAL_HTTP_PORT,
            path: targetUrl,
            method: 'GET',
            headers,
            timeout: 15000
          },
          handleResponse
        );
        req.on('error', reject);
        req.on('timeout', () => req.destroy(new Error('Request timeout')));
        req.end();
      }
      return;
    }

    const mod = isHttps ? https : http;
    const req = mod.request(
      targetUrl,
      {
        method: 'GET',
        headers,
        timeout: 15000,
        rejectUnauthorized: false
      },
      handleResponse
    );
    req.on('error', reject);
    req.on('timeout', () => req.destroy(new Error('Request timeout')));
    req.end();
  });
}

async function fetchRemoteSubscription(url, subId, useLocalProxy = false) {
  let resp = null;
  try {
    if (useLocalProxy) {
      try {
        resp = await httpGetRaw(url, true);
      } catch {
        resp = await httpGetRaw(url, false);
      }
    } else {
      resp = await httpGetRaw(url, false);
    }
  } catch (e) {
    return {
      ok: false,
      errorFa: `خطا در ارتباط با لینک اشتراک: ${e.message || 'عدم دسترسی'}`
    };
  }

  if (resp.statusCode < 200 || resp.statusCode >= 300) {
    return { ok: false, errorFa: `پاسخ نامعتبر از سرور اشتراک (کد ${resp.statusCode})` };
  }

  const parsedHeaders = parseSubscriptionHeaders(resp.headers);
  const servers = parseSubscriptionBody(resp.body, subId);
  if (servers.length === 0) {
    return { ok: false, errorFa: 'کانفیگ معتبری در پاسخ لینک اشتراک یافت نشد.' };
  }

  return { ok: true, headers: parsedHeaders, servers };
}

module.exports = {
  DEFAULT_SETTINGS,
  AppStore,
  httpGetRaw
};
