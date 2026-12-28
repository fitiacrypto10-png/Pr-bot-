(function () {
  try {
    function vis(e) {
      if (!e || !e.getBoundingClientRect) return false;
      var r = e.getBoundingClientRect();
      if (r.width < 2 || r.height < 2) return false;
      var s = getComputedStyle(e);
      return s.visibility !== 'hidden' && s.display !== 'none' && s.opacity !== '0';
    }

    function textOf(e) {
      if (!e) return '';
      return ((e.innerText || e.textContent || '') + ' ' + ((e.getAttribute && e.getAttribute('aria-label')) || ''))
        .replace(/\s+/g, ' ')
        .trim();
    }

    function isRedFollowBackground(el) {
      if (!el || !window.getComputedStyle) return false;
      try {
        var bg = getComputedStyle(el).backgroundColor || '';
        var m = bg.match(/rgba?\(\s*(\d+)\s*,\s*(\d+)\s*,\s*(\d+)(?:\s*,\s*([0-9.]+))?\s*\)/i);
        if (!m) return false;
        var r = parseInt(m[1], 10);
        var g = parseInt(m[2], 10);
        var b = parseInt(m[3], 10);
        var a = m[4] !== undefined ? parseFloat(m[4]) : 1;
        if (a < 0.4) return false;
        // TikTok red/pink Follow CTA (typically #FE2C55 = rgb(254, 44, 85))
        return r >= 180 && (r - g) >= 75 && (r - b) >= 50;
      } catch (e) {
        return false;
      }
    }

    function isBusyButton(el) {
      if (!el) return false;
      if (el.getAttribute && el.getAttribute('aria-busy') === 'true') return true;
      if (el.querySelector && el.querySelector('[role="progressbar"], [aria-busy="true"], svg circle')) return true;
      return false;
    }

    var bodyTxt = (document.body ? document.body.innerText : '').replace(/\s+/g, ' ').trim();
    var hasLoginInput = !!document.querySelector('input[type="password"]');
    if (location.pathname.indexOf('/login') >= 0 || (hasLoginInput && bodyTxt.length < 1800)) {
      return JSON.stringify({ r: 'login', isRed: false });
    }
    if (/Impossible de trouver ce compte|Couldn['’]t find this account|page not available|Ce compte est introuvable/i.test(bodyTxt)) {
      return JSON.stringify({ r: 'not_found', isRed: false });
    }

    function classify(raw) {
      if (!raw) return null;
      if (/^(?:Demand[ée]e?|Requested)$/i.test(raw) || /\b(?:Requested|Demand[ée]e?)\b/i.test(raw)) {
        return 'requested';
      }
      if (/^(?:Abonn[ée]e?s?|Suivi(?:e|s|es)?|Following|Amis?|Friends?|Message)$/i.test(raw)
        || /\b(?:Abonn[ée]e?s?|Following|Amis?|Friends?)\b/i.test(raw)) {
        return 'following';
      }
      if (/^(?:Suivre|S['’]abonner|Follow|Follow back|Suivre en retour)$/i.test(raw)) {
        return 'follow';
      }
      return null;
    }

    var e2eBtn = document.querySelector('[data-e2e="follow-button"], [data-e2e="user-follow-button"], button[data-e2e*="follow-button" i]');
    if (e2eBtn && vis(e2eBtn)) {
      var e2eLabel = textOf(e2eBtn);
      var e2eRed = isRedFollowBackground(e2eBtn);
      var st = classify(e2eLabel);
      if (st === 'follow' || (e2eRed && st !== 'following' && st !== 'requested')) {
        return JSON.stringify({ r: 'follow', isRed: e2eRed || st === 'follow', via: 'e2e', label: e2eLabel.slice(0, 40) });
      }
      if (st === 'following' || st === 'requested') {
        return JSON.stringify({ r: st, isRed: false, via: 'e2e', label: e2eLabel.slice(0, 40) });
      }
      if (isBusyButton(e2eBtn) || e2eBtn.disabled === true) {
        return JSON.stringify({ r: 'pending', isRed: e2eRed, via: 'e2e', label: e2eLabel.slice(0, 40) });
      }
    }

    var buttons = document.querySelectorAll('button, [role="button"]');
    var foundFollow = false;
    var foundRedFollow = false;
    var foundFollowing = false;
    var foundRequested = false;
    var foundPending = false;
    for (var i = 0; i < buttons.length; i++) {
      var el = buttons[i];
      if (!vis(el)) continue;
      if (el.closest && el.closest('nav, [role="dialog"]')) continue;
      var r = el.getBoundingClientRect();
      if (r.top < 20 || r.top > 560) continue;
      var t = textOf(el);
      if (!t || t.length > 32) continue;
      var c = classify(t);
      var red = isRedFollowBackground(el);
      if (c === 'requested') foundRequested = true;
      else if (c === 'following') foundFollowing = true;
      else if (c === 'follow') {
        foundFollow = true;
        if (red) foundRedFollow = true;
      } else if (red && isBusyButton(el)) {
        foundPending = true;
      }
    }

    if (foundRequested && !foundFollow) return JSON.stringify({ r: 'requested', isRed: false });
    if (foundFollowing && !foundFollow) return JSON.stringify({ r: 'following', isRed: false });
    if (foundFollow) return JSON.stringify({ r: 'follow', isRed: foundRedFollow });
    if (foundPending) return JSON.stringify({ r: 'pending', isRed: false });
    return JSON.stringify({ r: 'none', isRed: false });
  } catch (err) {
    return JSON.stringify({ r: 'error', isRed: false, msg: String(err) });
  }
})()
