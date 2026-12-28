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

    function isAlreadyFollowing(t) {
      return /^(?:Abonn[ée]e?s?|Suivi(?:e|s|es)?|Following|Amis?|Friends?|Demand[ée]e?|Requested|Message|Envoyer un message)$/i.test(t)
        || /\b(?:Abonn[ée]e?s?|Following|Requested|Demand[ée]e?|Amis?|Friends?)\b/i.test(t);
    }

    function isFollowAction(t) {
      if (isAlreadyFollowing(t)) return false;
      return /^(?:Suivre|S['’]abonner|Follow|Follow back|Suivre en retour)$/i.test(t);
    }

    function safeClick(el) {
      if (!el) return false;
      try {
        el.scrollIntoView({ behavior: 'auto', block: 'center', inline: 'center' });
      } catch (e) {}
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

    var bodyTxt = (document.body ? document.body.innerText : '').replace(/\s+/g, ' ').trim();
    var hasLoginInput = !!document.querySelector('input[type="password"]');
    if (location.pathname.indexOf('/login') >= 0 || (hasLoginInput && bodyTxt.length < 1800)) {
      return JSON.stringify({ r: 'login' });
    }
    if (/Impossible de trouver ce compte|Couldn['’]t find this account|page not available|Ce compte est introuvable/i.test(bodyTxt)) {
      return JSON.stringify({ r: 'not_found' });
    }

    // Priority 1: Official TikTok data-e2e follow button attribute
    var e2eBtn = document.querySelector('[data-e2e="follow-button"], [data-e2e="user-follow-button"], button[data-e2e*="follow-button" i]');
    if (e2eBtn && vis(e2eBtn)) {
      var e2eTxt = textOf(e2eBtn);
      if (isAlreadyFollowing(e2eTxt)) {
        return JSON.stringify({ r: 'already', label: e2eTxt.slice(0, 40) });
      }
      if (safeClick(e2eBtn)) {
        return JSON.stringify({ r: 'clicked', label: e2eTxt.slice(0, 40), via: 'e2e' });
      }
    }

    // Priority 2: Header follow button matching strict FR/EN labels
    var candidates = document.querySelectorAll('button, [role="button"], a');
    var best = null;
    for (var i = 0; i < candidates.length; i++) {
      var el = candidates[i];
      if (!vis(el)) continue;
      if (el.closest && el.closest('nav, [role="dialog"]')) continue;
      var t = textOf(el);
      if (!t || t.length > 32) continue;
      if (isAlreadyFollowing(t) && el.tagName.toLowerCase() === 'button') {
        var er = el.getBoundingClientRect();
        if (er.top >= 40 && er.top <= 520) {
          return JSON.stringify({ r: 'already', label: t });
        }
      }
      if (isFollowAction(t)) {
        var r = el.getBoundingClientRect();
        if (r.width >= 48 && r.height >= 26 && (!best || r.top < best.top)) {
          best = { el: el, label: t, top: r.top };
        }
      }
    }

    if (best && safeClick(best.el)) {
      return JSON.stringify({ r: 'clicked', label: best.label, via: 'text' });
    }

    if (/Ouvrir dans TikTok|Open TikTok|Ouvrir l['’]application|Get the full app experience|Regarder dans l['’]application/i.test(bodyTxt)) {
      return JSON.stringify({ r: 'open_app' });
    }

    return JSON.stringify({ r: 'none' });
  } catch (err) {
    return JSON.stringify({ r: 'error', msg: String(err) });
  }
})()
