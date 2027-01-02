(function () {
  try {
    function vis(e) {
      if (!e || !e.getBoundingClientRect) {
        return false;
      }
      var r = e.getBoundingClientRect();
      if (r.width < 2 || r.height < 2) {
        return false;
      }
      var s = getComputedStyle(e);
      return s.visibility !== 'hidden' && s.display !== 'none' && s.opacity !== '0';
    }

    function interactiveTarget(e) {
      if (!e) {
        return null;
      }
      var btn = e.closest
        ? e.closest('button, [role="button"], a[role="button"], a[href], [tabindex]')
        : null;
      if (btn && vis(btn)) {
        return btn;
      }
      var cur = e;
      for (var d = 0; d < 6 && cur; d++) {
        if (typeof cur.click === 'function' && vis(cur)) {
          var tag = (cur.tagName || '').toLowerCase();
          if (tag === 'button' || tag === 'a' || tag === 'div' || tag === 'span') {
            return cur;
          }
        }
        cur = cur.parentElement;
      }
      return e;
    }

    function labelOf(e) {
      var aria = e.getAttribute ? (e.getAttribute('aria-label') || '') : '';
      if (aria) {
        return aria.replace(/\s+/g, ' ').trim();
      }
      if ((e.tagName || '').toLowerCase() === 'svg') {
        var title = e.querySelector ? e.querySelector('title') : null;
        if (title && title.textContent) {
          return title.textContent.replace(/\s+/g, ' ').trim();
        }
      }
      return '';
    }

    function heartSize(e) {
      var r = e.getBoundingClientRect();
      return Math.max(r.width, r.height);
    }

    function inCommentsContainer(e) {
      return !!(e.closest && e.closest('ul ul, [role="dialog"] ul'));
    }

    function safeClick(target, icon) {
      var el = target || icon;
      if (!el) {
        return false;
      }
      var r = (icon || el).getBoundingClientRect();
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
    var alertText = '';
    var dialogs = document.querySelectorAll('[role="dialog"], [role="alert"], [aria-modal="true"]');
    for (var di = 0; di < dialogs.length; di++) {
      if (!vis(dialogs[di])) continue;
      var dTxt = dialogs[di].innerText || '';
      if (!manualReviewRe.test(dTxt)) alertText += ' ' + dTxt;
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
    var pageUnavailable = /Cette page n['’]est malheureusement pas disponible|Sorry, this page isn['’]t available|Post isn['’]t available|The link you followed may be broken|Publication introuvable|Lien cass[ée]|compte\s+(?:d[ée]sactiv[ée]|suspendu)|account\s+(?:suspended|disabled|deleted)/i.test(body);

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

    var reUnlike = /^(Unlike|Je n['’]aime plus|Ne plus aimer|J['’]aime plus|Supprimer le j['’]aime|Remove like)$/i;
    var reLike = /^(Like|J['’]aime|Aimer|J['’]aime cette publication|Like this post)$/i;

    var els = document.querySelectorAll('[aria-label], svg');
    var mainUnlike = null;
    var anyUnlike = null;
    var mainLike = null;
    var anyLike = null;

    for (var i = 0; i < els.length; i++) {
      var el = els[i];
      if (!vis(el)) {
        continue;
      }
      var t = labelOf(el);
      if (!t) {
        continue;
      }
      var big = heartSize(el) >= 18 && !inCommentsContainer(el);
      if (reUnlike.test(t)) {
        if (big && !mainUnlike) {
          mainUnlike = el;
        }
        if (!anyUnlike) {
          anyUnlike = el;
        }
      } else if (reLike.test(t)) {
        if (big && !mainLike) {
          mainLike = el;
        }
        if (!anyLike) {
          anyLike = el;
        }
      }
    }

    // Do not let a liked comment heart mask an unliked main post heart
    var unlikeEl = mainUnlike || (!mainLike ? anyUnlike : null);
    if (unlikeEl) {
      return JSON.stringify({ r: 'already', rate: rate });
    }

    var likeIcon = mainLike || anyLike;
    if (likeIcon) {
      var target = interactiveTarget(likeIcon);
      var rectBefore = likeIcon.getBoundingClientRect();
      var vh = window.innerHeight || document.documentElement.clientHeight || 800;
      var vw = window.innerWidth || document.documentElement.clientWidth || 360;
      if (rectBefore.top < 16 || rectBefore.bottom > vh - 16) {
        try {
          (target || likeIcon).scrollIntoView({ behavior: 'auto', block: 'center', inline: 'center' });
        } catch (se) {}
      }
      var rect = likeIcon.getBoundingClientRect();
      var targetRect = target && target.getBoundingClientRect ? target.getBoundingClientRect() : rect;
      var useRect = (targetRect.width > 0 && targetRect.width <= 72 && targetRect.height > 0 && targetRect.height <= 72)
        ? targetRect
        : rect;
      var cx = Math.max(2, Math.min(vw - 2, useRect.left + useRect.width / 2));
      var cy = Math.max(2, Math.min(vh - 2, useRect.top + useRect.height / 2));

      if (window.__pbLocateOnly) {
        return JSON.stringify({ r: 'located', rate: rate, cx: cx, cy: cy, vw: vw, vh: vh });
      }

      var ok = safeClick(target, likeIcon);
      return JSON.stringify({
        r: ok ? 'clicked' : 'located',
        rate: rate,
        cx: cx,
        cy: cy,
        vw: vw,
        vh: vh
      });
    }

    // Dismiss non-blocking web upsell / cookie prompt if it is hiding the post bar
    var btns = document.querySelectorAll('button, a, [role="button"]');
    for (var b = 0; b < btns.length; b++) {
      if (!vis(btns[b])) {
        continue;
      }
      var bt = (btns[b].innerText || btns[b].textContent || btns[b].getAttribute('aria-label') || '')
        .replace(/\s+/g, ' ').trim();
      if (/^(Continuer sur le web|Continue on web|Plus tard|Pas maintenant|Not now|Autoriser tous les cookies|Allow all cookies|Refuser les cookies optionnels|Decline optional cookies)$/i.test(bt)) {
        safeClick(btns[b], btns[b]);
        return JSON.stringify({ r: 'dismissed', rate: rate });
      }
    }

    return JSON.stringify({ r: 'notfound', rate: rate });
  } catch (err) {
    return JSON.stringify({ r: 'error', msg: String(err) });
  }
})()
