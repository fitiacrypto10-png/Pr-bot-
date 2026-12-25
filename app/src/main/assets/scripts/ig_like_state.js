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
    var shieldMatch = body.match(/(feedback_required|checkpoint_required|challenge_required|sentry_block_restriction)/i);
    var blockKind = apiFlag ? String(apiFlag.kind || 'rate') : (shieldMatch ? shieldMatch[1].toLowerCase() : '');
    var rate = !!apiFlag || !!shieldMatch || /R[ée]essayer plus tard|limitons la fr[ée]quence|Action Blocked|Try Again Later|We restrict certain activity|Please wait a few minutes/i.test(body);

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
