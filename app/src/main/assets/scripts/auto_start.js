(function () {
  function vis(e) {
    var r = e.getBoundingClientRect();
    if (r.width < 2 || r.height < 2) {
      return false;
    }
    var s = getComputedStyle(e);
    return s.visibility !== 'hidden' && s.display !== 'none' && s.opacity !== '0';
  }

  function label(e) {
    var t = (e.innerText || e.textContent || '') + ' ' + (e.getAttribute('aria-label') || '');
    return t.replace(/\s+/g, ' ').trim();
  }

  function find(re) {
    var list = document.querySelectorAll('button, a, [role="button"], input[type="button"], input[type="submit"]');
    for (var i = 0; i < list.length; i++) {
      if (vis(list[i]) && re.test(label(list[i]))) {
        return list[i];
      }
    }
    return null;
  }

  var start = find(/^Commencer/i);
  if (start) {
    try {
      start.scrollIntoView({ behavior: 'auto', block: 'center', inline: 'center' });
    } catch (e) {}
    start.click();
    return JSON.stringify({ r: 'started' });
  }

  var close = find(/^Fermer/i);
  return JSON.stringify({ r: close ? 'waiting' : 'none' });
})()
