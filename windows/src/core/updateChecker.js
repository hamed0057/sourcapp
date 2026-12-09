'use strict';

const http = require('http');
const https = require('https');
const tls = require('tls');
const { LOCAL_HTTP_PORT } = require('./xrayConfigBuilder');

const LATEST_API_URL = 'https://api.github.com/repos/hamed0057/sourcapp/releases/latest';
const FALLBACK_URL = 'https://github.com/hamed0057/sourcapp/releases/latest';

function parseSemver(raw) {
  const clean = String(raw || '').trim().replace(/^v/i, '').split('-')[0];
  const parts = clean.split('.');
  return [
    parseInt(parts[0], 10) || 0,
    parseInt(parts[1], 10) || 0,
    parseInt(parts[2], 10) || 0
  ];
}

function isNewerVersion(remoteTag, currentVersion) {
  const r = parseSemver(remoteTag);
  const c = parseSemver(currentVersion);
  for (let i = 0; i < 3; i++) {
    if (r[i] !== c[i]) return r[i] > c[i];
  }
  return false;
}

function httpsGetDirect(urlStr, userAgent, timeoutMs = 8000) {
  return new Promise((resolve, reject) => {
    const req = https.get(
      urlStr,
      {
        timeout: timeoutMs,
        headers: {
          Accept: 'application/vnd.github+json',
          'User-Agent': userAgent
        }
      },
      (res) => {
        const chunks = [];
        res.on('data', (c) => chunks.push(c));
        res.on('end', () => {
          resolve({ statusCode: res.statusCode || 0, body: Buffer.concat(chunks).toString('utf8') });
        });
      }
    );
    req.on('error', reject);
    req.on('timeout', () => req.destroy(new Error('timeout')));
  });
}

function httpsGetViaProxy(urlStr, userAgent, proxyPort = LOCAL_HTTP_PORT, timeoutMs = 8000) {
  return new Promise((resolve, reject) => {
    const u = new URL(urlStr);
    const port = u.port ? parseInt(u.port, 10) : 443;
    const connectReq = http.request({
      host: '127.0.0.1',
      port: proxyPort,
      method: 'CONNECT',
      path: `${u.hostname}:${port}`,
      timeout: timeoutMs
    });
    connectReq.on('connect', (res, socket) => {
      if (res.statusCode !== 200) {
        socket.destroy();
        return reject(new Error(`CONNECT ${res.statusCode}`));
      }
      const tlsSock = tls.connect({ socket, servername: u.hostname, rejectUnauthorized: true });
      const req = https.request(
        {
          createConnection: () => tlsSock,
          hostname: u.hostname,
          port,
          path: u.pathname + u.search,
          method: 'GET',
          headers: {
            Host: u.host,
            Accept: 'application/vnd.github+json',
            'User-Agent': userAgent,
            Connection: 'close'
          },
          timeout: timeoutMs
        },
        (resp) => {
          const chunks = [];
          resp.on('data', (c) => chunks.push(c));
          resp.on('end', () => {
            resolve({ statusCode: resp.statusCode || 0, body: Buffer.concat(chunks).toString('utf8') });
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

async function checkLatestRelease(currentVersion, useLocalProxy = false) {
  const ua = `SourcVPN-Windows/${currentVersion}`;
  const attempts = useLocalProxy
    ? [() => httpsGetViaProxy(LATEST_API_URL, ua), () => httpsGetDirect(LATEST_API_URL, ua)]
    : [() => httpsGetDirect(LATEST_API_URL, ua)];

  for (const fn of attempts) {
    try {
      const resp = await fn();
      if (resp.statusCode < 200 || resp.statusCode >= 300 || !resp.body) continue;
      const json = JSON.parse(resp.body);
      const tag = String(json.tag_name || '').trim();
      if (!tag) continue;
      const latestVersion = tag.replace(/^v/i, '');
      if (!isNewerVersion(latestVersion, currentVersion)) {
        return { hasUpdate: false, currentVersion, latestVersion };
      }
      const rawUrl = String(json.html_url || '').trim();
      const releaseUrl = rawUrl.startsWith('https://github.com/hamed0057/sourcapp') ? rawUrl : FALLBACK_URL;
      return {
        hasUpdate: true,
        currentVersion,
        latestVersion,
        title: String(json.name || '').trim() || `نسخه جدید SourcVPN v${latestVersion}`,
        releaseUrl
      };
    } catch {
      // try next transport
    }
  }
  return { hasUpdate: false, currentVersion, error: true };
}

module.exports = {
  isNewerVersion,
  checkLatestRelease
};
