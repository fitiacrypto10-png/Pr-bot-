(function () {
  try {
    function vis(e) {
      if (!e || !e.getBoundingClientRect) return false;
      var r = e.getBoundingClientRect();
      if (r.width < 2 || r.height < 2) {
        return false;
      }
      var s = getComputedStyle(e);
      return s.visibility !== 'hidden' && s.display !== 'none' && s.opacity !== '0';
    }

    function safeClick(el) {
      if (!el) return false;
      try {
        el.scrollIntoView({ behavior: 'auto', block: 'center', inline: 'center' });
      } catch (se) {}
      var r = el.getBoundingClientRect();
      var cx = r.left + r.width / 2;
      var cy = r.top + r.height / 2;
      var opts = { bubbles: true, cancelable: true, view: window, clientX: cx, clientY: cy };
      try {
        if (typeof PointerEvent === 'function') {
          el.dispatchEvent(new PointerEvent('pointerdown', opts));
          el.dispatchEvent(new PointerEvent('pointerup', opts));
        }
      } catch (e1) {}
      try {
        el.dispatchEvent(new MouseEvent('mousedown', opts));
        el.dispatchEvent(new MouseEvent('mouseup', opts));
      } catch (e2) {}
      if (typeof el.click === 'function') {
        el.click();
        return true;
      }
      try {
        el.dispatchEvent(new MouseEvent('click', opts));
        return true;
      } catch (e3) {
        return false;
      }
    }

    function isExcludedSuggestion(el) {
      return !!(el.closest && el.closest('aside, nav, footer, [role="dialog"] ul, section ul'));
    }

    var body = document.body ? document.body.innerText : '';
    var rate = /R[ée]essayer plus tard|limitons la fr[ée]quence|Action Blocked|Try Again Later|We restrict certain activity|Please wait a few minutes/i.test(body);
    var unavailable = /Cette page n['’]est malheureusement pas disponible|Sorry, this page isn['’]t available|The link you followed may be broken|Page introuvable|Lien cass[ée]/i.test(body);

    if (document.querySelector('input[name="password"]')) {
      return JSON.stringify({ r: 'login', rate: rate });
    }
    if (unavailable) {
      return JSON.stringify({ r: 'unavailable', rate: rate });
    }

    var vh = window.innerHeight || document.documentElement.clientHeight || 800;
    var els = document.querySelectorAll('button, div[role="button"], a[role="button"]');
    var followHeader = null;
    var followAny = null;
    var followingHeader = null;
    var followingAny = null;

    var reFollow = /^(Suivre|S['’]abonner|Follow|Follow Back|Suivre en retour)$/i;
    // IMPORTANT: never match "Suivant" (which means "Next" in French Instagram!)
    var reFollowing = /^(Suivi(?:e)?|Following|Abonn[ée](?:e)?|Demand[ée](?:e)?|Requested)$/i;

    for (var i = 0; i < els.length; i++) {
      var el = els[i];
      if (!vis(el) || isExcludedSuggestion(el)) {
        continue;
      }
      var t = (el.innerText || '').replace(/\s+/g, ' ').trim();
      var r = el.getBoundingClientRect();
      var inHeaderBand = r.top >= 0 && r.top < vh * 0.72;
      if (reFollow.test(t)) {
        if (inHeaderBand && !followHeader) followHeader = el;
        if (!followAny) followAny = el;
      }
      if (reFollowing.test(t)) {
        if (inHeaderBand && !followingHeader) followingHeader = el;
        if (!followingAny) followingAny = el;
      }
    }

    var follow = followHeader || followAny;
    var following = followingHeader || followingAny;

    // Only check explicit unsubscribe action in body when no Follow button is visible in the profile header
    var unfollowPrompt = !follow && /Se d[ée]sabonner|Abonnement en cours|Unfollow/i.test(body);

    if (following || unfollowPrompt) {
      return JSON.stringify({ r: 'already', rate: rate });
    }
    if (follow) {
      safeClick(follow);
      return JSON.stringify({ r: 'clicked', rate: rate });
    }

    // Dismiss blocking web upsell / cookie modal if it is hiding the profile follow button
    var btns = document.querySelectorAll('button, a, [role="button"]');
    for (var b = 0; b < btns.length; b++) {
      if (!vis(btns[b])) continue;
      var bt = (btns[b].innerText || btns[b].textContent || btns[b].getAttribute('aria-label') || '')
        .replace(/\s+/g, ' ').trim();
      if (/^(Continuer sur le web|Continue on web|Plus tard|Pas maintenant|Not now|Autoriser tous les cookies|Allow all cookies|Refuser les cookies optionnels|Decline optional cookies)$/i.test(bt)) {
        safeClick(btns[b]);
        return JSON.stringify({ r: 'dismissed', rate: rate });
      }
    }

    return JSON.stringify({ r: 'notfound', rate: rate });
  } catch (err) {
    return JSON.stringify({ r: 'error', msg: String(err) });
  }
})()
