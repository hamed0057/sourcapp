'use strict';

const crypto = require('crypto');
const { toPersianDigits } = require('./jalali');

const STANDALONE_SUB_ID = '__manual_configs__';

const COUNTRY_HINTS = [
  { code: 'DE', fa: 'آلمان', flag: '🇩🇪', keys: ['germany', 'frankfurt', 'falkenstein', 'nuremberg', 'berlin', 'munich', 'آلمان', 'المان', '🇩🇪', ' de ', 'de-', 'de_', '-de'] },
  { code: 'NL', fa: 'هلند', flag: '🇳🇱', keys: ['netherlands', 'amsterdam', 'holland', 'هلند', '🇳🇱', ' nl ', 'nl-', 'nl_', '-nl'] },
  { code: 'CH', fa: 'سوئیس', flag: '🇨🇭', keys: ['switzerland', 'zurich', 'geneva', 'swiss', 'سوئیس', 'سوییس', '🇨🇭', ' ch ', 'ch-', '-ch'] },
  { code: 'FI', fa: 'فنلاند', flag: '🇫🇮', keys: ['finland', 'helsinki', 'فنلاند', '🇫🇮', ' fi ', 'fi-', '-fi'] },
  { code: 'TR', fa: 'ترکیه', flag: '🇹🇷', keys: ['turkey', 'istanbul', 'ankara', 'ترکیه', '🇹🇷', ' tr ', 'tr-', '-tr'] },
  { code: 'GB', fa: 'انگلیس', flag: '🇬🇧', keys: ['united kingdom', 'london', 'britain', 'انگلیس', 'لندن', '🇬🇧', ' uk ', 'uk-', 'gb-'] },
  { code: 'FR', fa: 'فرانسه', flag: '🇫🇷', keys: ['france', 'paris', 'strasbourg', 'فرانسه', 'پاریس', '🇫🇷', ' fr ', 'fr-', '-fr'] },
  { code: 'US', fa: 'آمریکا', flag: '🇺🇸', keys: ['united states', 'america', 'new york', 'dallas', 'miami', 'los angeles', 'آمریکا', 'امریکا', '🇺🇸', ' us ', 'us-', '-us'] },
  { code: 'AE', fa: 'امارات', flag: '🇦🇪', keys: ['dubai', 'uae', 'emirates', 'امارات', 'دبی', '🇦🇪', ' ae ', 'ae-'] },
  { code: 'SE', fa: 'سوئد', flag: '🇸🇪', keys: ['sweden', 'stockholm', 'سوئد', '🇸🇪', ' se ', 'se-'] },
  { code: 'AT', fa: 'اتریش', flag: '🇦🇹', keys: ['austria', 'vienna', 'اتریش', '🇦🇹', ' at ', 'at-'] },
  { code: 'PL', fa: 'لهستان', flag: '🇵🇱', keys: ['poland', 'warsaw', 'لهستان', '🇵🇱', ' pl ', 'pl-'] },
  { code: 'IT', fa: 'ایتالیا', flag: '🇮🇹', keys: ['italy', 'milan', 'rome', 'ایتالیا', '🇮🇹', ' it ', 'it-'] },
  { code: 'ES', fa: 'اسپانیا', flag: '🇪🇸', keys: ['spain', 'madrid', 'اسپانیا', '🇪🇸', ' es ', 'es-'] },
  { code: 'CA', fa: 'کانادا', flag: '🇨🇦', keys: ['canada', 'toronto', 'montreal', 'کانادا', '🇨🇦', ' ca ', 'ca-'] },
  { code: 'SG', fa: 'سنگاپور', flag: '🇸🇬', keys: ['singapore', 'سنگاپور', '🇸🇬', ' sg ', 'sg-'] },
  { code: 'JP', fa: 'ژاپن', flag: '🇯🇵', keys: ['japan', 'tokyo', 'ژاپن', '🇯🇵', ' jp ', 'jp-'] },
  { code: 'RU', fa: 'روسیه', flag: '🇷🇺', keys: ['russia', 'moscow', 'روسیه', '🇷🇺', ' ru ', 'ru-'] },
  { code: 'RO', fa: 'رومانی', flag: '🇷🇴', keys: ['romania', 'bucharest', 'رومانی', '🇷🇴', ' ro ', 'ro-'] },
  { code: 'LU', fa: 'لوکزامبورگ', flag: '🇱🇺', keys: ['luxembourg', 'لوکزامبورگ', '🇱🇺'] },
  { code: 'NO', fa: 'نروژ', flag: '🇳🇴', keys: ['norway', 'oslo', 'نروژ', '🇳🇴'] },
  { code: 'IR', fa: 'ایران', flag: '🇮🇷', keys: ['iran', 'tehran', 'ایران', '🇮🇷'] }
];

function detectCountry(remark, address = '') {
  const hay = ` ${remark || ''} ${address || ''} `.toLowerCase();
  for (const c of COUNTRY_HINTS) {
    if (c.keys.some((k) => hay.includes(k))) {
      return { code: c.code, nameFa: c.fa, flag: c.flag };
    }
  }
  return { code: 'UN', nameFa: 'سرور بین‌المللی', flag: '🌐' };
}

function countryByCode(code) {
  const upper = String(code || '').trim().toUpperCase();
  const hit = COUNTRY_HINTS.find((c) => c.code === upper);
  if (hit) return { code: hit.code, nameFa: hit.fa, flag: hit.flag };
  return { code: upper || 'UN', nameFa: upper || 'نامشخص', flag: '🌐' };
}

function normalizeSubscriptionUrl(rawUrl) {
  return String(rawUrl || '').trim().replace(/\/+$/, '');
}

function safeUrlDecode(value) {
  try {
    return decodeURIComponent(String(value || '').replace(/\+/g, '%20'));
  } catch {
    return String(value || '');
  }
}

function decodeBase64Flexible(input) {
  const cleaned = String(input || '').replace(/\s+/g, '');
  if (!cleaned) return null;
  let std = cleaned.replace(/-/g, '+').replace(/_/g, '/');
  const padLen = (4 - (std.length % 4)) % 4;
  std += '='.repeat(padLen);
  try {
    const buf = Buffer.from(std, 'base64');
    if (buf.length === 0) return null;
    return buf.toString('utf8');
  } catch {
    return null;
  }
}

function stableServerId(...parts) {
  return crypto.createHash('sha256').update(parts.join('|')).digest('hex').slice(0, 24);
}

function parseQueryParams(query) {
  const result = {};
  if (!query) return result;
  for (const pair of query.split('&')) {
    if (!pair) continue;
    const idx = pair.indexOf('=');
    if (idx > 0) {
      const k = safeUrlDecode(pair.slice(0, idx)).trim();
      const v = safeUrlDecode(pair.slice(idx + 1)).trim();
      result[k] = v;
    }
  }
  return result;
}

function parseHostPort(hostPort) {
  const trimmed = String(hostPort || '').trim().replace(/\/+$/, '');
  if (!trimmed) return null;
  if (trimmed.startsWith('[')) {
    const end = trimmed.indexOf(']');
    if (end <= 1) return null;
    const host = trimmed.slice(1, end);
    const port = parseInt(trimmed.slice(end + 1).replace(/^:/, ''), 10);
    if (!host || !Number.isInteger(port) || port < 1 || port > 65535) return null;
    return [host, port];
  }
  const lastColon = trimmed.lastIndexOf(':');
  if (lastColon <= 0) return null;
  const host = trimmed.slice(0, lastColon);
  const port = parseInt(trimmed.slice(lastColon + 1), 10);
  if (!host || !Number.isInteger(port) || port < 1 || port > 65535) return null;
  return [host, port];
}

function parseHostPortWithDefault(hostPort, defaultPort) {
  const exact = parseHostPort(hostPort);
  if (exact) return exact;
  const base = String(hostPort || '').trim().replace(/\/+$/, '').split(',')[0];
  const exactBase = parseHostPort(base);
  if (exactBase) return exactBase;
  const cleanHost = base.replace(/^\[|\]$/g, '');
  if (cleanHost && !cleanHost.includes(' ')) return [cleanHost, defaultPort];
  return null;
}

function normalizeNetwork(raw) {
  const n = String(raw || '').trim().toLowerCase();
  if (!n || n === 'raw' || n === 'tcp') return 'tcp';
  if (n === 'splithttp' || n === 'xhttp') return 'xhttp';
  if (n === 'mkcp' || n === 'kcp') return 'kcp';
  if (n === 'websocket' || n === 'ws') return 'ws';
  if (n === 'http2' || n === 'h2') return 'h2';
  return n;
}

function isTruthFlag(v) {
  const s = String(v || '').trim().toLowerCase();
  return s === '1' || s === 'true' || s === 'yes';
}

function buildSecuritySummary(network, security, headerType) {
  const parts = [];
  const net = String(network || 'tcp').toLowerCase();
  if (net === 'ws') parts.push('WS');
  else if (net === 'grpc') parts.push('gRPC');
  else if (net === 'httpupgrade') parts.push('HTTPUp');
  else if (net === 'xhttp' || net === 'splithttp') parts.push('XHTTP');
  else if (net === 'h2' || net === 'http') parts.push('H2');
  else if (net === 'kcp' || net === 'mkcp') parts.push('mKCP');
  else if (net === 'hysteria') parts.push('QUIC');
  else parts.push(headerType === 'http' ? 'TCP+HTTP' : 'TCP');

  const sec = String(security || '').toLowerCase();
  if (sec === 'reality') parts.push('REALITY');
  else if (sec === 'tls') parts.push('TLS');
  return parts.join(' · ');
}

function baseServer(overrides) {
  return {
    id: '',
    subscriptionId: STANDALONE_SUB_ID,
    name: '',
    protocol: 'VLESS',
    address: '',
    port: 443,
    rawUri: '',
    countryCode: 'UN',
    countryNameFa: 'سرور بین‌المللی',
    flagEmoji: '🌐',
    isFavorite: false,
    lastPingMs: null,
    securitySummary: 'TCP',
    uuid: '',
    alterId: 0,
    encryption: 'none',
    flow: '',
    network: 'tcp',
    headerType: 'none',
    host: '',
    path: '',
    security: 'none',
    sni: '',
    fingerprint: '',
    alpn: '',
    realityPublicKey: '',
    realityShortId: '',
    realitySpiderX: '',
    serviceName: '',
    grpcMode: 'gun',
    xhttpMode: 'auto',
    allowInsecure: false,
    shadowsocksMethod: '',
    username: '',
    echConfigList: '',
    xhttpExtra: '',
    wireGuardPublicKey: '',
    wireGuardPreSharedKey: '',
    wireGuardLocalAddress: '',
    wireGuardReserved: '',
    wireGuardMtu: 1420,
    wireGuardKeepAlive: 25,
    hysteriaObfsType: '',
    hysteriaObfsPassword: '',
    hysteriaPinSha256: '',
    rawOutboundJson: '',
    finalMaskJson: '',
    enableFragmentOverride: false,
    ...overrides
  };
}

function parseVless(rawUri, subId) {
  try {
    const body = rawUri.slice('vless://'.length);
    const hashIdx = body.indexOf('#');
    const beforeHash = hashIdx >= 0 ? body.slice(0, hashIdx) : body;
    const remarkRaw = hashIdx >= 0 ? body.slice(hashIdx + 1) : '';
    const qIdx = beforeHash.indexOf('?');
    const authority = qIdx >= 0 ? beforeHash.slice(0, qIdx) : beforeHash;
    const queryStr = qIdx >= 0 ? beforeHash.slice(qIdx + 1) : '';
    const atIdx = authority.lastIndexOf('@');
    if (atIdx <= 0) return null;
    const uuid = safeUrlDecode(authority.slice(0, atIdx)).trim();
    const hp = parseHostPort(authority.slice(atIdx + 1));
    if (!hp) return null;
    const [address, port] = hp;
    const params = parseQueryParams(queryStr);
    const security = (params.security || 'none').toLowerCase() || 'none';
    const network = normalizeNetwork(params.type);
    const headerType = (params.headerType || params.headertype || 'none').toLowerCase();
    const rawPath = params.path || '';
    const path = network === 'kcp' && !rawPath ? (params.seed || '') : rawPath;
    const sni = params.sni || params.serverName || '';
    const fp = params.fp || (security === 'reality' ? 'chrome' : '');
    const modeParam = params.mode || (network === 'xhttp' ? 'auto' : 'gun');
    const remark = safeUrlDecode(remarkRaw).trim() || `${address}:${port}`;
    const c = detectCountry(remark, address);

    return baseServer({
      id: stableServerId(subId, 'vless', address, port, uuid, network, security, sni, params.pbk || '', path),
      subscriptionId: subId,
      name: remark,
      protocol: 'VLESS',
      address,
      port,
      rawUri,
      countryCode: c.code,
      countryNameFa: c.nameFa,
      flagEmoji: c.flag,
      securitySummary: buildSecuritySummary(network, security, headerType),
      uuid,
      encryption: params.encryption || 'none',
      flow: params.flow || '',
      network,
      headerType,
      host: params.host || '',
      path,
      security,
      sni,
      fingerprint: fp,
      alpn: params.alpn || '',
      realityPublicKey: params.pbk || '',
      realityShortId: params.sid || '',
      realitySpiderX: params.spx || '',
      serviceName: params.serviceName || params.servicename || path.replace(/^\/+/, ''),
      grpcMode: network === 'grpc' ? modeParam : 'gun',
      xhttpMode: network === 'xhttp' ? modeParam : 'auto',
      allowInsecure: isTruthFlag(params.allowInsecure) || isTruthFlag(params.insecure),
      echConfigList: params.ech || '',
      xhttpExtra: params.extra || ''
    });
  } catch {
    return null;
  }
}

function parseVmess(rawUri, subId) {
  const body = rawUri.slice('vmess://'.length).trim();
  const decoded = decodeBase64Flexible(body);
  if (decoded && decoded.trimStart().startsWith('{')) {
    try {
      const obj = JSON.parse(decoded);
      const address = String(obj.add || '').trim();
      const port = parseInt(obj.port, 10);
      const uuid = String(obj.id || '').trim();
      if (!address || !port || !uuid) return null;
      const remark = String(obj.ps || '').trim() || `${address}:${port}`;
      const network = normalizeNetwork(obj.net);
      const headerType = String(obj.type || 'none').toLowerCase() || 'none';
      const tlsRaw = String(obj.tls || '').toLowerCase();
      const security = tlsRaw === 'tls' || tlsRaw === 'xtls' ? 'tls' : 'none';
      const host = String(obj.host || '');
      const path = String(obj.path || '');
      const sni = String(obj.sni || '') || host;
      const c = detectCountry(remark, address);

      return baseServer({
        id: stableServerId(subId, 'vmess', address, port, uuid, network, security, sni, '', path),
        subscriptionId: subId,
        name: remark,
        protocol: 'VMess',
        address,
        port,
        rawUri,
        countryCode: c.code,
        countryNameFa: c.nameFa,
        flagEmoji: c.flag,
        securitySummary: buildSecuritySummary(network, security, headerType),
        uuid,
        alterId: parseInt(obj.aid, 10) || 0,
        encryption: String(obj.scy || obj.security || 'auto'),
        network,
        headerType,
        host,
        path,
        security,
        sni,
        fingerprint: String(obj.fp || ''),
        alpn: String(obj.alpn || ''),
        serviceName: network === 'grpc' ? path.replace(/^\/+/, '') : '',
        grpcMode: network === 'grpc' && headerType === 'multi' ? 'multi' : 'gun',
        allowInsecure: isTruthFlag(obj.allowInsecure) || isTruthFlag(obj.insecure) || isTruthFlag(obj['skip-cert-verify']),
        echConfigList: String(obj.ech || ''),
        xhttpExtra: String(obj.extra || '')
      });
    } catch {
      return null;
    }
  }
  // URI format fallback
  try {
    const hashIdx = body.indexOf('#');
    const beforeHash = hashIdx >= 0 ? body.slice(0, hashIdx) : body;
    const remarkRaw = hashIdx >= 0 ? body.slice(hashIdx + 1) : '';
    const qIdx = beforeHash.indexOf('?');
    const authority = qIdx >= 0 ? beforeHash.slice(0, qIdx) : beforeHash;
    const queryStr = qIdx >= 0 ? beforeHash.slice(qIdx + 1) : '';
    const atIdx = authority.lastIndexOf('@');
    if (atIdx <= 0) return null;
    const uuid = safeUrlDecode(authority.slice(0, atIdx)).trim();
    const hp = parseHostPort(authority.slice(atIdx + 1));
    if (!hp) return null;
    const [address, port] = hp;
    const params = parseQueryParams(queryStr);
    const network = normalizeNetwork(params.type || params.net);
    const secRaw = (params.security || params.tls || 'none').toLowerCase();
    const security = secRaw === 'tls' ? 'tls' : 'none';
    const path = params.path || params.seed || '';
    const remark = safeUrlDecode(remarkRaw).trim() || `${address}:${port}`;
    const c = detectCountry(remark, address);

    return baseServer({
      id: stableServerId(subId, 'vmess', address, port, uuid, network, security, params.sni || '', '', path),
      subscriptionId: subId,
      name: remark,
      protocol: 'VMess',
      address,
      port,
      rawUri,
      countryCode: c.code,
      countryNameFa: c.nameFa,
      flagEmoji: c.flag,
      securitySummary: buildSecuritySummary(network, security, params.headerType || ''),
      uuid,
      alterId: parseInt(params.aid, 10) || 0,
      encryption: params.encryption || params.scy || 'auto',
      network,
      headerType: params.headerType || 'none',
      host: params.host || '',
      path,
      security,
      sni: params.sni || '',
      fingerprint: params.fp || '',
      alpn: params.alpn || '',
      serviceName: params.serviceName || '',
      allowInsecure: isTruthFlag(params.allowInsecure) || isTruthFlag(params.insecure),
      echConfigList: params.ech || '',
      xhttpExtra: params.extra || ''
    });
  } catch {
    return null;
  }
}

function parseTrojan(rawUri, subId) {
  try {
    const body = rawUri.slice('trojan://'.length);
    const hashIdx = body.indexOf('#');
    const beforeHash = hashIdx >= 0 ? body.slice(0, hashIdx) : body;
    const remarkRaw = hashIdx >= 0 ? body.slice(hashIdx + 1) : '';
    const qIdx = beforeHash.indexOf('?');
    const authority = qIdx >= 0 ? beforeHash.slice(0, qIdx) : beforeHash;
    const queryStr = qIdx >= 0 ? beforeHash.slice(qIdx + 1) : '';
    const atIdx = authority.lastIndexOf('@');
    if (atIdx <= 0) return null;
    const password = safeUrlDecode(authority.slice(0, atIdx)).trim();
    const hp = parseHostPort(authority.slice(atIdx + 1));
    if (!hp) return null;
    const [address, port] = hp;
    const params = parseQueryParams(queryStr);
    const security = (params.security || 'tls').toLowerCase() || 'tls';
    const network = normalizeNetwork(params.type);
    const path = params.path || params.seed || '';
    const sni = params.sni || params.peer || address;
    const modeParam = params.mode || (network === 'xhttp' ? 'auto' : 'gun');
    const remark = safeUrlDecode(remarkRaw).trim() || `${address}:${port}`;
    const c = detectCountry(remark, address);

    return baseServer({
      id: stableServerId(subId, 'trojan', address, port, password, network, security, sni, '', path),
      subscriptionId: subId,
      name: remark,
      protocol: 'Trojan',
      address,
      port,
      rawUri,
      countryCode: c.code,
      countryNameFa: c.nameFa,
      flagEmoji: c.flag,
      securitySummary: buildSecuritySummary(network, security, params.headerType || ''),
      uuid: password,
      network,
      headerType: params.headerType || 'none',
      host: params.host || '',
      path,
      security,
      sni,
      fingerprint: params.fp || '',
      alpn: params.alpn || '',
      realityPublicKey: params.pbk || '',
      realityShortId: params.sid || '',
      realitySpiderX: params.spx || '',
      serviceName: params.serviceName || path.replace(/^\/+/, ''),
      grpcMode: network === 'grpc' ? modeParam : 'gun',
      xhttpMode: network === 'xhttp' ? modeParam : 'auto',
      allowInsecure: isTruthFlag(params.allowInsecure) || isTruthFlag(params.insecure),
      echConfigList: params.ech || '',
      xhttpExtra: params.extra || ''
    });
  } catch {
    return null;
  }
}

function parseShadowsocks(rawUri, subId) {
  try {
    const body = rawUri.slice('ss://'.length);
    const hashIdx = body.indexOf('#');
    const beforeHash = hashIdx >= 0 ? body.slice(0, hashIdx) : body;
    const remarkRaw = hashIdx >= 0 ? body.slice(hashIdx + 1) : '';
    const qIdx = beforeHash.indexOf('?');
    const beforeQuery = qIdx >= 0 ? beforeHash.slice(0, qIdx) : beforeHash;
    const queryStr = qIdx >= 0 ? beforeHash.slice(qIdx + 1) : '';

    let method;
    let password;
    let address;
    let port;

    const atIdx = beforeQuery.lastIndexOf('@');
    if (atIdx > 0) {
      const userRaw = beforeQuery.slice(0, atIdx);
      const decodedUser = userRaw.includes(':') ? safeUrlDecode(userRaw) : decodeBase64Flexible(userRaw);
      if (!decodedUser) return null;
      const colon = decodedUser.indexOf(':');
      if (colon <= 0) return null;
      method = decodedUser.slice(0, colon);
      password = decodedUser.slice(colon + 1);
      const hp = parseHostPort(beforeQuery.slice(atIdx + 1));
      if (!hp) return null;
      [address, port] = hp;
    } else {
      const decodedFull = decodeBase64Flexible(beforeQuery);
      if (!decodedFull) return null;
      const at2 = decodedFull.lastIndexOf('@');
      if (at2 <= 0) return null;
      const userPart = decodedFull.slice(0, at2);
      const colon = userPart.indexOf(':');
      if (colon <= 0) return null;
      method = userPart.slice(0, colon);
      password = userPart.slice(colon + 1);
      const hp = parseHostPort(decodedFull.slice(at2 + 1));
      if (!hp) return null;
      [address, port] = hp;
    }

    const params = parseQueryParams(queryStr);
    let network = normalizeNetwork(params.type);
    let security = (params.security || 'none').toLowerCase();
    let host = params.host || '';
    let path = params.path || '';
    let headerType = (params.headerType || 'none').toLowerCase();

    const pluginRaw = params.plugin || '';
    if (pluginRaw) {
      const parts = pluginRaw.split(';').map((s) => s.trim());
      const kv = {};
      for (const p of parts) {
        const i = p.indexOf('=');
        if (i > 0) kv[p.slice(0, i).toLowerCase()] = p.slice(i + 1);
      }
      if (pluginRaw.toLowerCase().includes('v2ray-plugin')) {
        if (!kv.mode || kv.mode.toLowerCase() === 'websocket') network = 'ws';
        if (parts.some((p) => p.toLowerCase() === 'tls')) security = 'tls';
        if (!host) host = kv.host || '';
        if (!path) path = kv.path || '';
      } else if (pluginRaw.toLowerCase().includes('obfs') && (kv.obfs || '').toLowerCase() === 'http') {
        network = 'tcp';
        headerType = 'http';
        if (!host) host = kv['obfs-host'] || '';
      }
    }

    const remark = safeUrlDecode(remarkRaw).trim() || `${address}:${port}`;
    const c = detectCountry(remark, address);
    const is2022 = method.toLowerCase().startsWith('2022-');
    let summary = is2022 ? 'SS-2022' : 'SS';
    if (network !== 'tcp' || security !== 'none') {
      summary += ` · ${buildSecuritySummary(network, security, headerType)}`;
    }

    return baseServer({
      id: stableServerId(subId, 'ss', address, port, password, network, method, host, path),
      subscriptionId: subId,
      name: remark,
      protocol: 'Shadowsocks',
      address,
      port,
      rawUri,
      countryCode: c.code,
      countryNameFa: c.nameFa,
      flagEmoji: c.flag,
      securitySummary: summary,
      uuid: password,
      network,
      headerType,
      host,
      path,
      security,
      sni: params.sni || host,
      allowInsecure: isTruthFlag(params.allowInsecure) || isTruthFlag(params.insecure),
      shadowsocksMethod: method
    });
  } catch {
    return null;
  }
}

function parseHysteria2(rawUri, subId) {
  try {
    const body = rawUri.slice(rawUri.indexOf('://') + 3);
    const hashIdx = body.indexOf('#');
    const beforeHash = hashIdx >= 0 ? body.slice(0, hashIdx) : body;
    const remarkRaw = hashIdx >= 0 ? body.slice(hashIdx + 1) : '';
    const qIdx = beforeHash.indexOf('?');
    const authority = (qIdx >= 0 ? beforeHash.slice(0, qIdx) : beforeHash).replace(/\/+$/, '');
    const queryStr = qIdx >= 0 ? beforeHash.slice(qIdx + 1) : '';
    const atIdx = authority.lastIndexOf('@');
    if (atIdx <= 0) return null;
    const auth = safeUrlDecode(authority.slice(0, atIdx)).trim();
    const hp = parseHostPortWithDefault(authority.slice(atIdx + 1), 443);
    if (!hp) return null;
    const [address, port] = hp;
    const params = parseQueryParams(queryStr);
    const sni = params.sni || params.peer || address;
    const obfsType = (params.obfs || '').trim().toLowerCase();
    const obfsPassword = params['obfs-password'] || params.obfs_password || '';
    const remark = safeUrlDecode(remarkRaw).trim() || `${address}:${port}`;
    const c = detectCountry(remark, address);

    return baseServer({
      id: stableServerId(subId, 'hy2', address, port, auth, sni, obfsType, obfsPassword),
      subscriptionId: subId,
      name: remark,
      protocol: 'Hysteria2',
      address,
      port,
      rawUri,
      countryCode: c.code,
      countryNameFa: c.nameFa,
      flagEmoji: c.flag,
      securitySummary: obfsType === 'salamander' && obfsPassword ? 'QUIC · Salamander' : 'QUIC · TLS',
      uuid: auth,
      network: 'hysteria',
      security: 'tls',
      sni,
      alpn: params.alpn || 'h3',
      allowInsecure: isTruthFlag(params.insecure) || isTruthFlag(params.allowInsecure),
      hysteriaObfsType: obfsType,
      hysteriaObfsPassword: obfsPassword,
      hysteriaPinSha256: params.pinSHA256 || params.pinsha256 || ''
    });
  } catch {
    return null;
  }
}

function parseWireGuard(rawUri, subId) {
  try {
    const body = rawUri.slice(rawUri.indexOf('://') + 3);
    const hashIdx = body.indexOf('#');
    const beforeHash = hashIdx >= 0 ? body.slice(0, hashIdx) : body;
    const remarkRaw = hashIdx >= 0 ? body.slice(hashIdx + 1) : '';
    const qIdx = beforeHash.indexOf('?');
    const authority = (qIdx >= 0 ? beforeHash.slice(0, qIdx) : beforeHash).replace(/\/+$/, '');
    const queryStr = qIdx >= 0 ? beforeHash.slice(qIdx + 1) : '';
    const atIdx = authority.lastIndexOf('@');
    if (atIdx <= 0) return null;
    const privateKey = safeUrlDecode(authority.slice(0, atIdx)).trim();
    const hp = parseHostPort(authority.slice(atIdx + 1));
    if (!hp) return null;
    const [address, port] = hp;
    const rawParams = parseQueryParams(queryStr);
    const params = {};
    for (const [k, v] of Object.entries(rawParams)) params[k.toLowerCase()] = v;
    const publicKey = params.publickey || params.public_key || params.peerpublickey || '';
    if (!privateKey || !publicKey) return null;
    const localAddr = params.address || params.localaddress || params.ip || '172.16.0.2/32';
    const mtu = Math.min(1500, Math.max(1200, parseInt(params.mtu, 10) || 1420));
    const keepAlive = Math.min(120, Math.max(0, parseInt(params.keepalive || params.persistentkeepalive, 10) || 25));
    const remark = safeUrlDecode(remarkRaw).trim() || `${address}:${port}`;
    const c = detectCountry(remark, address);

    return baseServer({
      id: stableServerId(subId, 'wg', address, port, publicKey, localAddr, params.reserved || ''),
      subscriptionId: subId,
      name: remark,
      protocol: 'WireGuard',
      address,
      port,
      rawUri,
      countryCode: c.code,
      countryNameFa: c.nameFa,
      flagEmoji: c.flag,
      securitySummary: 'UDP · Noise',
      uuid: privateKey,
      network: 'udp',
      wireGuardPublicKey: publicKey,
      wireGuardPreSharedKey: params.presharedkey || params.pre_shared_key || params.psk || '',
      wireGuardLocalAddress: localAddr,
      wireGuardReserved: params.reserved || '',
      wireGuardMtu: mtu,
      wireGuardKeepAlive: keepAlive
    });
  } catch {
    return null;
  }
}

function parseWireGuardIni(iniText, subId) {
  try {
    let section = '';
    let privateKey = '';
    let localAddress = '';
    let mtu = 1420;
    let publicKey = '';
    let psk = '';
    let endpoint = '';
    let keepAlive = 25;
    let reserved = '';

    for (const rawLine of iniText.split(/\r?\n/)) {
      const line = rawLine.split('#')[0].trim();
      if (!line) continue;
      if (line.startsWith('[') && line.endsWith(']')) {
        section = line.slice(1, -1).trim().toLowerCase();
        continue;
      }
      const eq = line.indexOf('=');
      if (eq <= 0) continue;
      const k = line.slice(0, eq).trim().toLowerCase();
      const v = line.slice(eq + 1).trim();
      if (section === 'interface') {
        if (k === 'privatekey') privateKey = v;
        else if (k === 'address') localAddress = localAddress ? `${localAddress},${v}` : v;
        else if (k === 'mtu') mtu = Math.min(1500, Math.max(1200, parseInt(v, 10) || 1420));
        else if (k === 'reserved') reserved = v;
      } else if (section === 'peer') {
        if (k === 'publickey') publicKey = v;
        else if (k === 'presharedkey') psk = v;
        else if (k === 'endpoint') endpoint = v;
        else if (k === 'persistentkeepalive') keepAlive = Math.min(120, Math.max(0, parseInt(v, 10) || 25));
        else if (k === 'reserved' && !reserved) reserved = v;
      }
    }

    if (!privateKey || !publicKey || !endpoint) return null;
    const hp = parseHostPort(endpoint);
    if (!hp) return null;
    const [address, port] = hp;
    const c = detectCountry(`WireGuard ${address}`, address);

    return baseServer({
      id: stableServerId(subId, 'wg_ini', address, port, publicKey, localAddress, reserved),
      subscriptionId: subId,
      name: `WireGuard (${address})`,
      protocol: 'WireGuard',
      address,
      port,
      rawUri: iniText,
      countryCode: c.code,
      countryNameFa: c.nameFa,
      flagEmoji: c.flag,
      securitySummary: 'UDP · Noise',
      uuid: privateKey,
      network: 'udp',
      wireGuardPublicKey: publicKey,
      wireGuardPreSharedKey: psk,
      wireGuardLocalAddress: localAddress || '172.16.0.2/32',
      wireGuardReserved: reserved,
      wireGuardMtu: mtu,
      wireGuardKeepAlive: keepAlive
    });
  } catch {
    return null;
  }
}

function parseSocks(rawUri, subId) {
  try {
    const body = rawUri.slice(rawUri.indexOf('://') + 3);
    const hashIdx = body.indexOf('#');
    const beforeHash = hashIdx >= 0 ? body.slice(0, hashIdx) : body;
    const remarkRaw = hashIdx >= 0 ? body.slice(hashIdx + 1) : '';
    const beforeQuery = beforeHash.split('?')[0].replace(/\/+$/, '');
    let username = '';
    let password = '';
    let address;
    let port;

    const atIdx = beforeQuery.lastIndexOf('@');
    if (atIdx > 0) {
      const userRaw = beforeQuery.slice(0, atIdx);
      const decoded = userRaw.includes(':') ? safeUrlDecode(userRaw) : (decodeBase64Flexible(userRaw) || safeUrlDecode(userRaw));
      const colon = decoded.indexOf(':');
      if (colon >= 0) {
        username = decoded.slice(0, colon);
        password = decoded.slice(colon + 1);
      } else {
        username = decoded;
      }
      const hp = parseHostPort(beforeQuery.slice(atIdx + 1));
      if (!hp) return null;
      [address, port] = hp;
    } else {
      const direct = parseHostPort(beforeQuery);
      if (direct) {
        [address, port] = direct;
      } else {
        const decodedFull = decodeBase64Flexible(beforeQuery);
        if (!decodedFull) return null;
        const at2 = decodedFull.lastIndexOf('@');
        if (at2 > 0) {
          const userPart = decodedFull.slice(0, at2);
          const colon = userPart.indexOf(':');
          if (colon >= 0) {
            username = userPart.slice(0, colon);
            password = userPart.slice(colon + 1);
          }
          const hp = parseHostPort(decodedFull.slice(at2 + 1));
          if (!hp) return null;
          [address, port] = hp;
        } else {
          const hp = parseHostPort(decodedFull);
          if (!hp) return null;
          [address, port] = hp;
        }
      }
    }

    const remark = safeUrlDecode(remarkRaw).trim() || `${address}:${port}`;
    const c = detectCountry(remark, address);

    return baseServer({
      id: stableServerId(subId, 'socks', address, port, username, password),
      subscriptionId: subId,
      name: remark,
      protocol: 'SOCKS5',
      address,
      port,
      rawUri,
      countryCode: c.code,
      countryNameFa: c.nameFa,
      flagEmoji: c.flag,
      securitySummary: 'SOCKS5',
      uuid: password,
      username
    });
  } catch {
    return null;
  }
}

function tryParseHttpProxyIfExplicit(rawUri, subId) {
  const lower = String(rawUri || '').toLowerCase();
  if (lower.startsWith('http-proxy://') || lower.startsWith('https-proxy://')) {
    return parseHttpProxy(rawUri, subId);
  }
  if ((lower.startsWith('http://') || lower.startsWith('https://')) && rawUri.includes('@')) {
    const withoutScheme = rawUri.split('://')[1].split('#')[0].split('?')[0];
    if (!withoutScheme.includes('/')) {
      return parseHttpProxy(rawUri, subId);
    }
  }
  return null;
}

function parseHttpProxy(rawUri, subId) {
  try {
    const lower = rawUri.toLowerCase();
    const isTls = lower.startsWith('https-proxy://') || lower.startsWith('https://');
    const body = rawUri.slice(rawUri.indexOf('://') + 3);
    const hashIdx = body.indexOf('#');
    const beforeHash = hashIdx >= 0 ? body.slice(0, hashIdx) : body;
    const remarkRaw = hashIdx >= 0 ? body.slice(hashIdx + 1) : '';
    const authority = beforeHash.split('?')[0].replace(/\/+$/, '');
    let username = '';
    let password = '';
    let hostPortStr = authority;

    const atIdx = authority.lastIndexOf('@');
    if (atIdx > 0) {
      const userPart = safeUrlDecode(authority.slice(0, atIdx));
      const colon = userPart.indexOf(':');
      if (colon >= 0) {
        username = userPart.slice(0, colon);
        password = userPart.slice(colon + 1);
      } else {
        username = userPart;
      }
      hostPortStr = authority.slice(atIdx + 1);
    }

    const hp = parseHostPortWithDefault(hostPortStr, isTls ? 443 : 8080);
    if (!hp) return null;
    const [address, port] = hp;
    const remark = safeUrlDecode(remarkRaw).trim() || `${address}:${port}`;
    const c = detectCountry(remark, address);

    return baseServer({
      id: stableServerId(subId, 'http', address, port, username, password, isTls),
      subscriptionId: subId,
      name: remark,
      protocol: 'HTTP',
      address,
      port,
      rawUri,
      countryCode: c.code,
      countryNameFa: c.nameFa,
      flagEmoji: c.flag,
      securitySummary: isTls ? 'HTTPS' : 'HTTP',
      uuid: password,
      username,
      security: isTls ? 'tls' : 'none',
      sni: isTls ? address : ''
    });
  } catch {
    return null;
  }
}

function extractAddressPortFromOutbound(out) {
  const s = out && out.settings ? out.settings : {};
  if (Array.isArray(s.vnext) && s.vnext[0]?.address) {
    return [s.vnext[0].address, parseInt(s.vnext[0].port, 10) || 443];
  }
  if (Array.isArray(s.servers) && s.servers[0]?.address) {
    return [s.servers[0].address, parseInt(s.servers[0].port, 10) || 443];
  }
  if (s.address) {
    return [s.address, parseInt(s.port, 10) || 443];
  }
  if (Array.isArray(s.peers) && s.peers[0]?.endpoint) {
    const hp = parseHostPort(s.peers[0].endpoint);
    if (hp) return hp;
  }
  return ['xray-json', 443];
}

function parseXrayJsonConfigs(jsonText, subId) {
  try {
    const parsed = JSON.parse(jsonText);
    const items = Array.isArray(parsed) ? parsed : [parsed];
    const ignored = new Set(['freedom', 'blackhole', 'dns', 'loopback']);
    const results = [];

    items.forEach((obj, idx) => {
      if (!obj || typeof obj !== 'object') return;
      let target = null;
      if (Array.isArray(obj.outbounds)) {
        target = obj.outbounds.find((o) => o && typeof o === 'object' && !ignored.has(String(o.protocol || '').toLowerCase()));
      } else if (obj.protocol && !ignored.has(String(obj.protocol).toLowerCase())) {
        target = obj;
      }
      if (!target || !target.protocol) return;
      const protoStr = String(target.protocol).toLowerCase();
      const [address, port] = extractAddressPortFromOutbound(target);
      const remark =
        String(obj.remarks || obj.ps || obj.name || '').trim() ||
        (target.tag && String(target.tag).toLowerCase() !== 'proxy' ? String(target.tag) : '') ||
        (address !== 'xray-json' ? `${protoStr.toUpperCase()} · ${address}` : `Xray JSON #${idx + 1}`);
      const c = detectCountry(remark, address);
      const rawOutbound = JSON.stringify(target);

      results.push(
        baseServer({
          id: stableServerId(subId, 'json', protoStr, address, port, rawOutbound, idx),
          subscriptionId: subId,
          name: remark,
          protocol: 'Xray JSON',
          address,
          port,
          rawUri: rawOutbound,
          countryCode: c.code,
          countryNameFa: c.nameFa,
          flagEmoji: c.flag,
          securitySummary: protoStr.toUpperCase(),
          rawOutboundJson: rawOutbound
        })
      );
    });
    return results;
  } catch {
    return [];
  }
}

function parseSingleUri(rawLine, subId = STANDALONE_SUB_ID) {
  const line = String(rawLine || '').trim();
  const lower = line.toLowerCase();
  if (lower.startsWith('vless://')) return parseVless(line, subId);
  if (lower.startsWith('vmess://')) return parseVmess(line, subId);
  if (lower.startsWith('trojan://')) return parseTrojan(line, subId);
  if (lower.startsWith('ss://')) return parseShadowsocks(line, subId);
  if (lower.startsWith('hysteria2://') || lower.startsWith('hy2://')) return parseHysteria2(line, subId);
  if (lower.startsWith('wireguard://') || lower.startsWith('wg://')) return parseWireGuard(line, subId);
  if (lower.startsWith('socks://') || lower.startsWith('socks5://')) return parseSocks(line, subId);
  if (lower.startsWith('http-proxy://') || lower.startsWith('https-proxy://')) return parseHttpProxy(line, subId);
  return null;
}

function deduplicateIds(configs) {
  const out = [];
  const seen = new Set();
  for (const cfg of configs) {
    let u = cfg;
    let suffix = 2;
    while (seen.has(u.id)) {
      u = { ...cfg, id: `${cfg.id}_${suffix}` };
      suffix++;
    }
    seen.add(u.id);
    out.push(u);
  }
  return out;
}

function splitAndParseLines(text, subId) {
  const results = [];
  for (const raw of String(text || '').split(/\r?\n/)) {
    const line = raw.trim();
    if (!line || line.startsWith('#') || line.startsWith('//')) continue;
    const parsed = parseSingleUri(line, subId) || tryParseHttpProxyIfExplicit(line, subId);
    if (parsed) results.push(parsed);
  }
  return deduplicateIds(results);
}

function parseSubscriptionBody(rawBody, subId) {
  const cleaned = String(rawBody || '').trim().replace(/^\uFEFF/, '');
  if (!cleaned) return [];

  if (cleaned.startsWith('{') || cleaned.startsWith('[')) {
    const jsonConfigs = parseXrayJsonConfigs(cleaned, subId);
    if (jsonConfigs.length > 0) return deduplicateIds(jsonConfigs);
  }

  if (/\[interface\]/i.test(cleaned) && /\[peer\]/i.test(cleaned)) {
    const wg = parseWireGuardIni(cleaned, subId);
    if (wg) return [wg];
  }

  const direct = splitAndParseLines(cleaned, subId);
  if (direct.length > 0) return direct;

  const decoded = (decodeBase64Flexible(cleaned) || '').trim().replace(/^\uFEFF/, '');
  if (decoded) {
    if (decoded.startsWith('{') || decoded.startsWith('[')) {
      const jsonConfigs = parseXrayJsonConfigs(decoded, subId);
      if (jsonConfigs.length > 0) return deduplicateIds(jsonConfigs);
    }
    if (/\[interface\]/i.test(decoded) && /\[peer\]/i.test(decoded)) {
      const wg = parseWireGuardIni(decoded, subId);
      if (wg) return [wg];
    }
    const decodedLines = splitAndParseLines(decoded, subId);
    if (decodedLines.length > 0) return decodedLines;
  }

  return [];
}

function parseSubscriptionHeaders(headers) {
  const lowerMap = {};
  for (const [k, v] of Object.entries(headers || {})) {
    lowerMap[k.toLowerCase()] = Array.isArray(v) ? v[0] : String(v ?? '');
  }

  let uploadBytes = 0;
  let downloadBytes = 0;
  let totalBytes = 0;
  let expireTimestampSeconds = 0;
  let hasQuotaInfo = false;

  const userInfo = lowerMap['subscription-userinfo'];
  if (userInfo) {
    hasQuotaInfo = true;
    for (const part of userInfo.split(';')) {
      const [k, v] = part.trim().split('=');
      if (!k || v === undefined) continue;
      const num = Math.max(0, Math.floor(Number(v.trim()) || 0));
      const lk = k.trim().toLowerCase();
      if (lk === 'upload') uploadBytes = num;
      else if (lk === 'download') downloadBytes = num;
      else if (lk === 'total') totalBytes = num;
      else if (lk === 'expire') expireTimestampSeconds = num;
    }
  }

  let rawTitle = lowerMap['profile-title'] || '';
  if (!rawTitle && lowerMap['content-disposition']) {
    const cd = lowerMap['content-disposition'];
    const m1 = /filename\*=UTF-8''([^;\s]+)/i.exec(cd);
    const m2 = /filename="?([^";]+)"?/i.exec(cd);
    rawTitle = m1 ? safeUrlDecode(m1[1]) : (m2 ? m2[1].trim() : '');
  }
  let title = null;
  if (rawTitle) {
    const t = rawTitle.trim();
    if (t.toLowerCase().startsWith('base64:')) {
      title = (decodeBase64Flexible(t.slice(7).trim()) || '').trim() || null;
    } else {
      title = safeUrlDecode(t).trim() || null;
    }
  }

  const updateIntervalHours = parseInt(lowerMap['profile-update-interval'], 10) || null;
  return {
    title,
    uploadBytes,
    downloadBytes,
    totalBytes,
    hasQuotaInfo,
    expireTimestampSeconds,
    updateIntervalHours: updateIntervalHours ? Math.min(168, Math.max(1, updateIntervalHours)) : null
  };
}

function looksLikeUrlOrDomain(text, subUrl = '') {
  const trimmed = String(text || '').trim();
  if (!trimmed) return true;
  const lower = trimmed.toLowerCase();
  if (lower.includes('://') || lower.includes('www.')) return true;
  try {
    if (subUrl) {
      const u = new URL(subUrl);
      const host = u.hostname.toLowerCase().replace(/^www\./, '');
      if (host && lower.includes(host)) return true;
      const segs = u.pathname.split('/').filter(Boolean);
      const lastSeg = (segs[segs.length - 1] || '').toLowerCase();
      if (lastSeg.length >= 6 && lower === lastSeg) return true;
    }
  } catch {
    // ignore invalid URL
  }
  const domainRegex = /(?:^|[\s/])(?:[a-z0-9-]+\.)+[a-z]{2,12}(?::\d{1,5})?(?:$|[\s/])/i;
  const ipRegex = /(?:\d{1,3}\.){3}\d{1,3}/;
  const rawTokenRegex = /^[0-9a-f_-]{10,}$/i;
  return domainRegex.test(lower) || ipRegex.test(lower) || rawTokenRegex.test(lower);
}

function sanitizeHeaderTitle(rawTitle, subUrl) {
  const clean = String(rawTitle || '').trim();
  if (!clean) return null;
  return looksLikeUrlOrDomain(clean, subUrl) ? null : clean;
}

function nextCleanSubscriptionName(existingNamesSet) {
  if (!existingNamesSet.has('اشتراک من')) return 'اشتراک من';
  let idx = 2;
  while (true) {
    const candidate = `اشتراک ${toPersianDigits(idx)}`;
    if (!existingNamesSet.has(candidate)) return candidate;
    idx++;
  }
}

function parseImportInput(rawInput, standaloneSubId = STANDALONE_SUB_ID) {
  const trimmed = String(rawInput || '').trim();
  if (!trimmed) return { type: 'invalid', reasonFa: 'متن واردشده خالی است.' };
  const lower = trimmed.toLowerCase();

  // Deep links
  if (
    lower.startsWith('sourcvpn://') ||
    lower.startsWith('v2box://') ||
    lower.startsWith('v2rayng://') ||
    lower.startsWith('hiddify://')
  ) {
    try {
      const u = new URL(trimmed);
      const urlParam = u.searchParams.get('url') || u.searchParams.get('sub') || u.searchParams.get('config') || u.searchParams.get('link');
      const nameParam = u.searchParams.get('name') || u.searchParams.get('title') || u.searchParams.get('remark');
      if (urlParam) {
        const d = urlParam.trim();
        if (/^https?:\/\//i.test(d)) {
          return { type: 'subscription', url: d, suggestedName: nameParam || null };
        }
        const direct = parseSubscriptionBody(d, standaloneSubId);
        if (direct.length > 0) return { type: 'configs', configs: direct };
      }
      if (u.hash) {
        const direct = parseSubscriptionBody(safeUrlDecode(u.hash.slice(1)), standaloneSubId);
        if (direct.length > 0) return { type: 'configs', configs: direct };
      }
      return { type: 'invalid', reasonFa: 'لینک ورودی فاقد آدرس اشتراک یا کانفیگ معتبر بود.' };
    } catch {
      return { type: 'invalid', reasonFa: 'ساختار لینک ورودی معتبر نیست.' };
    }
  }

  // Single HTTP(S) URL
  if ((lower.startsWith('http://') || lower.startsWith('https://')) && !trimmed.includes('\n')) {
    const cleanUrl = trimmed.split(/\s+/)[0];
    const asProxy = tryParseHttpProxyIfExplicit(cleanUrl, standaloneSubId);
    if (asProxy) return { type: 'configs', configs: [asProxy] };
    return { type: 'subscription', url: cleanUrl, suggestedName: null };
  }

  // Direct configs (URIs, Base64, WireGuard .conf, Xray JSON)
  const parsedConfigs = parseSubscriptionBody(trimmed, standaloneSubId);
  if (parsedConfigs.length > 0) return { type: 'configs', configs: parsedConfigs };

  // Embedded protocol URIs
  const matches = trimmed.match(/(?:vless|vmess|trojan|ss|hy2|hysteria2|wireguard|wg|socks|socks5|http-proxy|https-proxy):\/\/[^\s]+/gi) || [];
  const extracted = deduplicateIds(
    matches.map((m) => parseSingleUri(m.replace(/[.,)\]>"']+$/, ''), standaloneSubId)).filter(Boolean)
  );
  if (extracted.length > 0) return { type: 'configs', configs: extracted };

  // Embedded http(s) subscription URL
  const urlMatch = /https?:\/\/[^\s]+/i.exec(trimmed);
  if (urlMatch) {
    return { type: 'subscription', url: urlMatch[0].replace(/[.,)\]>"']+$/, ''), suggestedName: null };
  }

  return {
    type: 'invalid',
    reasonFa: 'لینک اشتراک یا کانفیگ معتبر (VLESS / VMess / Trojan / Hysteria2 / WireGuard / Shadowsocks / SOCKS / JSON) شناسایی نشد.'
  };
}

function serializeServerUri(s) {
  if (!s) return '';
  const enc = (v) => encodeURIComponent(String(v || '').trim());
  const fmtHost = (a) => {
    const clean = String(a || '').trim();
    return clean.includes(':') && !clean.startsWith('[') ? `[${clean}]` : clean;
  };
  const buildQuery = (pairs) =>
    pairs
      .filter(([, v]) => v !== undefined && v !== null && String(v).trim() !== '')
      .map(([k, v]) => `${k}=${enc(v)}`)
      .join('&');

  const proto = s.protocol;
  const remark = s.name && String(s.name).trim() ? `#${enc(s.name)}` : '';

  if (proto === 'Xray JSON') {
    return s.rawOutboundJson || s.rawUri || '';
  }

  if (proto === 'VLESS') {
    const net = String(s.network || 'tcp').trim().toLowerCase() || 'tcp';
    const sec = String(s.security || 'none').trim().toLowerCase() || 'none';
    const params = [
      ['encryption', String(s.encryption || 'none').trim() || 'none'],
      ['security', sec],
      ['type', net]
    ];
    if (s.flow) params.push(['flow', s.flow]);
    if (s.headerType && String(s.headerType).toLowerCase() !== 'none') params.push(['headerType', s.headerType]);
    if (s.host) params.push(['host', s.host]);
    if (net === 'grpc') {
      const svc = s.serviceName || String(s.path || '').replace(/^\/+/, '');
      if (svc) params.push(['serviceName', svc]);
      if (s.grpcMode) params.push(['mode', s.grpcMode]);
    } else if (net === 'xhttp' || net === 'splithttp') {
      if (s.path) params.push(['path', s.path]);
      if (s.xhttpMode) params.push(['mode', s.xhttpMode]);
      if (s.xhttpExtra) params.push(['extra', s.xhttpExtra]);
    } else if (net === 'kcp' || net === 'mkcp') {
      if (s.path) params.push(['seed', s.path]);
    } else if (s.path) {
      params.push(['path', s.path]);
    }
    if (sec === 'tls' || sec === 'reality') {
      if (s.sni) params.push(['sni', s.sni]);
      if (s.fingerprint) params.push(['fp', s.fingerprint]);
    }
    if (sec === 'tls') {
      if (s.alpn) params.push(['alpn', s.alpn]);
      if (s.echConfigList) params.push(['ech', s.echConfigList]);
    }
    if (sec === 'reality') {
      if (s.realityPublicKey) params.push(['pbk', s.realityPublicKey]);
      if (s.realityShortId) params.push(['sid', s.realityShortId]);
      if (s.realitySpiderX) params.push(['spx', s.realitySpiderX]);
    }
    return `vless://${enc(s.uuid)}@${fmtHost(s.address)}:${s.port}?${buildQuery(params)}${remark}`;
  }

  if (proto === 'VMess') {
    const net = String(s.network || 'tcp').trim().toLowerCase() || 'tcp';
    const sec = String(s.security || 'none').trim().toLowerCase() || 'none';
    const obj = {
      v: '2',
      ps: String(s.name || '').trim(),
      add: String(s.address || '').trim(),
      port: String(s.port || 443),
      id: String(s.uuid || '').trim(),
      aid: String(s.alterId || 0),
      scy: String(s.encryption || 'auto').trim() || 'auto',
      net,
      type: String(s.headerType || 'none').trim() || 'none',
      host: String(s.host || '').trim(),
      path: net === 'grpc' ? String(s.serviceName || s.path || '').trim() : String(s.path || '').trim(),
      tls: sec === 'tls' ? 'tls' : '',
      sni: String(s.sni || '').trim(),
      alpn: String(s.alpn || '').trim(),
      fp: String(s.fingerprint || '').trim()
    };
    if (s.echConfigList) obj.ech = String(s.echConfigList).trim();
    if (s.xhttpExtra) obj.extra = String(s.xhttpExtra).trim();
    return `vmess://${Buffer.from(JSON.stringify(obj), 'utf8').toString('base64')}`;
  }

  if (proto === 'Trojan') {
    const net = String(s.network || 'tcp').trim().toLowerCase() || 'tcp';
    const sec = String(s.security || 'tls').trim().toLowerCase() || 'tls';
    const params = [
      ['security', sec],
      ['type', net]
    ];
    if (s.headerType && String(s.headerType).toLowerCase() !== 'none') params.push(['headerType', s.headerType]);
    if (s.host) params.push(['host', s.host]);
    if (net === 'grpc') {
      const svc = s.serviceName || String(s.path || '').replace(/^\/+/, '');
      if (svc) params.push(['serviceName', svc]);
      if (s.grpcMode) params.push(['mode', s.grpcMode]);
    } else if (s.path) {
      params.push(['path', s.path]);
    }
    if (sec === 'tls' || sec === 'reality') {
      if (s.sni) params.push(['sni', s.sni]);
      if (s.fingerprint) params.push(['fp', s.fingerprint]);
    }
    if (sec === 'tls') {
      if (s.alpn) params.push(['alpn', s.alpn]);
      if (s.echConfigList) params.push(['ech', s.echConfigList]);
    }
    if (sec === 'reality') {
      if (s.realityPublicKey) params.push(['pbk', s.realityPublicKey]);
      if (s.realityShortId) params.push(['sid', s.realityShortId]);
      if (s.realitySpiderX) params.push(['spx', s.realitySpiderX]);
    }
    return `trojan://${enc(s.uuid)}@${fmtHost(s.address)}:${s.port}?${buildQuery(params)}${remark}`;
  }

  if (proto === 'Shadowsocks') {
    const method = String(s.shadowsocksMethod || 'chacha20-ietf-poly1305').trim();
    const userInfo = Buffer.from(`${method}:${String(s.uuid || '').trim()}`, 'utf8')
      .toString('base64')
      .replace(/\+/g, '-')
      .replace(/\//g, '_')
      .replace(/=+$/, '');
    return `ss://${userInfo}@${fmtHost(s.address)}:${s.port}${remark}`;
  }

  if (proto === 'Hysteria2') {
    const params = [];
    if (s.sni) params.push(['sni', s.sni]);
    if (s.alpn) params.push(['alpn', s.alpn]);
    if (s.hysteriaObfsType) {
      params.push(['obfs', s.hysteriaObfsType]);
      if (s.hysteriaObfsPassword) params.push(['obfs-password', s.hysteriaObfsPassword]);
    }
    if (s.hysteriaPinSha256) params.push(['pinSHA256', s.hysteriaPinSha256]);
    const q = buildQuery(params);
    return `hysteria2://${enc(s.uuid)}@${fmtHost(s.address)}:${s.port}/${q ? `?${q}` : ''}${remark}`;
  }

  if (proto === 'WireGuard') {
    const params = [];
    if (s.wireGuardPublicKey) params.push(['publickey', s.wireGuardPublicKey]);
    if (s.wireGuardPreSharedKey) params.push(['presharedkey', s.wireGuardPreSharedKey]);
    if (s.wireGuardLocalAddress) params.push(['address', s.wireGuardLocalAddress]);
    if (s.wireGuardReserved) params.push(['reserved', s.wireGuardReserved]);
    if (s.wireGuardMtu >= 1200 && s.wireGuardMtu <= 1500) params.push(['mtu', String(s.wireGuardMtu)]);
    const q = buildQuery(params);
    return `wireguard://${enc(s.uuid)}@${fmtHost(s.address)}:${s.port}/${q ? `?${q}` : ''}${remark}`;
  }

  if (proto === 'SOCKS5') {
    const auth = s.username || s.uuid ? `${enc(s.username)}:${enc(s.uuid)}@` : '';
    return `socks5://${auth}${fmtHost(s.address)}:${s.port}${remark}`;
  }

  if (proto === 'HTTP') {
    const scheme = String(s.security || '').toLowerCase() === 'tls' ? 'https-proxy' : 'http-proxy';
    const auth = s.username || s.uuid ? `${enc(s.username)}:${enc(s.uuid)}@` : '';
    return `${scheme}://${auth}${fmtHost(s.address)}:${s.port}${remark}`;
  }

  return s.rawUri || '';
}

module.exports = {
  STANDALONE_SUB_ID,
  detectCountry,
  countryByCode,
  buildSecuritySummary,
  serializeServerUri,
  normalizeSubscriptionUrl,
  parseImportInput,
  parseSubscriptionBody,
  parseSubscriptionHeaders,
  parseSingleUri,
  looksLikeUrlOrDomain,
  sanitizeHeaderTitle,
  nextCleanSubscriptionName
};
