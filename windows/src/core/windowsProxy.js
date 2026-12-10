'use strict';

const os = require('os');
const path = require('path');
const { execFile, execFileSync } = require('child_process');

const REG_KEY = 'HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Internet Settings';
const PROXY_OVERRIDE =
  'localhost;127.*;10.*;172.16.*;172.17.*;172.18.*;172.19.*;172.20.*;172.21.*;172.22.*;172.23.*;172.24.*;172.25.*;172.26.*;172.27.*;172.28.*;172.29.*;172.30.*;172.31.*;192.168.*;*.local;<local>';

let previousProxySnapshot = null;
let proxyAppliedByApp = false;

function runExec(cmd, args, timeout = 8000) {
  return new Promise((resolve) => {
    execFile(cmd, args, { windowsHide: true, timeout }, (err, stdout, stderr) => {
      resolve({ ok: !err, stdout: String(stdout || '').trim(), stderr: String(stderr || '').trim() });
    });
  });
}

function runExecSync(cmd, args, timeout = 5000) {
  try {
    execFileSync(cmd, args, { windowsHide: true, timeout });
    return true;
  } catch {
    return false;
  }
}

const NOTIFY_WININET_PS = `
try {
Add-Type -TypeDefinition @"
using System;
using System.Runtime.InteropServices;
public class WinInetNotify {
    [DllImport("wininet.dll", SetLastError = true)]
    public static extern bool InternetSetOption(IntPtr hInternet, int dwOption, IntPtr lpBuffer, int lpdwBufferLength);
}
"@
[WinInetNotify]::InternetSetOption([IntPtr]::Zero, 39, [IntPtr]::Zero, 0) | Out-Null
[WinInetNotify]::InternetSetOption([IntPtr]::Zero, 37, [IntPtr]::Zero, 0) | Out-Null
} catch {}
`;

function notifyWinInetAsync() {
  if (process.platform !== 'win32') return;
  runExec('powershell.exe', ['-NoProfile', '-NonInteractive', '-ExecutionPolicy', 'Bypass', '-Command', NOTIFY_WININET_PS], 6000);
}

function notifyWinInetSync() {
  if (process.platform !== 'win32') return;
  runExecSync('powershell.exe', ['-NoProfile', '-NonInteractive', '-ExecutionPolicy', 'Bypass', '-Command', NOTIFY_WININET_PS], 4000);
}

/**
 * Fast, universal Administrator check across all Windows editions (Home, Pro, Enterprise, LTSC, Server, x86/x64).
 */
async function isRunningAsAdmin() {
  if (process.platform !== 'win32') return false;
  const netRes = await runExec('net.exe', ['session'], 3000);
  if (netRes.ok) return true;
  const psRes = await runExec(
    'powershell.exe',
    [
      '-NoProfile',
      '-NonInteractive',
      '-Command',
      '([Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()).IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)'
    ],
    5000
  );
  return psRes.stdout.toLowerCase() === 'true';
}

function relaunchAsAdmin(exePath, extraArgs = []) {
  if (process.platform !== 'win32') return Promise.resolve({ ok: false, error: 'unsupported-platform' });
  const targetExe = String(exePath || '').trim();
  if (!targetExe) return Promise.resolve({ ok: false, error: 'missing-exe' });
  const workDir = path.dirname(targetExe);
  const esc = (s) => String(s).replace(/'/g, "''");
  const argPart =
    extraArgs.length > 0
      ? ` -ArgumentList @(${extraArgs.map((a) => `'${esc(a)}'`).join(',')})`
      : '';
  // UTF-16LE Base64 -EncodedCommand prevents OEM codepage mangling on Persian/Unicode paths and spaces
  const psScript = `$ErrorActionPreference = 'Stop'; Start-Process -FilePath '${esc(targetExe)}' -WorkingDirectory '${esc(workDir)}'${argPart} -Verb RunAs`;
  const encoded = Buffer.from(psScript, 'utf16le').toString('base64');
  return new Promise((resolve) => {
    execFile(
      'powershell.exe',
      ['-NoProfile', '-NonInteractive', '-ExecutionPolicy', 'Bypass', '-EncodedCommand', encoded],
      { windowsHide: true, timeout: 60000 },
      (err, _stdout, stderr) => {
        if (err) {
          resolve({ ok: false, error: String(stderr || err.message || 'uac-failed').trim() });
        } else {
          resolve({ ok: true });
        }
      }
    );
  });
}

async function regQueryValue(valueName) {
  const res = await runExec('reg.exe', ['query', REG_KEY, '/v', valueName], 4000);
  if (!res.ok || !res.stdout) return null;
  const m = new RegExp(`${valueName}\\s+REG_\\w+\\s+(.*)`, 'i').exec(res.stdout);
  return m ? m[1].trim() : null;
}

async function readCurrentProxyState() {
  const [enableRaw, serverRaw, overrideRaw] = await Promise.all([
    regQueryValue('ProxyEnable'),
    regQueryValue('ProxyServer'),
    regQueryValue('ProxyOverride')
  ]);
  const enableNum = enableRaw ? parseInt(enableRaw, enableRaw.startsWith('0x') ? 16 : 10) : 0;
  return {
    ProxyEnable: enableNum ? 1 : 0,
    ProxyServer: serverRaw || '',
    ProxyOverride: overrideRaw || ''
  };
}

function isOurLocalProxy(proxyServer, httpPort = 10809) {
  const s = String(proxyServer || '').trim();
  return (
    s.startsWith(`127.0.0.1:${httpPort}`) ||
    s.startsWith('127.0.0.1:10809') ||
    s.startsWith('127.0.0.1:10829')
  );
}

async function enableSystemProxy(httpPort = 10809) {
  if (process.platform !== 'win32') return true;
  if (!proxyAppliedByApp) {
    const snap = await readCurrentProxyState();
    if (!(snap.ProxyEnable === 1 && isOurLocalProxy(snap.ProxyServer, httpPort))) {
      previousProxySnapshot = snap;
    } else {
      previousProxySnapshot = { ProxyEnable: 0, ProxyServer: '', ProxyOverride: '' };
    }
  }
  const serverStr = `127.0.0.1:${httpPort}`;
  const r1 = await runExec('reg.exe', ['add', REG_KEY, '/v', 'ProxyEnable', '/t', 'REG_DWORD', '/d', '1', '/f']);
  const r2 = await runExec('reg.exe', ['add', REG_KEY, '/v', 'ProxyServer', '/t', 'REG_SZ', '/d', serverStr, '/f']);
  await runExec('reg.exe', ['add', REG_KEY, '/v', 'ProxyOverride', '/t', 'REG_SZ', '/d', PROXY_OVERRIDE, '/f']);
  notifyWinInetAsync();
  proxyAppliedByApp = true;
  return r1.ok && r2.ok;
}

async function disableSystemProxy() {
  if (process.platform !== 'win32' || !proxyAppliedByApp) return true;
  const snap = previousProxySnapshot || { ProxyEnable: 0, ProxyServer: '', ProxyOverride: '' };
  await runExec('reg.exe', ['add', REG_KEY, '/v', 'ProxyEnable', '/t', 'REG_DWORD', '/d', snap.ProxyEnable ? '1' : '0', '/f']);
  if (snap.ProxyServer) {
    await runExec('reg.exe', ['add', REG_KEY, '/v', 'ProxyServer', '/t', 'REG_SZ', '/d', snap.ProxyServer, '/f']);
  } else {
    await runExec('reg.exe', ['delete', REG_KEY, '/v', 'ProxyServer', '/f']);
  }
  if (snap.ProxyOverride) {
    await runExec('reg.exe', ['add', REG_KEY, '/v', 'ProxyOverride', '/t', 'REG_SZ', '/d', snap.ProxyOverride, '/f']);
  }
  notifyWinInetAsync();
  proxyAppliedByApp = false;
  previousProxySnapshot = null;
  return true;
}

function disableSystemProxySync() {
  if (process.platform !== 'win32' || !proxyAppliedByApp) return;
  const snap = previousProxySnapshot || { ProxyEnable: 0, ProxyServer: '', ProxyOverride: '' };
  runExecSync('reg.exe', ['add', REG_KEY, '/v', 'ProxyEnable', '/t', 'REG_DWORD', '/d', snap.ProxyEnable ? '1' : '0', '/f']);
  if (snap.ProxyServer) {
    runExecSync('reg.exe', ['add', REG_KEY, '/v', 'ProxyServer', '/t', 'REG_SZ', '/d', snap.ProxyServer, '/f']);
  } else {
    runExecSync('reg.exe', ['delete', REG_KEY, '/v', 'ProxyServer', '/f']);
  }
  if (snap.ProxyOverride) {
    runExecSync('reg.exe', ['add', REG_KEY, '/v', 'ProxyOverride', '/t', 'REG_SZ', '/d', snap.ProxyOverride, '/f']);
  }
  notifyWinInetSync();
  proxyAppliedByApp = false;
  previousProxySnapshot = null;
}

async function cleanupStaleProxyOnStartup(httpPort = 10809) {
  if (process.platform !== 'win32') return;
  const snap = await readCurrentProxyState();
  if (snap.ProxyEnable === 1 && isOurLocalProxy(snap.ProxyServer, httpPort)) {
    previousProxySnapshot = { ProxyEnable: 0, ProxyServer: '', ProxyOverride: '' };
    proxyAppliedByApp = true;
    await disableSystemProxy();
  }
}

function isPrivateIpv4(ip) {
  const parts = String(ip || '').split('.').map(Number);
  if (parts.length !== 4 || parts.some((n) => !Number.isInteger(n) || n < 0 || n > 255)) return false;
  return parts[0] === 10 || (parts[0] === 192 && parts[1] === 168) || (parts[0] === 172 && parts[1] >= 16 && parts[1] <= 31);
}

/**
 * Discovers active local Hotspot, Wi-Fi, and Ethernet IPv4 addresses on Windows
 * (filtering out loopback, link-local, Wintun/SourcVPN TUN adapters, and virtual WSL/Docker ranges where possible).
 */
function detectLocalLanAddresses() {
  const results = [];
  try {
    const map = os.networkInterfaces();
    for (const [ifaceName, list] of Object.entries(map || {})) {
      const lower = String(ifaceName || '').toLowerCase();
      if (
        lower.includes('sourcvpn') ||
        lower.includes('wintun') ||
        lower.includes('loopback') ||
        lower.includes('vethernet (wsl') ||
        lower.includes('tailscale') ||
        lower.includes('zerotier')
      ) {
        continue;
      }
      for (const info of list || []) {
        if (!info || info.internal) continue;
        const fam = info.family === 'IPv4' || info.family === 4;
        if (!fam) continue;
        const ip = String(info.address || '').trim();
        if (!isPrivateIpv4(ip)) continue;
        if (ip.startsWith('172.19.0.')) continue; // skip our own TUN gateway

        let kind = 'LAN';
        if (ip.startsWith('192.168.137.') || lower.includes('local area connection*') || lower.includes('hotspot')) {
          kind = 'HOTSPOT';
        } else if (lower.includes('wi-fi') || lower.includes('wifi') || lower.includes('wireless') || lower.includes('wlan')) {
          kind = 'WIFI';
        } else if (lower.includes('ethernet')) {
          kind = 'ETHERNET';
        }
        results.push({ ip, interfaceName: ifaceName, kind });
      }
    }
  } catch {
    // ignore
  }
  const order = { HOTSPOT: 0, WIFI: 1, ETHERNET: 2, LAN: 3 };
  const seen = new Set();
  return results
    .filter((r) => {
      if (seen.has(r.ip)) return false;
      seen.add(r.ip);
      return true;
    })
    .sort((a, b) => (order[a.kind] ?? 9) - (order[b.kind] ?? 9));
}

async function allowLanProxyFirewallRules(httpPort = 10809, socksPort = 10808) {
  if (process.platform !== 'win32') return { ok: true };
  // Delete old rule if present, then add clean inbound rules on Private profile only
  await runExec('netsh.exe', ['advfirewall', 'firewall', 'delete', 'rule', 'name=SourcVPN LAN Proxy'], 5000);
  const res = await runExec(
    'netsh.exe',
    [
      'advfirewall',
      'firewall',
      'add',
      'rule',
      'name=SourcVPN LAN Proxy',
      'dir=in',
      'action=allow',
      'protocol=TCP',
      `localport=${httpPort},${socksPort}`,
      'profile=private'
    ],
    8000
  );
  return { ok: res.ok, stdout: res.stdout, stderr: res.stderr };
}

module.exports = {
  isRunningAsAdmin,
  relaunchAsAdmin,
  enableSystemProxy,
  disableSystemProxy,
  disableSystemProxySync,
  cleanupStaleProxyOnStartup,
  detectLocalLanAddresses,
  allowLanProxyFirewallRules
};
