'use strict';

const { resolveXrayRoutingRules } = require('./directBypass');

const LOCAL_SOCKS_PORT = 10808;
const LOCAL_HTTP_PORT = 10809;
const LOCAL_API_PORT = 10810;

const PRIVATE_LAN_CIDRS = [
  '10.0.0.0/8',
  '127.0.0.0/8',
  '169.254.0.0/16',
  '172.16.0.0/12',
  '192.168.0.0/16',
  '224.0.0.0/4',
  '::1/128',
  'fc00::/7',
  'fe80::/10'
];

function isIpLiteral(host) {
  if (!host) return false;
  if (host.includes(':')) return true;
  const parts = host.split('.');
  if (parts.length !== 4) return false;
  return parts.every((p) => {
    const n = Number(p);
    return /^\d+$/.test(p) && n >= 0 && n <= 255;
  });
}

function canUseFragment(server, settings) {
  if (!settings.enableFragment) return false;
  if ((server.security || '').toLowerCase() === 'reality') return false;
  const net = (server.network || 'tcp').toLowerCase();
  if (['kcp', 'mkcp', 'udp', 'hysteria'].includes(net)) return false;
  return ['VLESS', 'VMess', 'Trojan', 'Shadowsocks'].includes(server.protocol);
}

function buildStreamSettings(server, useFragment) {
  const rawNet = (server.network || 'tcp').toLowerCase();
  const net = rawNet === 'raw' ? 'tcp' : rawNet === 'splithttp' ? 'xhttp' : rawNet === 'mkcp' ? 'kcp' : rawNet;
  const sec = (server.security || 'none').toLowerCase() || 'none';
  const stream = { network: net, security: sec };

  if (sec === 'tls') {
    const tlsSettings = {
      serverName: server.sni || server.host || server.address
    };
    if (server.fingerprint) tlsSettings.fingerprint = server.fingerprint;
    if (server.alpn) {
      const alpn = server.alpn.split(',').map((s) => s.trim()).filter(Boolean);
      if (alpn.length > 0) tlsSettings.alpn = alpn;
    }
    if (server.echConfigList) tlsSettings.echConfigList = server.echConfigList;
    stream.tlsSettings = tlsSettings;
  } else if (sec === 'reality') {
    const realitySettings = {
      serverName: server.sni || server.host || '',
      fingerprint: server.fingerprint || 'chrome',
      publicKey: server.realityPublicKey || '',
      shortId: server.realityShortId || '',
      show: false
    };
    if (server.realitySpiderX) realitySettings.spiderX = server.realitySpiderX;
    stream.realitySettings = realitySettings;
  }

  if (net === 'tcp' && (server.headerType || '').toLowerCase() === 'http') {
    const headers = {
      'User-Agent': ['Mozilla/5.0 (Windows NT 10.0; Win64; x64) AppleWebKit/537.36 Chrome/126.0.0.0 Safari/537.36'],
      'Accept-Encoding': ['gzip, deflate'],
      Connection: ['keep-alive'],
      Pragma: 'no-cache'
    };
    if (server.host) {
      headers.Host = server.host.split(',').map((s) => s.trim()).filter(Boolean);
    }
    stream.tcpSettings = {
      header: {
        type: 'http',
        request: {
          version: '1.1',
          method: 'GET',
          path: [server.path || '/'],
          headers
        }
      }
    };
  } else if (net === 'ws') {
    const wsSettings = { path: server.path || '/' };
    if (server.host) {
      wsSettings.host = server.host;
      wsSettings.headers = { Host: server.host };
    }
    stream.wsSettings = wsSettings;
  } else if (net === 'httpupgrade') {
    const hu = { path: server.path || '/' };
    if (server.host) hu.host = server.host;
    stream.httpupgradeSettings = hu;
  } else if (net === 'xhttp') {
    const xh = { path: server.path || '/', mode: server.xhttpMode || 'auto' };
    if (server.host) xh.host = server.host;
    if (server.xhttpExtra) {
      try {
        xh.extra = JSON.parse(server.xhttpExtra);
      } catch {
        // ignore invalid extra JSON
      }
    }
    stream.xhttpSettings = xh;
  } else if (net === 'grpc') {
    const gr = {
      serviceName: server.serviceName || (server.path || '').replace(/^\/+/, ''),
      multiMode: (server.grpcMode || '').toLowerCase() === 'multi'
    };
    if (server.host) gr.authority = server.host;
    stream.grpcSettings = gr;
  } else if (net === 'h2' || net === 'http') {
    const hs = { path: server.path || '/' };
    if (server.host) hs.host = server.host.split(',').map((s) => s.trim()).filter(Boolean);
    stream.httpSettings = hs;
  } else if (net === 'kcp') {
    const ks = { header: { type: server.headerType || 'none' } };
    if (server.path) ks.seed = server.path;
    stream.kcpSettings = ks;
  }

  const isTcpTransport = !['kcp', 'mkcp', 'hysteria', 'udp'].includes(net);
  if (isTcpTransport || useFragment) {
    stream.sockopt = {};
    if (useFragment) stream.sockopt.dialerProxy = 'fragment';
    if (isTcpTransport) {
      stream.sockopt.tcpKeepAliveIdle = 45;
      stream.sockopt.tcpKeepAliveInterval = 30;
      stream.sockopt.tcpNoDelay = true;
    }
  }
  return stream;
}

function buildHysteria2StreamSettings(server) {
  const alpnList = (server.alpn || 'h3').split(',').map((s) => s.trim()).filter(Boolean);
  const tlsSettings = {
    serverName: server.sni || server.address,
    alpn: alpnList.length > 0 ? alpnList : ['h3']
  };
  if (server.hysteriaPinSha256) tlsSettings.pinnedPeerCertSha256 = server.hysteriaPinSha256;
  if (server.echConfigList) tlsSettings.echConfigList = server.echConfigList;

  const stream = {
    network: 'hysteria',
    hysteriaSettings: {
      version: 2,
      auth: server.uuid || '',
      udpIdleTimeout: 60
    },
    security: 'tls',
    tlsSettings
  };

  if ((server.hysteriaObfsType || '').toLowerCase() === 'salamander' && server.hysteriaObfsPassword) {
    stream.finalmask = {
      udp: [
        {
          type: 'salamander',
          settings: { password: server.hysteriaObfsPassword }
        }
      ]
    };
  }
  return stream;
}

function buildWireGuardSettings(server) {
  const endpointHost =
    server.address.includes(':') && !server.address.startsWith('[') ? `[${server.address}]` : server.address;
  const localAddresses = (server.wireGuardLocalAddress || '')
    .split(',')
    .map((s) => s.trim())
    .filter(Boolean);
  const peer = {
    publicKey: server.wireGuardPublicKey || '',
    endpoint: `${endpointHost}:${server.port}`
  };
  if (server.wireGuardPreSharedKey) peer.preSharedKey = server.wireGuardPreSharedKey;
  if (server.wireGuardKeepAlive > 0) peer.keepAlive = server.wireGuardKeepAlive;

  const out = {
    secretKey: server.uuid || '',
    address: localAddresses.length > 0 ? localAddresses : ['172.16.0.2/32'],
    peers: [peer],
    mtu: server.wireGuardMtu >= 1200 && server.wireGuardMtu <= 1500 ? server.wireGuardMtu : 1420,
    noKernelTun: true
  };

  const reserved = (server.wireGuardReserved || '')
    .split(/[,\s]+/)
    .map((x) => parseInt(x, 10))
    .filter((n) => Number.isInteger(n) && n >= 0 && n <= 255);
  if (reserved.length === 3) out.reserved = reserved;
  return out;
}

function buildProxyOutbound(server, settings, useFragment) {
  if (server.protocol === 'Xray JSON' && server.rawOutboundJson) {
    try {
      const custom = JSON.parse(server.rawOutboundJson);
      custom.tag = 'proxy';
      if (custom.streamSettings && custom.streamSettings.tlsSettings) {
        delete custom.streamSettings.tlsSettings.allowInsecure;
      }
      return custom;
    } catch {
      // fall through
    }
  }

  const outbound = { tag: 'proxy' };

  if (server.protocol === 'VLESS') {
    const user = {
      id: server.uuid,
      encryption: server.encryption || 'none',
      level: 8
    };
    if (server.flow) user.flow = server.flow;
    outbound.protocol = 'vless';
    outbound.settings = { vnext: [{ address: server.address, port: server.port, users: [user] }] };
    outbound.streamSettings = buildStreamSettings(server, useFragment);
  } else if (server.protocol === 'VMess') {
    outbound.protocol = 'vmess';
    outbound.settings = {
      vnext: [
        {
          address: server.address,
          port: server.port,
          users: [
            {
              id: server.uuid,
              alterId: server.alterId || 0,
              security: server.encryption || 'auto',
              level: 8
            }
          ]
        }
      ]
    };
    outbound.streamSettings = buildStreamSettings(server, useFragment);
  } else if (server.protocol === 'Trojan') {
    outbound.protocol = 'trojan';
    outbound.settings = {
      servers: [{ address: server.address, port: server.port, password: server.uuid, level: 8 }]
    };
    outbound.streamSettings = buildStreamSettings(server, useFragment);
  } else if (server.protocol === 'Shadowsocks') {
    outbound.protocol = 'shadowsocks';
    outbound.settings = {
      servers: [
        {
          address: server.address,
          port: server.port,
          method: server.shadowsocksMethod || 'chacha20-ietf-poly1305',
          password: server.uuid,
          level: 8
        }
      ]
    };
    const needsStream =
      (server.network || 'tcp').toLowerCase() !== 'tcp' ||
      (server.security || 'none').toLowerCase() !== 'none' ||
      (server.headerType || '').toLowerCase() === 'http' ||
      useFragment;
    if (needsStream) outbound.streamSettings = buildStreamSettings(server, useFragment);
  } else if (server.protocol === 'Hysteria2') {
    outbound.protocol = 'hysteria';
    outbound.settings = { version: 2, address: server.address, port: server.port };
    outbound.streamSettings = buildHysteria2StreamSettings(server);
  } else if (server.protocol === 'WireGuard') {
    outbound.protocol = 'wireguard';
    outbound.settings = buildWireGuardSettings(server);
  } else if (server.protocol === 'SOCKS5') {
    const srv = { address: server.address, port: server.port };
    if (server.username || server.uuid) {
      srv.users = [{ user: server.username || '', pass: server.uuid || '', level: 8 }];
    }
    outbound.protocol = 'socks';
    outbound.settings = { servers: [srv] };
  } else if (server.protocol === 'HTTP') {
    const srv = { address: server.address, port: server.port };
    if (server.username || server.uuid) {
      srv.users = [{ user: server.username || '', pass: server.uuid || '' }];
    }
    outbound.protocol = 'http';
    outbound.settings = { servers: [srv] };
    if ((server.security || '').toLowerCase() === 'tls') {
      outbound.streamSettings = buildStreamSettings(server, false);
    }
  } else {
    outbound.protocol = 'freedom';
  }

  const muxProtocols = ['VLESS', 'VMess', 'Trojan', 'Shadowsocks'];
  if (muxProtocols.includes(server.protocol)) {
    const net = (server.network || 'tcp').toLowerCase();
    const canMux = Boolean(
      settings.enableMux &&
        !server.flow &&
        !['grpc', 'xhttp', 'kcp', 'mkcp'].includes(net)
    );
    outbound.mux = { enabled: canMux, concurrency: canMux ? 8 : -1 };
  }

  return outbound;
}

/**
 * Builds complete Windows Xray-core configuration for BOTH System Proxy and Native TUN modes.
 */
function buildWindowsVpnConfig(server, settings, options = {}) {
  const mode = options.mode || settings.connectionMode || 'system_proxy';
  const forceProxyHosts = options.forceProxyHosts || [];
  const enableStatsApi = options.enableStatsApi !== false;
  const primaryDns = (settings.primaryDns || '1.1.1.1').trim() || '1.1.1.1';
  const secondaryDns = (settings.secondaryDns || '8.8.8.8').trim() || '8.8.8.8';

  const inbounds = [
    {
      tag: 'socks',
      port: LOCAL_SOCKS_PORT,
      listen: '127.0.0.1',
      protocol: 'socks',
      settings: { auth: 'noauth', udp: true, userLevel: 8 },
      sniffing: { enabled: true, destOverride: ['http', 'tls', 'quic'], routeOnly: false }
    },
    {
      tag: 'http',
      port: LOCAL_HTTP_PORT,
      listen: '127.0.0.1',
      protocol: 'http',
      settings: { userLevel: 8 },
      sniffing: { enabled: true, destOverride: ['http', 'tls'], routeOnly: false }
    }
  ];

  if (mode === 'tun') {
    inbounds.push({
      tag: 'tun',
      protocol: 'tun',
      settings: {
        name: 'SourcVPN',
        MTU: 1500,
        gateway: ['172.19.0.1/30'],
        dns: [primaryDns, secondaryDns],
        autoOutboundsInterface: 'auto',
        autoSystemRoutingTable: ['0.0.0.0/0'],
        autoSystemDnsToGateway: true
      },
      sniffing: {
        enabled: true,
        destOverride: ['http', 'tls', 'quic'],
        routeOnly: false
      }
    });
  }

  if (enableStatsApi) {
    inbounds.push({
      tag: 'api',
      listen: '127.0.0.1',
      port: LOCAL_API_PORT,
      protocol: 'dokodemo-door',
      settings: { address: '127.0.0.1' }
    });
  }

  const useFragment = canUseFragment(server, settings);
  const outbounds = [buildProxyOutbound(server, settings, useFragment)];

  if (useFragment) {
    outbounds.push({
      tag: 'fragment',
      protocol: 'freedom',
      settings: {
        fragment: { packets: 'tlshello', length: '10-50', interval: '10-30' }
      }
    });
  }

  outbounds.push(
    {
      tag: 'direct',
      protocol: 'freedom',
      settings: { domainStrategy: 'UseIP' }
    },
    {
      tag: 'block',
      protocol: 'blackhole',
      settings: { response: { type: 'http' } }
    }
  );

  const rules = [];
  if (enableStatsApi) {
    rules.push({ type: 'field', inboundTag: ['api'], outboundTag: 'api' });
  }
  if (settings.bypassLan !== false) {
    rules.push({ type: 'field', ip: PRIVATE_LAN_CIDRS, outboundTag: 'direct' });
  }

  const cleanHosts = Array.from(
    new Set(
      forceProxyHosts
        .map((h) => String(h || '').trim().toLowerCase().replace(/^\[|\]$/g, ''))
        .filter((h) => h && h !== 'localhost' && h !== '127.0.0.1')
    )
  );
  const domainHosts = cleanHosts.filter((h) => !isIpLiteral(h));
  const ipHosts = cleanHosts.filter((h) => isIpLiteral(h));
  if (domainHosts.length > 0) {
    rules.push({ type: 'field', domain: domainHosts.map((d) => `full:${d}`), outboundTag: 'proxy' });
  }
  if (ipHosts.length > 0) {
    rules.push({ type: 'field', ip: ipHosts, outboundTag: 'proxy' });
  }

  if (settings.bypassIranDomains !== false) {
    const resolved = resolveXrayRoutingRules(settings);
    if (resolved.uncheckedIrProxyDomains.length > 0) {
      rules.push({ type: 'field', domain: resolved.uncheckedIrProxyDomains, outboundTag: 'proxy' });
    }
    if (resolved.directDomains.length > 0) {
      rules.push({ type: 'field', domain: resolved.directDomains, outboundTag: 'direct' });
    }
  }

  rules.push({ type: 'field', port: '0-65535', outboundTag: 'proxy' });

  const root = {
    log: { loglevel: 'warning', access: 'none' },
    policy: {
      levels: {
        8: { connIdle: 300, downlinkOnly: 2, handshake: 8, uplinkOnly: 2 }
      },
      system: {
        statsOutboundUplink: true,
        statsOutboundDownlink: true
      }
    },
    dns: {
      queryStrategy: 'UseIPv4',
      servers: [primaryDns, secondaryDns]
    },
    inbounds,
    outbounds,
    routing: {
      domainStrategy: 'IPIfNonMatch',
      rules
    }
  };

  if (enableStatsApi) {
    root.stats = {};
    root.api = { tag: 'api', services: ['StatsService'] };
  }

  return root;
}

/**
 * Lightweight temporary HTTP proxy config on a random local port for real end-to-end Xray ping testing!
 */
function buildProbeConfig(server, settings, probePort) {
  return {
    log: { loglevel: 'none' },
    inbounds: [
      {
        tag: 'probe-http',
        listen: '127.0.0.1',
        port: probePort,
        protocol: 'http',
        settings: { userLevel: 8 }
      }
    ],
    outbounds: [
      buildProxyOutbound(server, { ...settings, enableMux: false, enableFragment: false }, false)
    ]
  };
}

module.exports = {
  LOCAL_SOCKS_PORT,
  LOCAL_HTTP_PORT,
  LOCAL_API_PORT,
  buildWindowsVpnConfig,
  buildProbeConfig
};
