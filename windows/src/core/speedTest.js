'use strict';

const http = require('http');
const https = require('https');
const tls = require('tls');
const { LOCAL_HTTP_PORT } = require('./xrayConfigBuilder');
const { resolveExitLocation } = require('./xrayManager');

class SpeedTestRunner {
  constructor() {
    this.cancelled = false;
    this.activeReq = null;
  }

  cancel() {
    this.cancelled = true;
    if (this.activeReq) {
      try {
        this.activeReq.destroy();
      } catch {
        // ignore
      }
      this.activeReq = null;
    }
  }

  createTunnelSocket(hostname, port, viaVpn) {
    return new Promise((resolve, reject) => {
      if (!viaVpn) {
        const sock = tls.connect({ host: hostname, port, servername: hostname, timeout: 10000 });
        sock.once('secureConnect', () => resolve(sock));
        sock.once('error', reject);
        return;
      }
      const creq = http.request({
        host: '127.0.0.1',
        port: LOCAL_HTTP_PORT,
        method: 'CONNECT',
        path: `${hostname}:${port}`,
        timeout: 10000
      });
      this.activeReq = creq;
      creq.on('connect', (res, sock) => {
        if (res.statusCode !== 200) {
          sock.destroy();
          return reject(new Error(`Proxy CONNECT ${res.statusCode}`));
        }
        const tlsSock = tls.connect({ socket: sock, servername: hostname });
        resolve(tlsSock);
      });
      creq.on('error', reject);
      creq.on('timeout', () => creq.destroy(new Error('Proxy timeout')));
      creq.end();
    });
  }

  async run(viaVpn, serverLabel, onUpdate) {
    this.cancelled = false;
    let state = {
      phase: 'PING',
      viaVpn,
      serverLabel: viaVpn ? serverLabel : 'اینترنت مستقیم ویندوز',
      pingMs: null,
      jitterMs: null,
      downloadMbps: 0,
      uploadMbps: 0,
      currentGaugeMbps: 0,
      progress: 0.05,
      exitLocationDisplayFa: '',
      errorMessageFa: null
    };
    onUpdate(state);

    try {
      const loc = await resolveExitLocation(viaVpn, LOCAL_HTTP_PORT);
      if (this.cancelled) return;
      state = { ...state, exitLocationDisplayFa: loc?.displayFa || '' };
      onUpdate(state);

      // 1. Ping (5 samples)
      const pings = [];
      for (let i = 1; i <= 5; i++) {
        if (this.cancelled) return;
        const start = Date.now();
        try {
          const sock = await this.createTunnelSocket('speed.cloudflare.com', 443, viaVpn);
          await new Promise((resolve, reject) => {
            const req = https.request(
              {
                createConnection: () => sock,
                hostname: 'speed.cloudflare.com',
                path: `/__down?bytes=0&r=${Date.now()}_${i}`,
                method: 'GET',
                headers: { Host: 'speed.cloudflare.com', 'Cache-Control': 'no-cache' },
                timeout: 8000
              },
              (res) => {
                res.resume();
                res.on('end', () => {
                  if (res.statusCode >= 200 && res.statusCode < 400) {
                    pings.push(Math.max(1, Date.now() - start));
                  }
                  resolve();
                });
              }
            );
            this.activeReq = req;
            req.on('error', reject);
            req.on('timeout', () => req.destroy(new Error('timeout')));
            req.end();
          });
        } catch {
          // continue remaining samples
        }
        const best = pings.length ? Math.min(...pings) : null;
        let jitter = 0;
        if (pings.length >= 2) {
          let sum = 0;
          for (let j = 1; j < pings.length; j++) sum += Math.abs(pings[j] - pings[j - 1]);
          jitter = Math.round(sum / (pings.length - 1));
        }
        state = { ...state, pingMs: best, jitterMs: jitter, progress: 0.05 + (i / 5) * 0.15 };
        onUpdate(state);
      }

      if (pings.length === 0) {
        onUpdate({
          ...state,
          phase: 'ERROR',
          errorMessageFa: viaVpn
            ? 'عدم پاسخ از سرور تست سرعت از طریق VPN. بخش عیب‌یابی را بررسی کنید.'
            : 'اتصال به سرور تست سرعت ناموفق بود.'
        });
        return;
      }

      // 2. Download (10 MB / max 8s)
      state = { ...state, phase: 'DOWNLOAD', currentGaugeMbps: 0, progress: 0.22 };
      onUpdate(state);
      const downMbps = await this.measureDownload(viaVpn, (mbps, frac) => {
        state = { ...state, downloadMbps: mbps, currentGaugeMbps: mbps, progress: 0.22 + frac * 0.43 };
        onUpdate(state);
      });
      if (this.cancelled) return;

      // 3. Upload (3 MB)
      state = { ...state, downloadMbps: downMbps, phase: 'UPLOAD', currentGaugeMbps: 0, progress: 0.66 };
      onUpdate(state);
      const upMbps = await this.measureUpload(viaVpn, (mbps, frac) => {
        state = { ...state, uploadMbps: mbps, currentGaugeMbps: mbps, progress: 0.66 + frac * 0.32 };
        onUpdate(state);
      });
      if (this.cancelled) return;

      onUpdate({
        ...state,
        phase: 'DONE',
        downloadMbps: downMbps,
        uploadMbps: upMbps,
        currentGaugeMbps: downMbps,
        progress: 1
      });
    } catch (e) {
      if (!this.cancelled) {
        onUpdate({
          ...state,
          phase: 'ERROR',
          errorMessageFa: `تست سرعت متوقف شد: ${e.message || 'خطای شبکه'}`
        });
      }
    } finally {
      this.activeReq = null;
    }
  }

  async measureDownload(viaVpn, onTick) {
    const targetBytes = 10_000_000;
    const maxMs = 8000;
    const sock = await this.createTunnelSocket('speed.cloudflare.com', 443, viaVpn);
    const start = Date.now();
    let total = 0;
    let lastEmit = start;

    await new Promise((resolve, reject) => {
      const req = https.request(
        {
          createConnection: () => sock,
          hostname: 'speed.cloudflare.com',
          path: `/__down?bytes=${targetBytes}&r=${Date.now()}`,
          method: 'GET',
          headers: { Host: 'speed.cloudflare.com', 'Cache-Control': 'no-cache' },
          timeout: 18000
        },
        (res) => {
          res.on('data', (chunk) => {
            total += chunk.length;
            const now = Date.now();
            const elapsed = now - start;
            if (now - lastEmit > 180 && elapsed > 120) {
              const mbps = (total * 8) / (elapsed / 1000) / 1_000_000;
              const frac = Math.min(1, Math.max(total / targetBytes, elapsed / maxMs));
              onTick(mbps, frac);
              lastEmit = now;
            }
            if (elapsed >= maxMs || this.cancelled) {
              res.destroy();
              resolve();
            }
          });
          res.on('end', resolve);
          res.on('error', () => resolve());
        }
      );
      this.activeReq = req;
      req.on('error', (err) => (total > 0 ? resolve() : reject(err)));
      req.on('timeout', () => {
        req.destroy();
        resolve();
      });
      req.end();
    });

    const sec = Math.max(0.1, (Date.now() - start) / 1000);
    const finalMbps = (total * 8) / sec / 1_000_000;
    onTick(finalMbps, 1);
    return finalMbps;
  }

  async measureUpload(viaVpn, onTick) {
    const payloadSize = 3_000_000;
    const chunk = Buffer.alloc(32 * 1024, 0x5a);
    const sock = await this.createTunnelSocket('speed.cloudflare.com', 443, viaVpn);
    const start = Date.now();
    let sent = 0;
    let lastEmit = start;

    await new Promise((resolve, reject) => {
      const req = https.request(
        {
          createConnection: () => sock,
          hostname: 'speed.cloudflare.com',
          path: '/__up',
          method: 'POST',
          headers: {
            Host: 'speed.cloudflare.com',
            'Content-Type': 'application/octet-stream',
            'Content-Length': payloadSize
          },
          timeout: 20000
        },
        (res) => {
          res.resume();
          res.on('end', resolve);
        }
      );
      this.activeReq = req;
      req.on('error', (err) => (sent > 0 ? resolve() : reject(err)));
      req.on('timeout', () => {
        req.destroy();
        resolve();
      });

      const writeMore = () => {
        while (sent < payloadSize && !this.cancelled) {
          const left = payloadSize - sent;
          const slice = left >= chunk.length ? chunk : chunk.subarray(0, left);
          const ok = req.write(slice);
          sent += slice.length;
          const now = Date.now();
          const sec = (now - start) / 1000;
          if (now - lastEmit > 180 && sec > 0.12) {
            onTick((sent * 8) / sec / 1_000_000, Math.min(1, sent / payloadSize));
            lastEmit = now;
          }
          if (!ok) {
            req.once('drain', writeMore);
            return;
          }
        }
        req.end();
      };
      writeMore();
    });

    const sec = Math.max(0.1, (Date.now() - start) / 1000);
    const finalMbps = (sent * 8) / sec / 1_000_000;
    onTick(finalMbps, 1);
    return finalMbps;
  }
}

module.exports = { SpeedTestRunner };
