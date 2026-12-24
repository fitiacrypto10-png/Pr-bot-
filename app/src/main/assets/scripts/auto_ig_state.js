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

    function isExcludedSuggestion(el) {
      return !!(el.closest && el.closest('aside, nav, footer, [role="dialog"] ul, section ul'));
    }

    var body = document.body ? document.body.innerText : '';
    var rate = /R[ée]essayer plus tard|limitons la fr[ée]quence|Action Blocked|Try Again Later|We restrict certain activity|Please wait a few minutes/i.test(body);

    var vh = window.innerHeight || document.documentElement.clientHeight || 800;
    var els = document.querySelectorAll('button, div[role="button"], a[role="button"]');
    var state = 'unknown';
    // IMPORTANT: never match "Suivant" (Next) or generic "Vous suivez" body text (mutual followers!)
    var reFollowing = /^(Suivi(?:e)?|Following|Abonn[ée](?:e)?|Demand[ée](?:e)?|Requested)$/i;
    var reFollow = /^(Suivre|S['’]abonner|Follow|Follow Back|Suivre en retour)$/i;

    for (var i = 0; i < els.length; i++) {
      var el = els[i];
      if (!vis(el) || isExcludedSuggestion(el)) {
        continue;
      }
      var r = el.getBoundingClientRect();
      if (r.top < 0 || r.top >= vh * 0.78) {
        continue;
      }
      var t = (el.innerText || '').replace(/\s+/g, ' ').trim();
      if (reFollowing.test(t)) {
        state = 'following';
        break;
      }
      if (reFollow.test(t)) {
        state = 'follow';
      }
    }

    if (state === 'unknown' && /Se d[ée]sabonner|Abonnement en cours|Unfollow/i.test(body)) {
      state = 'following';
    }

    return JSON.stringify({ r: state, rate: rate });
  } catch (err) {
    return JSON.stringify({ r: 'unknown', rate: false });
  }
})()
