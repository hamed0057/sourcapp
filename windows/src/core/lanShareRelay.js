'use strict';

const net = require('net');
const { EventEmitter } = require('events');

const SOCKET_IDLE_TIMEOUT_MS = 300000;
const RECENT_ACTIVITY_WINDOW_MS = 15000;

function normalizeIp(raw) {
  let clean = String(raw || '').trim();
  const zoneIdx = clean.indexOf('%');
  if (zoneIdx >= 0) clean = clean.slice(0, zoneIdx);
  if (clean.toLowerCase().startsWith('::ffff:')) {
    clean = clean.slice(7);
  }
  return clean;
}

function isLoopbackIp(ip) {
  const clean = normalizeIp(ip).toLowerCase();
  return clean === '127.0.0.1' || clean === '::1' || clean === '0:0:0:0:0:0:0:1' || clean === 'localhost';
}

/**
 * Pure Node.js metered TCP proxy relay for Windows LAN / Hotspot VPN Sharing.
 *
 * When LAN Sharing is enabled:
 * - Xray listens strictly on internal loopback ports 127.0.0.1:10828 (SOCKS5) & 127.0.0.1:10829 (HTTP).
 * - Host Windows System Proxy & native TUN traffic bypass the relay completely (zero overhead).
 * - This relay binds 0.0.0.0:10808 -> 127.0.0.1:10828 and 0.0.0.0:10809 -> 127.0.0.1:10829,
 *   forwarding loopback clients transparently while measuring exact per-LAN-client download/upload
 *   bytes, protocol, active connections, and live speed.
 */
class LanShareRelay extends EventEmitter {
  constructor() {
    super();
    this.running = false;
    this.httpServer = null;
    this.socksServer = null;
    this.boundHttpPort = -1;
    this.boundSocksPort = -1;
    this.activeSockets = new Set();
    this.clients = new Map();
    this.statsTimer = null;
    this.lastSnapshotTime = 0;
  }

  async start(listenHttpPort, targetHttpPort, listenSocksPort, targetSocksPort, options = {}) {
    await this.stop();
    const meterLoopbackForTest = Boolean(options.meterLoopbackForTest);

    const startServer = (listenPort, targetPort, isSocks) =>
      new Promise((resolve, reject) => {
        const srv = net.createServer({ allowHalfOpen: true }, (clientSock) => {
          this._handleConnection(clientSock, targetPort, isSocks, meterLoopbackForTest);
        });
        srv.once('error', reject);
        srv.listen({ host: '0.0.0.0', port: listenPort }, () => {
          srv.removeListener('error', reject);
          srv.on('error', (err) => this.emit('log', `LAN Share server error: ${err.message}`));
          resolve(srv);
        });
      });

    try {
      const httpSrv = await startServer(listenHttpPort, targetHttpPort, false);
      const socksSrv = await startServer(listenSocksPort, targetSocksPort, true);
      this.httpServer = httpSrv;
      this.socksServer = socksSrv;
      this.boundHttpPort = httpSrv.address().port;
      this.boundSocksPort = socksSrv.address().port;
      this.running = true;
      this.lastSnapshotTime = Date.now();

      this.statsTimer = setInterval(() => this._publishSnapshot(), 1000);
      if (typeof this.statsTimer.unref === 'function') this.statsTimer.unref();

      this._publishSnapshot();
      this.emit(
        'log',
        `LAN Share relay started: HTTP :${this.boundHttpPort}->127.0.0.1:${targetHttpPort}, SOCKS5 :${this.boundSocksPort}->127.0.0.1:${targetSocksPort}`
      );
      return { ok: true, httpPort: this.boundHttpPort, socksPort: this.boundSocksPort };
    } catch (err) {
      this.emit('log', `LAN Share relay failed to start: ${err.message}`);
      await this.stop();
      return { ok: false, error: err.message };
    }
  }

  _handleConnection(clientSock, targetPort, isSocks, meterLoopbackForTest) {
    let cleaned = false;
    let acc = null;
    let upSock = null;

    const cleanup = () => {
      if (cleaned) return;
      cleaned = true;
      this.activeSockets.delete(clientSock);
      if (upSock) this.activeSockets.delete(upSock);
      try {
        clientSock.destroy();
      } catch {
        // ignore
      }
      if (upSock) {
        try {
          upSock.destroy();
        } catch {
          // ignore
        }
      }
      if (acc) {
        acc.activeConnections = Math.max(0, acc.activeConnections - 1);
        acc.lastActiveMillis = Date.now();
      }
    };

    this.activeSockets.add(clientSock);
    clientSock.setNoDelay(true);
    clientSock.setTimeout(SOCKET_IDLE_TIMEOUT_MS, cleanup);

    const rawIp = normalizeIp(clientSock.remoteAddress);
    const shouldMeter = Boolean(rawIp) && (!isLoopbackIp(rawIp) || meterLoopbackForTest);

    upSock = net.createConnection({ host: '127.0.0.1', port: targetPort, allowHalfOpen: true });
    this.activeSockets.add(upSock);
    upSock.setNoDelay(true);
    upSock.setTimeout(SOCKET_IDLE_TIMEOUT_MS, cleanup);

    if (shouldMeter) {
      const now = Date.now();
      let isNew = false;
      acc = this.clients.get(rawIp);
      if (!acc) {
        isNew = true;
        acc = {
          ip: rawIp,
          usedHttp: false,
          usedSocks: false,
          activeConnections: 0,
          downloadBytes: 0,
          uploadBytes: 0,
          prevSnapDownBytes: 0,
          prevSnapUpBytes: 0,
          firstSeenMillis: now,
          lastActiveMillis: now
        };
        this.clients.set(rawIp, acc);
      }
      if (isSocks) acc.usedSocks = true;
      else acc.usedHttp = true;
      acc.activeConnections++;
      acc.lastActiveMillis = now;
      if (isNew) {
        this.emit('log', `LAN Share client connected: ${rawIp} (${isSocks ? 'SOCKS5' : 'HTTP'})`);
        this._publishSnapshot();
      }

      // Direction 1: Client -> Upstream (Upload from LAN device)
      clientSock.on('data', (chunk) => {
        if (chunk && chunk.length > 0) {
          acc.uploadBytes += chunk.length;
          acc.lastActiveMillis = Date.now();
        }
      });

      // Direction 2: Upstream -> Client (Download to LAN device)
      upSock.on('data', (chunk) => {
        if (chunk && chunk.length > 0) {
          acc.downloadBytes += chunk.length;
          acc.lastActiveMillis = Date.now();
        }
      });
    }

    clientSock.pipe(upSock);
    upSock.pipe(clientSock);

    // Prevent half-closed HTTP/1.1 client sockets from lingering 5 minutes after upstream finishes
    upSock.on('end', () => {
      try {
        if (!clientSock.destroyed) clientSock.setTimeout(5000, cleanup);
      } catch {
        // ignore
      }
    });
    clientSock.on('end', () => {
      try {
        if (!upSock.destroyed) upSock.setTimeout(30000, cleanup);
      } catch {
        // ignore
      }
    });

    let closedCount = 0;
    const onSideClose = () => {
      closedCount++;
      if (closedCount >= 2) cleanup();
    };

    clientSock.on('error', cleanup);
    upSock.on('error', cleanup);
    clientSock.on('close', onSideClose);
    upSock.on('close', onSideClose);
  }

  getStats() {
    return this._buildSnapshot(false);
  }

  _buildSnapshot(updateRates) {
    if (!this.running) {
      return {
        isRelayRunning: false,
        activeClientCount: 0,
        totalDownloadBytes: 0,
        totalUploadBytes: 0,
        totalDownloadSpeedBps: 0,
        totalUploadSpeedBps: 0,
        clients: []
      };
    }

    const now = Date.now();
    const elapsedSec = Math.max(0.25, (now - this.lastSnapshotTime) / 1000);
    if (updateRates) this.lastSnapshotTime = now;

    let totalDown = 0;
    let totalUp = 0;
    let totalDownBps = 0;
    let totalUpBps = 0;
    let activeClientCount = 0;

    const clients = [];
    for (const acc of this.clients.values()) {
      const downBps = updateRates
        ? Math.max(0, Math.round((acc.downloadBytes - acc.prevSnapDownBytes) / elapsedSec))
        : 0;
      const upBps = updateRates
        ? Math.max(0, Math.round((acc.uploadBytes - acc.prevSnapUpBytes) / elapsedSec))
        : 0;
      if (updateRates) {
        acc.prevSnapDownBytes = acc.downloadBytes;
        acc.prevSnapUpBytes = acc.uploadBytes;
      }

      const isActiveNow = acc.activeConnections > 0 || now - acc.lastActiveMillis < RECENT_ACTIVITY_WINDOW_MS;
      if (isActiveNow) activeClientCount++;

      totalDown += acc.downloadBytes;
      totalUp += acc.uploadBytes;
      totalDownBps += downBps;
      totalUpBps += upBps;

      const protocolLabel =
        acc.usedHttp && acc.usedSocks ? 'HTTP + SOCKS5' : acc.usedSocks ? 'SOCKS5' : 'HTTP';

      clients.push({
        ip: acc.ip,
        protocolLabel,
        activeConnections: acc.activeConnections,
        isActiveNow,
        downloadBytes: acc.downloadBytes,
        uploadBytes: acc.uploadBytes,
        downloadSpeedBps: downBps,
        uploadSpeedBps: upBps,
        firstSeenMillis: acc.firstSeenMillis,
        lastActiveMillis: acc.lastActiveMillis
      });
    }

    clients.sort((a, b) => {
      if (a.isActiveNow !== b.isActiveNow) return a.isActiveNow ? -1 : 1;
      return b.lastActiveMillis - a.lastActiveMillis;
    });

    return {
      isRelayRunning: true,
      activeClientCount,
      totalDownloadBytes: totalDown,
      totalUploadBytes: totalUp,
      totalDownloadSpeedBps: totalDownBps,
      totalUploadSpeedBps: totalUpBps,
      clients
    };
  }

  _publishSnapshot() {
    this.emit('stats', this._buildSnapshot(true));
  }

  resetStats() {
    for (const [ip, acc] of this.clients.entries()) {
      if (acc.activeConnections > 0) {
        acc.downloadBytes = 0;
        acc.uploadBytes = 0;
        acc.prevSnapDownBytes = 0;
        acc.prevSnapUpBytes = 0;
      } else {
        this.clients.delete(ip);
      }
    }
    this.lastSnapshotTime = Date.now();
    this._publishSnapshot();
  }

  stopSync() {
    const wasRunning = this.running;
    this.running = false;
    if (this.statsTimer) {
      clearInterval(this.statsTimer);
      this.statsTimer = null;
    }
    if (this.httpServer) {
      try {
        this.httpServer.close();
      } catch {
        // ignore
      }
      this.httpServer = null;
    }
    if (this.socksServer) {
      try {
        this.socksServer.close();
      } catch {
        // ignore
      }
      this.socksServer = null;
    }
    for (const sock of this.activeSockets) {
      try {
        sock.destroy();
      } catch {
        // ignore
      }
    }
    this.activeSockets.clear();
    this.clients.clear();
    this.boundHttpPort = -1;
    this.boundSocksPort = -1;
    if (wasRunning) {
      this.emit('log', 'LAN Share relay stopped.');
    }
    this.emit('stats', this.getStats());
  }

  async stop() {
    const srv1 = this.httpServer;
    const srv2 = this.socksServer;
    this.stopSync();
    await Promise.all(
      [srv1, srv2].map(
        (s) =>
          new Promise((resolve) => {
            if (!s) return resolve();
            try {
              s.close(() => resolve());
            } catch {
              resolve();
            }
          })
      )
    );
  }
}

module.exports = {
  LanShareRelay,
  normalizeIp,
  isLoopbackIp
};
