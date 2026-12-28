(function () {
  try {
    function vis(e) {
      if (!e || !e.getBoundingClientRect) return false;
      var r = e.getBoundingClientRect();
      if (r.width < 2 || r.height < 2) return false;
      var s = getComputedStyle(e);
      return s.visibility !== 'hidden' && s.display !== 'none' && s.opacity !== '0';
    }

    function safeClick(el) {
      if (!el) return false;
      try {
        el.scrollIntoView({ behavior: 'auto', block: 'center', inline: 'center' });
      } catch (e) {}
      if (typeof el.click === 'function') {
        el.click();
        return true;
      }
      var opts = { bubbles: true, cancelable: true, view: window };
      try {
        el.dispatchEvent(new MouseEvent('click', opts));
        return true;
      } catch (e2) {
        return false;
      }
    }

    if (location.pathname.indexOf('/login') >= 0) {
      return JSON.stringify({ r: 'login' });
    }

    function isLikedBtn(btn) {
      if (!btn) return false;
      if (btn.getAttribute && btn.getAttribute('aria-pressed') === 'true') return true;
      var aria = ((btn.getAttribute && btn.getAttribute('aria-label')) || '').toLowerCase();
      if (/retirer.*j['’]aime|unlike|liked/.test(aria)) return true;
      var svg = btn.querySelector && btn.querySelector('svg');
      if (svg) {
        var fill = String(svg.getAttribute('fill') || getComputedStyle(svg).color || '').toLowerCase();
        if (/fe2c55|rgb\(\s*254,\s*44,\s*85\s*\)|red/.test(fill)) return true;
      }
      return false;
    }

    var target = document.querySelector('[data-e2e="like-icon"], [data-e2e="browse-like-icon"], [data-e2e="feed-like-icon"], [data-e2e="video-like-button"]');
    var btn = target ? (target.closest('button, [role="button"]') || target) : null;
    if (btn && vis(btn)) {
      if (isLikedBtn(btn)) {
        return JSON.stringify({ r: 'already' });
      }
      if (safeClick(btn)) {
        return JSON.stringify({ r: 'clicked' });
      }
    }

    var all = document.querySelectorAll('button, [role="button"]');
    for (var i = 0; i < all.length; i++) {
      var b = all[i];
      if (!vis(b)) continue;
      var a = ((b.getAttribute && b.getAttribute('aria-label')) || '').toLowerCase();
      if (/^(?:j['’]aime|like|aimer la vid[ée]o|like video)\b/.test(a)) {
        if (isLikedBtn(b)) return JSON.stringify({ r: 'already' });
        if (safeClick(b)) return JSON.stringify({ r: 'clicked' });
      }
    }

    var bodyTxt = (document.body ? document.body.innerText : '').replace(/\s+/g, ' ').trim();
    if (/Ouvrir dans TikTok|Open TikTok|Ouvrir l['’]application|Watch on TikTok|Get the full app experience|Regarder dans l['’]application/i.test(bodyTxt)) {
      return JSON.stringify({ r: 'open_app' });
    }

    return JSON.stringify({ r: 'none' });
  } catch (err) {
    return JSON.stringify({ r: 'error', msg: String(err) });
  }
})()
