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
    var apiFlag = (window.__pbIgBlockFlag && (Date.now() - (window.__pbIgBlockFlag.ts || 0)) < 180000) ? window.__pbIgBlockFlag : null;
    if (apiFlag) window.__pbIgBlockFlag = null;
    var shieldMatch = body.match(/(feedback_required|checkpoint_required|challenge_required|sentry_block_restriction)/i);
    var blockKind = apiFlag ? String(apiFlag.kind || 'rate') : (shieldMatch ? shieldMatch[1].toLowerCase() : '');
    var rate = !!apiFlag || !!shieldMatch || /R[ée]essayer plus tard|limitons la fr[ée]quence|Action Blocked|Try Again Later|We restrict certain activity|Please wait a few minutes/i.test(body);

    var vh = window.innerHeight || document.documentElement.clientHeight || 800;
    var els = document.querySelectorAll('button, div[role="button"], a[role="button"]');
    var state = 'unknown';
    // IMPORTANT: never match "Suivant" (Next) or generic "Vous suivez" body text (mutual followers!)
    var reFollowing = /^(Suivi(?:\(e\)|e)?|Following|Abonn[ée](?:\(e\)|e)?|Demand[ée](?:\(e\)|e)?|Requested)$/i;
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
      var t = (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim();
      var aria = (el.getAttribute && el.getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim();
      var combined = t || aria;
      var hasSpinner = !!(el.querySelector && el.querySelector('[role="progressbar"], [aria-busy="true"], svg circle'));
      var isBusy = (el.getAttribute && el.getAttribute('aria-busy') === 'true') ||
        (el.disabled === true && (reFollow.test(combined) || reFollowing.test(combined) || hasSpinner));

      if (reFollowing.test(t) || (!t && reFollowing.test(aria))) {
        state = 'following';
        break;
      }
      if (reFollow.test(t) || (!t && reFollow.test(aria))) {
        state = (isBusy || hasSpinner) ? 'pending' : 'follow';
      } else if ((isBusy || hasSpinner) && r.top < vh * 0.60 && r.width >= 44 && r.height >= 24 && r.height <= 64 && state === 'unknown') {
        // Button briefly replaced by spinner while Instagram processes Follow request
        state = 'pending';
      }
    }

    if (state === 'unknown' && /Se d[ée]sabonner|Abonnement en cours|Unfollow/i.test(body)) {
      state = 'following';
    }

    return JSON.stringify({ r: state, rate: rate, blockKind: blockKind });
  } catch (err) {
    return JSON.stringify({ r: 'unknown', rate: false, blockKind: '' });
  }
})()
