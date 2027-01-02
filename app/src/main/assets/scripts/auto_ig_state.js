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

    var body = document.body ? document.body.innerText : '';
    var apiFlag = (window.__pbIgBlockFlag && (Date.now() - (window.__pbIgBlockFlag.ts || 0)) < 180000) ? window.__pbIgBlockFlag : null;
    if (apiFlag) window.__pbIgBlockFlag = null;
    var pathNow = (typeof location !== 'undefined' && location.pathname) ? location.pathname : '';
    var onChallengeUrl = /\/(?:challenge|checkpoint|accounts\/suspended)(?:\/|$)/i.test(pathNow);
    var manualReviewRe = /(examiner manuellement|manuellement (?:leurs|ses) abonn[ée]s|doit (?:valider|approuver|examiner|accepter)|doivent (?:valider|approuver|examiner|accepter)|valider votre demande|approuver votre demande|accepter votre demande|demande (?:d['’]abonnement|de suivi) (?:envoy[ée]e|en attente)|en attente d['’](?:approbation|validation)|certains comptes pr[ée]f[èe]rent|ce compte pr[ée]f[èe]re|dites-nous si vous pensez|dites-le-nous|manually review followers|some accounts prefer to|certain accounts prefer to|follow request sent|request to follow|pending approval|must approve your|needs to approve your|review this account before following|examiner ce compte avant de vous abonner|flag(?:ged)? for review|marqu[ée] pour examen)/i;
    var reviewBtnRe = /^(OK|D['’]accord|Compris|Got it|Suivre quand m[êe]me|Follow anyway|Confirmer|Confirm|Continuer|Continue|Fermer|Close)$/i;
    var alertText = '';
    var reviewDialog = null;
    var dialogs = document.querySelectorAll('[role="dialog"], [role="alert"], [aria-modal="true"]');
    for (var di = 0; di < dialogs.length; di++) {
      if (!vis(dialogs[di])) continue;
      var dTxt = dialogs[di].innerText || '';
      if (manualReviewRe.test(dTxt)) {
        reviewDialog = dialogs[di];
      } else {
        alertText += ' ' + dTxt;
      }
    }
    if (reviewDialog && apiFlag && !/(checkpoint|challenge|sentry)/i.test(String(apiFlag.kind || ''))) {
      apiFlag = null;
    }
    if (reviewDialog && !onChallengeUrl) {
      var rBtns = reviewDialog.querySelectorAll('button, [role="button"], a[role="button"]');
      var clickedReview = false;
      for (var rb = 0; rb < rBtns.length; rb++) {
        if (!vis(rBtns[rb])) continue;
        var rbt = (rBtns[rb].innerText || rBtns[rb].textContent || rBtns[rb].getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim();
        if (reviewBtnRe.test(rbt)) {
          safeClick(rBtns[rb]);
          clickedReview = true;
          break;
        }
      }
      window.__pbLastReviewDialogTs = Date.now();
      return JSON.stringify({
        r: clickedReview ? 'review_dismissed' : 'review_required',
        rate: false,
        blockKind: '',
        reviewDismissed: clickedReview
      });
    }
    var shieldMatch = (onChallengeUrl ? body : alertText).match(/(feedback_required|checkpoint_required|challenge_required|sentry_block_restriction)/i);
    var hasDialogBlock = alertText && /R[ée]essayer plus tard|limitons la fr[ée]quence|Action Blocked|Try Again Later|We restrict certain activity|Please wait a few minutes/i.test(alertText);
    var blockKind = apiFlag
      ? String(apiFlag.kind || 'rate')
      : (onChallengeUrl ? 'checkpoint_required' : (shieldMatch ? shieldMatch[1].toLowerCase() : (hasDialogBlock ? 'action_blocked' : '')));
    var rate = !!apiFlag || onChallengeUrl || !!shieldMatch || !!hasDialogBlock;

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
