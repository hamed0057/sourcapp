'use strict';

const { execFile, execFileSync, spawn } = require('child_process');
const path = require('path');

const REG_KEY = 'HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Internet Settings';
const PROXY_OVERRIDE = 'localhost;127.*;10.*;172.16.*;172.17.*;172.18.*;172.19.*;172.20.*;172.21.*;172.22.*;172.23.*;172.24.*;172.25.*;172.26.*;172.27.*;172.28.*;172.29.*;172.30.*;172.31.*;192.168.*;*.local;<local>';

let previousProxySnapshot = null;
let proxyAppliedByApp = false;

function runPowerShell(script) {
  return new Promise((resolve) => {
    execFile(
      'powershell.exe',
      ['-NoProfile', '-NonInteractive', '-ExecutionPolicy', 'Bypass', '-Command', script],
      { windowsHide: true, timeout: 10000 },
      (err, stdout, stderr) => {
        resolve({ ok: !err, stdout: String(stdout || '').trim(), stderr: String(stderr || '').trim() });
      }
    );
  });
}

function runPowerShellSync(script) {
  try {
    execFileSync(
      'powershell.exe',
      ['-NoProfile', '-NonInteractive', '-ExecutionPolicy', 'Bypass', '-Command', script],
      { windowsHide: true, timeout: 6000 }
    );
    return true;
  } catch {
    return false;
  }
}

const NOTIFY_WININET_PS = `
Add-Type -TypeDefinition @"
using System;
using System.Runtime.InteropServices;
public class WinInetHelper {
    [DllImport("wininet.dll", SetLastError = true)]
    public static extern bool InternetSetOption(IntPtr hInternet, int dwOption, IntPtr lpBuffer, int lpdwBufferLength);
}
"@
[WinInetHelper]::InternetSetOption([IntPtr]::Zero, 39, [IntPtr]::Zero, 0) | Out-Null
[WinInetHelper]::InternetSetOption([IntPtr]::Zero, 37, [IntPtr]::Zero, 0) | Out-Null
`;

async function isRunningAsAdmin() {
  if (process.platform !== 'win32') return false;
  const res = await runPowerShell(
    '([Security.Principal.WindowsPrincipal][Security.Principal.WindowsIdentity]::GetCurrent()).IsInRole([Security.Principal.WindowsBuiltInRole]::Administrator)'
  );
  return res.stdout.toLowerCase() === 'true';
}

function relaunchAsAdmin(exePath, extraArgs = []) {
  if (process.platform !== 'win32') return false;
  const escapedExe = String(exePath).replace(/'/g, "''");
  const argList = extraArgs.length > 0
    ? ` -ArgumentList '${extraArgs.map((a) => String(a).replace(/'/g, "''")).join("','")}'`
    : '';
  const ps = `Start-Process -FilePath '${escapedExe}'${argList} -Verb RunAs`;
  try {
    spawn('powershell.exe', ['-NoProfile', '-NonInteractive', '-ExecutionPolicy', 'Bypass', '-Command', ps], {
      detached: true,
      stdio: 'ignore',
      windowsHide: true
    }).unref();
    return true;
  } catch {
    return false;
  }
}

async function readCurrentProxyState() {
  const res = await runPowerShell(`
$p = Get-ItemProperty -Path 'HKCU:\\Software\\Microsoft\\Windows\\CurrentVersion\\Internet Settings' -ErrorAction SilentlyContinue
@{
  ProxyEnable = if ($null -ne $p.ProxyEnable) { [int]$p.ProxyEnable } else { 0 }
  ProxyServer = if ($null -ne $p.ProxyServer) { [string]$p.ProxyServer } else { '' }
  ProxyOverride = if ($null -ne $p.ProxyOverride) { [string]$p.ProxyOverride } else { '' }
} | ConvertTo-Json -Compress
`);
  try {
    return JSON.parse(res.stdout);
  } catch {
    return { ProxyEnable: 0, ProxyServer: '', ProxyOverride: '' };
  }
}

async function enableSystemProxy(httpPort = 10809) {
  if (process.platform !== 'win32') return true;
  if (!proxyAppliedByApp) {
    const snap = await readCurrentProxyState();
    // Avoid saving our own stale proxy if previous process crashed hard
    if (!(snap.ProxyEnable === 1 && snap.ProxyServer.startsWith(`127.0.0.1:${httpPort}`))) {
      previousProxySnapshot = snap;
    } else {
      previousProxySnapshot = { ProxyEnable: 0, ProxyServer: '', ProxyOverride: '' };
    }
  }
  const serverStr = `127.0.0.1:${httpPort}`;
  const ps = `
$path = 'HKCU:\\Software\\Microsoft\\Windows\\CurrentVersion\\Internet Settings'
Set-ItemProperty -Path $path -Name ProxyEnable -Value 1 -Type DWord
Set-ItemProperty -Path $path -Name ProxyServer -Value '${serverStr}' -Type String
Set-ItemProperty -Path $path -Name ProxyOverride -Value '${PROXY_OVERRIDE}' -Type String
${NOTIFY_WININET_PS}
`;
  const res = await runPowerShell(ps);
  proxyAppliedByApp = true;
  return res.ok;
}

function buildRestoreScript() {
  const snap = previousProxySnapshot || { ProxyEnable: 0, ProxyServer: '', ProxyOverride: '' };
  const enableVal = snap.ProxyEnable ? 1 : 0;
  const serverEsc = String(snap.ProxyServer || '').replace(/'/g, "''");
  const overrideEsc = String(snap.ProxyOverride || '').replace(/'/g, "''");
  return `
$path = 'HKCU:\\Software\\Microsoft\\Windows\\CurrentVersion\\Internet Settings'
Set-ItemProperty -Path $path -Name ProxyEnable -Value ${enableVal} -Type DWord
if ('${serverEsc}' -ne '') {
  Set-ItemProperty -Path $path -Name ProxyServer -Value '${serverEsc}' -Type String
} else {
  Remove-ItemProperty -Path $path -Name ProxyServer -ErrorAction SilentlyContinue
}
if ('${overrideEsc}' -ne '') {
  Set-ItemProperty -Path $path -Name ProxyOverride -Value '${overrideEsc}' -Type String
}
${NOTIFY_WININET_PS}
`;
}

async function disableSystemProxy() {
  if (process.platform !== 'win32' || !proxyAppliedByApp) return true;
  const res = await runPowerShell(buildRestoreScript());
  proxyAppliedByApp = false;
  previousProxySnapshot = null;
  return res.ok;
}

function disableSystemProxySync() {
  if (process.platform !== 'win32' || !proxyAppliedByApp) return;
  runPowerShellSync(buildRestoreScript());
  proxyAppliedByApp = false;
  previousProxySnapshot = null;
}

/**
 * Safety check on app startup: if a previous crash left our local 127.0.0.1:10809 proxy enabled, clear it cleanly.
 */
async function cleanupStaleProxyOnStartup(httpPort = 10809) {
  if (process.platform !== 'win32') return;
  const snap = await readCurrentProxyState();
  if (snap.ProxyEnable === 1 && snap.ProxyServer.startsWith(`127.0.0.1:${httpPort}`)) {
    previousProxySnapshot = { ProxyEnable: 0, ProxyServer: '', ProxyOverride: '' };
    proxyAppliedByApp = true;
    await disableSystemProxy();
  }
}

module.exports = {
  isRunningAsAdmin,
  relaunchAsAdmin,
  enableSystemProxy,
  disableSystemProxy,
  disableSystemProxySync,
  cleanupStaleProxyOnStartup
};
