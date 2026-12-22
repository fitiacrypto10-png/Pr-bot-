(function () {
  if (window.__pbStealthApplied) {
    return;
  }
  window.__pbStealthApplied = true;

  try {
    if (!window.chrome) {
      window.chrome = {};
    }
    if (!window.chrome.runtime) {
      window.chrome.runtime = {};
    }
    if (!window.chrome.app) {
      window.chrome.app = {
        isInstalled: false,
        InstallState: { DISABLED: 'disabled', INSTALLED: 'installed', NOT_INSTALLED: 'not_installed' },
        RunningState: { CANNOT_RUN: 'cannot_run', READY_TO_RUN: 'ready_to_run', RUNNING: 'running' }
      };
    }
    if (!window.chrome.csi) {
      window.chrome.csi = function () { return {}; };
    }
    if (!window.chrome.loadTimes) {
      window.chrome.loadTimes = function () { return {}; };
    }
  } catch (e) {}

  try {
    var real = navigator.plugins;
    if (real && real.length === 0) {
      var names = [
        ['PDF Viewer', 'internal-pdf-viewer', 'Portable Document Format'],
        ['Chrome PDF Viewer', 'mhjfbmdgcfjbbpaeojofohoefgiehjai', ''],
        ['Chrome PDF Plugin', 'internal-pdf-viewer', 'Portable Document Format']
      ];
      var fake = [];
      for (var i = 0; i < names.length; i++) {
        fake.push({ name: names[i][0], filename: names[i][1], description: names[i][2], length: 1 });
      }
      fake.item = function (i) { return this[i] || null; };
      fake.namedItem = function (n) {
        for (var j = 0; j < this.length; j++) {
          if (this[j].name === n) {
            return this[j];
          }
        }
        return null;
      };
      fake.refresh = function () {};
      try {
        Object.setPrototypeOf(fake, Object.getPrototypeOf(real));
      } catch (e) {}
      try {
        Object.defineProperty(fake, Symbol.toStringTag, { value: 'PluginArray', configurable: true });
      } catch (e) {}
      Object.defineProperty(navigator, 'plugins', {
        get: function () { return fake; },
        configurable: true
      });
    }
  } catch (e) {}

  try {
    // Per W3C Notifications spec, Notification.permission is 'default' (never 'prompt')
    if (window.Notification) {
      Object.defineProperty(Notification, 'permission', {
        get: function () { return 'default'; },
        configurable: true
      });
    }
    if (navigator.permissions && navigator.permissions.query) {
      var realQuery = navigator.permissions.query.bind(navigator.permissions);
      navigator.permissions.query = function (p) {
        if (p && p.name === 'notifications') {
          return Promise.resolve({ state: 'prompt', onchange: null });
        }
        return realQuery(p);
      };
    }
  } catch (e) {}
})()
