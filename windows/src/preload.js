'use strict';

const { contextBridge, ipcRenderer } = require('electron');

contextBridge.exposeInMainWorld('sourcApi', {
  getBootstrap: () => ipcRenderer.invoke('get-bootstrap'),
  connectVpn: (serverId) => ipcRenderer.invoke('connect-vpn', serverId),
  disconnectVpn: () => ipcRenderer.invoke('disconnect-vpn'),
  relaunchAdminTun: () => ipcRenderer.invoke('relaunch-admin-tun'),
  importClipboard: () => ipcRenderer.invoke('import-clipboard'),
  importText: (rawText, customName) => ipcRenderer.invoke('import-text', { rawText, customName }),
  refreshSubscription: (subId) => ipcRenderer.invoke('refresh-subscription', subId),
  refreshAllSubscriptions: () => ipcRenderer.invoke('refresh-all-subscriptions'),
  selectServer: (serverId) => ipcRenderer.invoke('select-server', serverId),
  toggleFavorite: (serverId) => ipcRenderer.invoke('toggle-favorite', serverId),
  renameSubscription: (subId, name) => ipcRenderer.invoke('rename-subscription', { subId, name }),
  setSubscriptionStaticIp: (subId, enabled) => ipcRenderer.invoke('set-subscription-static-ip', { subId, enabled }),
  deleteSubscription: (subId) => ipcRenderer.invoke('delete-subscription', subId),
  deleteServer: (serverId) => ipcRenderer.invoke('delete-server', serverId),
  copyText: (text) => ipcRenderer.invoke('copy-text', text),
  updateSettings: (patch) => ipcRenderer.invoke('update-settings', patch),
  addCustomDirectDomain: (domain) => ipcRenderer.invoke('add-custom-direct-domain', domain),
  removeCustomDirectDomain: (domain) => ipcRenderer.invoke('remove-custom-direct-domain', domain),
  toggleDirectPreset: (presetId, enabled) => ipcRenderer.invoke('toggle-direct-preset', { presetId, enabled }),
  testSingleServer: (serverId) => ipcRenderer.invoke('test-single-server', serverId),
  testAllServers: () => ipcRenderer.invoke('test-all-servers'),
  startSpeedTest: () => ipcRenderer.invoke('start-speed-test'),
  stopSpeedTest: () => ipcRenderer.invoke('stop-speed-test'),
  runDiagnostics: () => ipcRenderer.invoke('run-diagnostics'),
  acceptStaticLocation: () => ipcRenderer.invoke('accept-static-location'),
  clearLogs: () => ipcRenderer.invoke('clear-logs'),
  openExternal: (url) => ipcRenderer.invoke('open-external', url),

  onVpnStatus: (cb) => ipcRenderer.on('vpn-status', (_e, d) => cb(d)),
  onStateUpdated: (cb) => ipcRenderer.on('state-updated', (_e, d) => cb(d)),
  onXrayLog: (cb) => ipcRenderer.on('xray-log', (_e, line) => cb(line)),
  onXrayLogsCleared: (cb) => ipcRenderer.on('xray-logs-cleared', () => cb()),
  onTestAllProgress: (cb) => ipcRenderer.on('test-all-progress', (_e, d) => cb(d)),
  onSpeedTestUpdate: (cb) => ipcRenderer.on('speed-test-update', (_e, d) => cb(d)),
  onDiagnosticsUpdate: (cb) => ipcRenderer.on('diagnostics-update', (_e, d) => cb(d)),
  onToast: (cb) => ipcRenderer.on('toast', (_e, msg) => cb(msg))
});
