'use strict';

const assert = require('assert');
const fs = require('fs');
const net = require('net');
const os = require('os');
const path = require('path');
const { spawnSync } = require('child_process');

const parser = require('../src/core/configParser');
const builder = require('../src/core/xrayConfigBuilder');
const { LanShareRelay } = require('../src/core/lanShareRelay');
const jalali = require('../src/core/jalali');
const updateChecker = require('../src/core/updateChecker');
const { evaluateQualityRating } = require('../src/core/speedTest');
const windowsProxy = require('../src/core/windowsProxy');
const qrcodeGenerator = require('qrcode-generator');
const { DEFAULT_SETTINGS } = require('../src/core/store');

const XRAY_X64 = path.join(__dirname, '..', 'resources', 'bin', 'x64', 'xray.exe');
const XRAY_IA32 = path.join(__dirname, '..', 'resources', 'bin', 'ia32', 'xray.exe');
const SHARED_ASSETS = path.join(__dirname, '..', 'resources', 'bin', 'shared');

function verifyWithXrayCore(label, configObj, xrayPath = XRAY_X64) {
  const tmpFile = path.join(os.tmpdir(), `sourcvpn_test_${Date.now()}_${Math.random().toString(16).slice(2)}.json`);
  fs.writeFileSync(tmpFile, JSON.stringify(configObj, null, 2), 'utf8');
  try {
    const res = spawnSync(xrayPath, ['run', '-test', '-c', tmpFile], {
      cwd: path.dirname(xrayPath),
      env: { ...process.env, XRAY_LOCATION_ASSET: SHARED_ASSETS },
      encoding: 'utf8',
      timeout: 12000
    });
    assert.strictEqual(res.status, 0, `${label} failed Xray -test:\n${res.stdout}\n${res.stderr}`);
    console.log(`  [PASS] Xray -test: ${label}`);
  } finally {
    try { fs.unlinkSync(tmpFile); } catch {}
  }
}

console.log('Running SourcVPN Windows Core Verification Suite...');

// 1. Default Static IP must be OFF
assert.strictEqual(DEFAULT_SETTINGS.staticIpAutoReconnect, false, 'Static IP must default to false');
console.log('  [PASS] Default Static IP is OFF');

// 2. Clean subscription naming (never leaks domain/URL)
assert.strictEqual(parser.sanitizeHeaderTitle('اشتراک sub.example.ir', 'https://sub.example.ir:2096/sub/a1b2c3d4-e5f6-78'), null);
assert.strictEqual(parser.sanitizeHeaderTitle('a1b2c3d4-e5f6-78', 'https://sub.example.ir:2096/sub/a1b2c3d4-e5f6-78'), null);
assert.strictEqual(parser.sanitizeHeaderTitle('سرویس ویژه', 'https://sub.example.ir:2096/sub/a1b2c3d4-e5f6-78'), 'سرویس ویژه');
assert.strictEqual(parser.nextCleanSubscriptionName(new Set()), 'اشتراک من');
assert.strictEqual(parser.nextCleanSubscriptionName(new Set(['اشتراک من'])), 'اشتراک ۲');
console.log('  [PASS] Subscription naming strips URLs/domains/tokens');

// 3. Jalali + LTR speed formatting
const nowruz = jalali.gregorianToJalali(2026, 3, 21);
assert.deepStrictEqual(nowruz, { year: 1405, month: 1, day: 1 });
assert.ok(jalali.formatSpeed(615).startsWith('\u2066') && jalali.formatSpeed(615).endsWith('\u2069'));
console.log('  [PASS] Jalali calendar & LTR-isolated speed formatting');

// 4. Parse & validate EVERY protocol directly against real xray.exe -test!
const samples = [
  ['VLESS REALITY Vision', 'vless://11111111-2222-3333-4444-555555555555@de.example.com:443?type=tcp&security=reality&pbk=AbCdEfGhIjKlMnOpQrStUvWxYz0123456789abcdefg&fp=chrome&sni=www.google.com&sid=6ba85179e30d4fc2&flow=xtls-rprx-vision#DE'],
  ['VLESS Plain WS (empty security)', 'vless://11111111-2222-3333-4444-555555555555@plain.example.ir:6060?path=%2F&security=&encryption=none&host=plain.example.ir&type=ws#DE-WS-Plain'],
  ['VLESS XHTTP TLS', 'vless://11111111-2222-3333-4444-555555555555@xhttp.example.com:443?type=xhttp&security=tls&sni=xhttp.example.com&path=/x&mode=auto#XHTTP'],
  ['VMess WS TLS', 'vmess://' + Buffer.from(JSON.stringify({ v: '2', ps: 'NL WS', add: 'nl.example.com', port: '443', id: 'aaaaaaaa-bbbb-cccc-dddd-eeeeeeeeeeee', aid: '0', scy: 'auto', net: 'ws', type: 'none', host: 'nl.example.com', path: '/ws', tls: 'tls', sni: 'nl.example.com' })).toString('base64')],
  ['Trojan gRPC TLS', 'trojan://myPass123@ch.example.com:443?type=grpc&security=tls&sni=ch.example.com&serviceName=grpc1#CH'],
  ['Trojan Plain TCP', 'trojan://myPass123@plain-tr.example.ir:8080?type=tcp&security=none#TR-Plain'],
  ['Shadowsocks AEAD', 'ss://' + Buffer.from('chacha20-ietf-poly1305:sspass123').toString('base64') + '@ss.example.com:8388#SS'],
  ['Hysteria2 + Salamander', 'hy2://hy2pass@hy2.example.com:8443/?sni=hy2.example.com&insecure=1&obfs=salamander&obfs-password=obfs123&alpn=h3#HY2'],
  ['WireGuard URI', 'wireguard://eF1x6b0g6N3hS5bC2tV8yU7iO9pA1sD3fG5hJ7kL9mM=@wg.example.com:51820?publickey=aB1cD2eF3gH4iJ5kL6mN7oP8qR9sT0uV1wX2yZ3aB4c=&address=172.16.0.2/32&reserved=1,2,3&mtu=1280#WG'],
  ['SOCKS5 Auth', 'socks5://alice:secret@10.20.30.40:1080#Socks'],
  ['HTTPS Proxy', 'https-proxy://bob:pass@proxy.example.com:8443#HttpsProxy']
];

for (const [label, uri] of samples) {
  const srv = parser.parseSingleUri(uri, 'sub_test');
  assert.ok(srv, `Failed to parse ${label}`);
  const cfgSys = builder.buildWindowsVpnConfig(srv, { ...DEFAULT_SETTINGS, connectionMode: 'system_proxy' });
  verifyWithXrayCore(`${label} (System Proxy)`, cfgSys);
  const cfgTun = builder.buildWindowsVpnConfig(srv, { ...DEFAULT_SETTINGS, connectionMode: 'tun' });
  verifyWithXrayCore(`${label} (Native TUN)`, cfgTun);
}

// 5. WireGuard INI & Custom Xray JSON
const wgIni = `[Interface]\nPrivateKey = eF1x6b0g6N3hS5bC2tV8yU7iO9pA1sD3fG5hJ7kL9mM=\nAddress = 10.7.0.2/32\n[Peer]\nPublicKey = aB1cD2eF3gH4iJ5kL6mN7oP8qR9sT0uV1wX2yZ3aB4c=\nEndpoint = 1.2.3.4:51820`;
const wgIniRes = parser.parseImportInput(wgIni);
assert.strictEqual(wgIniRes.type, 'configs');
verifyWithXrayCore('WireGuard INI (.conf)', builder.buildWindowsVpnConfig(wgIniRes.configs[0], DEFAULT_SETTINGS));

const rawJson = JSON.stringify({
  remarks: 'Custom Xray',
  outbounds: [
    {
      protocol: 'vless',
      settings: { vnext: [{ address: 'json.example.com', port: 443, users: [{ id: '11111111-1111-1111-1111-111111111111', encryption: 'none' }] }] },
      streamSettings: { network: 'tcp', security: 'tls', tlsSettings: { serverName: 'json.example.com' } }
    }
  ]
});
const jsonRes = parser.parseImportInput(rawJson);
assert.strictEqual(jsonRes.type, 'configs');
verifyWithXrayCore('Raw Xray JSON (x64)', builder.buildWindowsVpnConfig(jsonRes.configs[0], DEFAULT_SETTINGS), XRAY_X64);
verifyWithXrayCore('Raw Xray JSON (ia32 32-bit)', builder.buildWindowsVpnConfig(jsonRes.configs[0], DEFAULT_SETTINGS), XRAY_IA32);
verifyWithXrayCore('TUN Mode (ia32 32-bit)', builder.buildWindowsVpnConfig(jsonRes.configs[0], { ...DEFAULT_SETTINGS, connectionMode: 'tun' }), XRAY_IA32);

const plainVlessSrv = parser.parseSingleUri('vless://11111111-2222-3333-4444-555555555555@plain.example.ir:6060?path=%2F&security=&encryption=none&host=plain.example.ir&type=ws#DE-WS-Plain', 'sub_test');
verifyWithXrayCore('VLESS Plain WS Probe Config', builder.buildProbeConfig(plainVlessSrv, DEFAULT_SETTINGS, 19876), XRAY_X64);
verifyWithXrayCore('VLESS Plain WS (ia32 32-bit)', builder.buildWindowsVpnConfig(plainVlessSrv, DEFAULT_SETTINGS), XRAY_IA32);

// 6. URI Serializer + UTF-8 QR generation + GitHub semver comparator
const editedSrv = { ...plainVlessSrv, name: 'آلمان ویژه', address: 'edited.example.ir', port: 8443, path: '/v34' };
const serializedUri = parser.serializeServerUri(editedSrv);
const reparsedSrv = parser.parseSingleUri(serializedUri, 'sub_test');
assert.strictEqual(reparsedSrv.name, 'آلمان ویژه');
assert.strictEqual(reparsedSrv.address, 'edited.example.ir');
assert.strictEqual(reparsedSrv.port, 8443);
assert.strictEqual(reparsedSrv.path, '/v34');
if (qrcodeGenerator.stringToBytesFuncs && qrcodeGenerator.stringToBytesFuncs['UTF-8']) {
  qrcodeGenerator.stringToBytes = qrcodeGenerator.stringToBytesFuncs['UTF-8'];
}
const qr = qrcodeGenerator(0, 'M');
qr.addData(serializedUri, 'Byte');
qr.make();
assert.ok(qr.createSvgTag({ scalable: true }).includes('<svg'));
assert.strictEqual(updateChecker.isNewerVersion('v3.6.0', '3.5.0'), true);
assert.strictEqual(updateChecker.isNewerVersion('v3.5.0', '3.5.0'), false);
assert.strictEqual(updateChecker.isNewerVersion('v3.4.9', '3.5.0'), false);
console.log('  [PASS] URI Serializer round-trip, UTF-8 QR SVG & GitHub semver checker');

// 7. v3.6.1 features: Internal loopback Xray ports for metered LAN relay, LAN IP detector, Speed Quality Rating
assert.strictEqual(DEFAULT_SETTINGS.lanProxyShareEnabled, false, 'LAN proxy share must default to false');
assert.strictEqual(DEFAULT_SETTINGS.language, 'fa', 'Default language must be fa');
const defaultCfg = builder.buildWindowsVpnConfig(plainVlessSrv, { ...DEFAULT_SETTINGS, lanProxyShareEnabled: false });
assert.strictEqual(defaultCfg.inbounds[0].listen, '127.0.0.1');
assert.strictEqual(defaultCfg.inbounds[0].port, builder.LOCAL_SOCKS_PORT);
assert.strictEqual(defaultCfg.inbounds[1].port, builder.LOCAL_HTTP_PORT);

const lanCfg = builder.buildWindowsVpnConfig(plainVlessSrv, { ...DEFAULT_SETTINGS, lanProxyShareEnabled: true });
assert.strictEqual(lanCfg.inbounds[0].listen, '127.0.0.1');
assert.strictEqual(lanCfg.inbounds[0].port, builder.INTERNAL_SOCKS_PORT);
assert.strictEqual(lanCfg.inbounds[1].listen, '127.0.0.1');
assert.strictEqual(lanCfg.inbounds[1].port, builder.INTERNAL_HTTP_PORT);
verifyWithXrayCore('LAN Proxy Share (internal loopback ports 10828/10829)', lanCfg, XRAY_X64);
assert.ok(Array.isArray(windowsProxy.detectLocalLanAddresses()), 'detectLocalLanAddresses must return array');
assert.strictEqual(evaluateQualityRating(40, 120, 20), 'EXCELLENT');
assert.strictEqual(evaluateQualityRating(15, 290, 45), 'GOOD');
assert.strictEqual(evaluateQualityRating(5, 450, 90), 'FAIR');
assert.strictEqual(evaluateQualityRating(1.5, 700, 150), 'WEAK');
console.log('  [PASS] v3.6.1 LAN Proxy Share ports, LAN IP detector & Speed Quality Rating');

// 8. Metered LAN Share Relay live TCP forwarding & byte metering test
(async () => {
  const echoSrv = net.createServer((sock) => {
    sock.once('data', () => {
      sock.end(Buffer.alloc(300, 0x42));
    });
  });
  await new Promise((resolve) => echoSrv.listen(0, '127.0.0.1', resolve));
  const echoPort = echoSrv.address().port;

  const relay = new LanShareRelay();
  try {
    const started = await relay.start(0, echoPort, 0, echoPort, { meterLoopbackForTest: true });
    assert.strictEqual(started.ok, true, 'LanShareRelay failed to start');

    const received = await new Promise((resolve, reject) => {
      const chunks = [];
      const client = net.createConnection({ host: '127.0.0.1', port: started.httpPort }, () => {
        client.end(Buffer.alloc(150, 0x41));
      });
      client.on('data', (c) => chunks.push(c));
      client.on('end', () => resolve(Buffer.concat(chunks)));
      client.on('error', reject);
    });

    assert.strictEqual(received.length, 300, 'Expected 300 echoed bytes');
    await new Promise((r) => setTimeout(r, 150));

    const stats = relay.getStats();
    assert.strictEqual(stats.isRelayRunning, true);
    assert.strictEqual(stats.clients.length, 1);
    assert.strictEqual(stats.clients[0].ip, '127.0.0.1');
    assert.strictEqual(stats.clients[0].protocolLabel, 'HTTP');
    assert.strictEqual(stats.totalUploadBytes, 150);
    assert.strictEqual(stats.totalDownloadBytes, 300);

    relay.resetStats();
    const afterReset = relay.getStats();
    assert.strictEqual(afterReset.totalUploadBytes, 0);
    assert.strictEqual(afterReset.totalDownloadBytes, 0);
    console.log('  [PASS] v3.6.1 Metered LAN Share Relay (TCP pipe, client IP, exact upload/download bytes & reset)');
    console.log('ALL WINDOWS CORE & XRAY (x64 + ia32) TESTS PASSED!');
  } finally {
    await relay.stop();
    await new Promise((resolve) => echoSrv.close(resolve));
  }
})().catch((err) => {
  console.error(err);
  process.exit(1);
});
