(function () {
  try {
    function vis(e) {
      if (!e || !e.getBoundingClientRect) return false;
      var r = e.getBoundingClientRect();
      if (r.width < 2 || r.height < 2) return false;
      var s = getComputedStyle(e);
      return s.visibility !== 'hidden' && s.display !== 'none' && s.opacity !== '0';
    }

    if (location.pathname.indexOf('/login') >= 0) {
      return JSON.stringify({ r: 'login' });
    }

    function isLikedBtn(btn) {
      if (!btn) return false;
      if (btn.getAttribute && btn.getAttribute('aria-pressed') === 'true') return true;
      var aria = ((btn.getAttribute && btn.getAttribute('aria-label')) || '').toLowerCase();
      if (/retirer.*j['’]aime|unlike|liked/.test(aria)) return true;
      var shapes = btn.querySelectorAll ? btn.querySelectorAll('svg, svg path, [data-e2e*="like-icon" i]') : [];
      for (var si = 0; si < shapes.length; si++) {
        var sEl = shapes[si];
        var cs = window.getComputedStyle ? getComputedStyle(sEl) : null;
        var fill = [
          sEl.getAttribute && sEl.getAttribute('fill') || '',
          cs ? (cs.fill || '') : '',
          cs ? (cs.color || '') : ''
        ].join(' ').toLowerCase();
        if (/fe2c55|rgb\(\s*254,\s*44,\s*85\s*\)|red/.test(fill)) return true;
      }
      return false;
    }

    var target = document.querySelector('[data-e2e="like-icon"], [data-e2e="browse-like-icon"], [data-e2e="feed-like-icon"], [data-e2e="video-like-button"]');
    var btn = target ? (target.closest('button, [role="button"]') || target) : null;
    if (btn && vis(btn)) {
      return JSON.stringify({ r: isLikedBtn(btn) ? 'liked' : 'not' });
    }

    var all = document.querySelectorAll('button, [role="button"]');
    for (var i = 0; i < all.length; i++) {
      var b = all[i];
      if (!vis(b)) continue;
      var a = ((b.getAttribute && b.getAttribute('aria-label')) || '').toLowerCase();
      if (/^(?:j['’]aime|like|aimer la vid[ée]o|like video|retirer.*j['’]aime|unlike)\b/.test(a)) {
        return JSON.stringify({ r: isLikedBtn(b) ? 'liked' : 'not' });
      }
    }

    return JSON.stringify({ r: 'none' });
  } catch (err) {
    return JSON.stringify({ r: 'error', msg: String(err) });
  }
})()
