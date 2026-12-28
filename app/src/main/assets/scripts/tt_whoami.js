(function () {
  try {
    var profileLink = document.querySelector('[data-e2e="nav-profile"] a[href*="/@"], a[data-e2e="nav-profile"][href*="/@"]');
    if (profileLink) {
      var href = profileLink.getAttribute('href') || '';
      var m = href.match(/\/@([A-Za-z0-9_.]+)/);
      if (m && m[1]) {
        return JSON.stringify({ r: 'ok', username: m[1].toLowerCase() });
      }
    }
    var scripts = document.querySelectorAll('script#__UNIVERSAL_DATA_FOR_REHYDRATION__');
    if (scripts.length > 0 && scripts[0].textContent) {
      var um = scripts[0].textContent.match(/"uniqueId"\s*:\s*"([A-Za-z0-9_.]{2,40})"/);
      if (um && um[1]) {
        return JSON.stringify({ r: 'ok', username: um[1].toLowerCase() });
      }
    }
    return JSON.stringify({ r: 'none' });
  } catch (err) {
    return JSON.stringify({ r: 'error', msg: String(err) });
  }
})()
