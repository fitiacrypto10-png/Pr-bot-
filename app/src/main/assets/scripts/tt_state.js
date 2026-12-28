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

    var bodyTxt = (document.body ? document.body.innerText : '').replace(/\s+/g, ' ').trim();
    var hasLoginInput = !!document.querySelector('input[type="password"]');
    if (location.pathname.indexOf('/login') >= 0 || (hasLoginInput && bodyTxt.length < 1800)) {
      return JSON.stringify({ r: 'login' });
    }
    if (/Impossible de trouver ce compte|Couldn['’]t find this account|page not available|Ce compte est introuvable/i.test(bodyTxt)) {
      return JSON.stringify({ r: 'not_found' });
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
      var st = classify(textOf(e2eBtn));
      if (st) {
        return JSON.stringify({ r: st, via: 'e2e', label: textOf(e2eBtn).slice(0, 40) });
      }
    }

    var buttons = document.querySelectorAll('button, [role="button"]');
    var foundFollow = false;
    var foundFollowing = false;
    var foundRequested = false;
    for (var i = 0; i < buttons.length; i++) {
      var el = buttons[i];
      if (!vis(el)) continue;
      if (el.closest && el.closest('nav, [role="dialog"]')) continue;
      var r = el.getBoundingClientRect();
      if (r.top < 20 || r.top > 560) continue;
      var t = textOf(el);
      if (!t || t.length > 32) continue;
      var c = classify(t);
      if (c === 'requested') foundRequested = true;
      else if (c === 'following') foundFollowing = true;
      else if (c === 'follow') foundFollow = true;
    }

    if (foundRequested) return JSON.stringify({ r: 'requested' });
    if (foundFollowing && !foundFollow) return JSON.stringify({ r: 'following' });
    if (foundFollow) return JSON.stringify({ r: 'follow' });
    return JSON.stringify({ r: 'none' });
  } catch (err) {
    return JSON.stringify({ r: 'error', msg: String(err) });
  }
})()
