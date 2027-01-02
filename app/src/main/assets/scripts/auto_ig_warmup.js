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

    var bodyTxt = (document.body ? (document.body.innerText || '') : '');
    var apiFlag = (window.__pbIgBlockFlag && (Date.now() - (window.__pbIgBlockFlag.ts || 0)) < 180000) ? window.__pbIgBlockFlag : null;
    if (apiFlag) window.__pbIgBlockFlag = null;
    var pathNow = (typeof location !== 'undefined' && location.pathname) ? location.pathname : '';
    var onChallengeUrl = /\/(?:challenge|checkpoint|accounts\/suspended)(?:\/|$)/i.test(pathNow);
    var manualReviewRe = /(examiner manuellement|manuellement (?:leurs|ses) abonn[ée]s|doit (?:valider|approuver|examiner|accepter)|doivent (?:valider|approuver|examiner|accepter)|valider votre demande|approuver votre demande|accepter votre demande|demande (?:d['’]abonnement|de suivi) (?:envoy[ée]e|en attente)|en attente d['’](?:approbation|validation)|certains comptes pr[ée]f[èe]rent|ce compte pr[ée]f[èe]re|dites-nous si vous pensez|dites-le-nous|manually review followers|some accounts prefer to|certain accounts prefer to|follow request sent|request to follow|pending approval|must approve your|needs to approve your|review this account before following|examiner ce compte avant de vous abonner|flag(?:ged)? for review|marqu[ée] pour examen)/i;
    var alertText = '';
    var dialogs = document.querySelectorAll('[role="dialog"], [role="alert"], [aria-modal="true"]');
    for (var di = 0; di < dialogs.length; di++) {
      if (!vis(dialogs[di])) continue;
      var dTxt = dialogs[di].innerText || '';
      if (!manualReviewRe.test(dTxt)) alertText += ' ' + dTxt;
    }
    var shieldMatch = (onChallengeUrl ? bodyTxt : alertText).match(/(feedback_required|checkpoint_required|challenge_required|sentry_block_restriction)/i);
    var hasDialogBlock = alertText && /R[ée]essayer plus tard|limitons la fr[ée]quence|Action Blocked|Try Again Later|We restrict certain activity|Merci de patienter|Please wait a few minutes/i.test(alertText);
    if (apiFlag || onChallengeUrl || shieldMatch || hasDialogBlock) {
      var bk = apiFlag ? String(apiFlag.kind || 'rate') : (onChallengeUrl ? 'checkpoint_required' : (shieldMatch ? shieldMatch[1].toLowerCase() : 'action_blocked'));
      return JSON.stringify({ r: 'rate', rate: true, blockKind: bk });
    }
    if (document.querySelector('input[name="password"]')) {
      return JSON.stringify({ r: 'login', rate: false });
    }

    // Dismiss any Instagram mobile popups that block feed interaction
    var dismissBtns = document.querySelectorAll('button, [role="button"]');
    for (var d = 0; d < dismissBtns.length && d < 25; d++) {
      var btn = dismissBtns[d];
      var txt = (btn.innerText || btn.textContent || '').trim();
      if (/^(Plus tard|Not Now|Cancel|Annuler|Ignorer|Autoriser tous les cookies|Allow all cookies|Refuser les cookies optionnels|Decline optional cookies)$/i.test(txt) && vis(btn)) {
        safeClick(btn);
        break;
      }
    }

    var allowLike = !!window.__pbWarmupAllowLike;
    var didLike = false;

    if (allowLike) {
      var reLike = /^(Like|J['’]aime|Aimer|J['’]aime cette publication|Like this post)$/i;
      var reUnlike = /^(Unlike|Je n['’]aime plus|Ne plus aimer|J['’]aime plus|Supprimer le j['’]aime|Remove like)$/i;
      var vh = window.innerHeight || 800;
      var candidates = document.querySelectorAll('[aria-label], svg');
      for (var i = 0; i < candidates.length; i++) {
        var el = candidates[i];
        if (!vis(el)) continue;
        var r = el.getBoundingClientRect();
        // Post heart must be well inside viewport and large enough (not a comment heart)
        if (r.top < 70 || r.bottom > vh - 70) continue;
        if (r.width < 18 || r.height < 18) continue;
        // Skip header, bottom nav, footer, aside, and comment heart icons
        if (el.closest && el.closest('header, nav, footer, aside, ul ul, [role="dialog"] ul')) continue;

        var label = el.getAttribute ? (el.getAttribute('aria-label') || '') : '';
        if (!label && el.querySelector) {
          var t = el.querySelector('title');
          if (t) label = t.textContent || '';
        }
        label = label.trim();

        if (reLike.test(label) && !reUnlike.test(label)) {
          var target = el.closest ? el.closest('button, [role="button"], [tabindex="0"]') : el;
          safeClick(target || el);
          didLike = true;
          break;
        }
      }
    }

    // Natural human-like feed scrolling
    var scrollDelta = Math.floor(250 + Math.random() * 320);
    // 1 in 6 times: slight scroll up to simulate natural re-reading
    if (Math.random() < 0.16 && window.scrollY > 400) {
      scrollDelta = -Math.floor(100 + Math.random() * 110);
    }
    window.scrollBy({ top: scrollDelta, behavior: 'smooth' });

    return JSON.stringify({
      r: didLike ? 'liked' : 'scrolled',
      scrollY: Math.round(window.scrollY),
      delta: scrollDelta
    });
  } catch (err) {
    return JSON.stringify({ r: 'error', msg: String(err) });
  }
})();
