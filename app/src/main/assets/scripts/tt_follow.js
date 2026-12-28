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

    function hasTikTokCaptcha() {
      try {
        var href = (location.href || '').toLowerCase();
        if (/[\/?#=](?:captcha|verifycenter|turing)(?:[\/?&#=]|$)/i.test(href)) return true;
        var domHits = document.querySelectorAll('#tiktok-verify-ele, [class*="secsdk-captcha" i], .captcha_verify_container, .captcha_verify_bar, #captcha-verify-image, .verify-wrap, [data-e2e*="captcha" i], iframe[src*="captcha" i], iframe[src*="turing" i], iframe[src*="secsdk" i], iframe[id*="captcha" i]');
        for (var ci = 0; ci < domHits.length; ci++) {
          var cEl = domHits[ci];
          if (!cEl || !vis(cEl)) continue;
          var cr = cEl.getBoundingClientRect();
          if (cr.width >= 40 && cr.height >= 40) return true;
        }
        var captchaTextRe = /V[ée]rifier\s+pour\s+continuer|Verify\s+to\s+continue|V[ée]rification\s+de\s+s[ée]curit[ée]|Security\s+verification|V[ée]rification\s+(?:de\s+)?robot|Robot\s+verification|V[ée]rifie[rz]\s+que\s+vous\s+[êe]tes\s+(?:un\s+)?humain|Verify\s+(?:that\s+)?you\s+are\s+human|Je\s+ne\s+suis\s+pas\s+un\s+robot|I(?:\s+am|['’]m)\s+not\s+a\s+robot|Faites\s+glisser\s+le\s+curseur|Drag\s+the\s+slider|fit\s+the\s+puzzle|Slide\s+to\s+complete\s+the\s+puzzle|S[ée]lectionne[rz]\s+(?:2|deux)\s+objets|Select\s+2\s+objects|m[êe]me\s+forme|same\s+shape|Cliquez\s+sur\s+les\s+objets|Tap\s+objects\s+in\s+order/i;
        var dialogs = document.querySelectorAll('[role="dialog"], [aria-modal="true"], [id*="captcha" i], [class*="captcha" i]');
        for (var di = 0; di < dialogs.length; di++) {
          var dlg = dialogs[di];
          if (!vis(dlg)) continue;
          var dTxt = (dlg.innerText || dlg.textContent || '').replace(/\s+/g, ' ').trim();
          if (captchaTextRe.test(dTxt) || /\bcaptcha\b/i.test(dTxt)) return true;
        }
        if (captchaTextRe.test(bodyTxt)) return true;
      } catch (e) {}
      return false;
    }

    var bodyTxt = (document.body ? document.body.innerText : '').replace(/\s+/g, ' ').trim();
    var hasLoginInput = !!document.querySelector('input[type="password"]');
    if (location.pathname.indexOf('/login') >= 0 || (hasLoginInput && bodyTxt.length < 1800)) {
      return JSON.stringify({ r: 'login' });
    }
    if (/Impossible de trouver ce compte|Couldn['’]t find this account|page not available|Ce compte est introuvable/i.test(bodyTxt)) {
      return JSON.stringify({ r: 'not_found' });
    }
    if (hasTikTokCaptcha()) {
      return JSON.stringify({ r: 'captcha' });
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
