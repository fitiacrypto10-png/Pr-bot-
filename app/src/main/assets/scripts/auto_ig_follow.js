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
      if (clickedReview) {
        window.__pbLastReviewDialogTs = Date.now();
        return JSON.stringify({ r: 'review_dismissed', rate: false, blockKind: '' });
      }
      return JSON.stringify({ r: 'review_required', rate: false, blockKind: '' });
    }
    var shieldTextRe = /(feedback_required|checkpoint_required|challenge_required|sentry_block_restriction|comportement inhabituel|suspicious login|confirmer qu.?il s.?agit bien de vous|votre compte a [ée]t[ée] bloqu[ée])/i;
    var blockPhraseRe = /R[ée]essayer plus tard|limitons la fr[ée]quence|Action Blocked|Try Again Later|We restrict certain activity|Please wait a few minutes/i;
    var shieldMatch = (onChallengeUrl ? body : alertText).match(shieldTextRe);
    var hasDialogBlock = alertText && blockPhraseRe.test(alertText);
    var blockKind = apiFlag
      ? String(apiFlag.kind || 'rate')
      : (onChallengeUrl ? 'checkpoint_required' : (shieldMatch ? shieldMatch[1].toLowerCase() : (hasDialogBlock ? 'action_blocked' : '')));
    var rate = !!apiFlag || onChallengeUrl || !!shieldMatch || !!hasDialogBlock;
    var ageRestricted = /profil\s+restreint|compte\s+restreint|contenu\s+restreint|restriction\s+d['’][âa]ge|limite\s+d['’][âa]ge|vous\s+devez\s+avoir\s+(?:au\s+moins|plus\s+de)\s+\d+\s*ans|vous\s+devez\s+[êe]tre\s+[âa]g[ée]e?\s+d['’]au\s+moins\s+\d+\s*ans|r[ée]serv[ée]\s+aux\s+personnes\s+de\s+\d+\s*ans|restricted\s+profile|restricted\s+account|age[\s-]?restricted|you\s+must\s+be\s+(?:at\s+least\s+|over\s+)?\d+(?:\s+years?\s+old|\+)?\s*(?:or\s+older\s+)?to\s+(?:see|view|access)\s+this\s+(?:profile|account|post|page|content)|content\s+unavailable\s+in\s+your/i.test(body);
    var pageUnavailable = /Cette page n['’]est malheureusement pas disponible|Sorry, this page isn['’]t available|The link you followed may be broken|Page introuvable|Lien cass[ée]|compte\s+(?:d[ée]sactiv[ée]|suspendu)|account\s+(?:suspended|disabled|deleted)/i.test(body);

    if (rate && blockKind) {
      return JSON.stringify({ r: 'rate', rate: true, blockKind: blockKind });
    }
    if (document.querySelector('input[name="password"]')) {
      return JSON.stringify({ r: 'login', rate: rate, blockKind: blockKind });
    }
    if (ageRestricted) {
      return JSON.stringify({ r: 'unavailable', reason: 'restricted', rate: rate, blockKind: blockKind });
    }
    if (pageUnavailable) {
      return JSON.stringify({ r: 'unavailable', reason: 'broken', rate: rate, blockKind: blockKind });
    }

    var vh = window.innerHeight || document.documentElement.clientHeight || 800;
    var els = document.querySelectorAll('button, div[role="button"], a[role="button"]');
    var followHeader = null;
    var followAny = null;
    var followingHeader = null;
    var followingAny = null;

    var reFollow = /^(Suivre|S['’]abonner|Follow|Follow Back|Suivre en retour)$/i;
    // IMPORTANT: never match "Suivant" (which means "Next" in French Instagram!)
    var reFollowing = /^(Suivi(?:\(e\)|e)?|Following|Abonn[ée](?:\(e\)|e)?|Demand[ée](?:\(e\)|e)?|Requested)$/i;

    for (var i = 0; i < els.length; i++) {
      var el = els[i];
      if (!vis(el) || isExcludedSuggestion(el)) {
        continue;
      }
      var rawT = (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim();
      var ariaT = (el.getAttribute && el.getAttribute('aria-label') || '').replace(/\s+/g, ' ').trim();
      var t = rawT || ariaT;
      var r = el.getBoundingClientRect();
      var inHeaderBand = r.top >= 0 && r.top < vh * 0.72;
      if (reFollow.test(t)) {
        var isBusy = el.disabled === true || (el.getAttribute && el.getAttribute('aria-busy') === 'true');
        if (!isBusy) {
          if (inHeaderBand && !followHeader) followHeader = el;
          if (!followAny) followAny = el;
        }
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
