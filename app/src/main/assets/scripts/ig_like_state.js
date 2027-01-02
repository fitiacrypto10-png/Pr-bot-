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
    var shieldMatch = (onChallengeUrl ? body : alertText).match(/(feedback_required|checkpoint_required|challenge_required|sentry_block_restriction)/i);
    var hasDialogBlock = alertText && /R[ée]essayer plus tard|limitons la fr[ée]quence|Action Blocked|Try Again Later|We restrict certain activity|Please wait a few minutes/i.test(alertText);
    var blockKind = apiFlag
      ? String(apiFlag.kind || 'rate')
      : (onChallengeUrl ? 'checkpoint_required' : (shieldMatch ? shieldMatch[1].toLowerCase() : (hasDialogBlock ? 'action_blocked' : '')));
    var rate = !!apiFlag || onChallengeUrl || !!shieldMatch || !!hasDialogBlock;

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

    var effectiveUnlike = mainUnlike || (!mainLike ? anyUnlike : null);
    var state = effectiveUnlike ? 'liked' : ((mainLike || anyLike) ? 'not' : 'unknown');
    return JSON.stringify({ r: state, rate: rate, blockKind: blockKind });
  } catch (err) {
    return JSON.stringify({ r: 'unknown', rate: false, blockKind: '' });
  }
})()
