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

    if (location.pathname.indexOf('/login') >= 0) {
      return JSON.stringify({ r: 'login' });
    }
    if (hasTikTokCaptcha()) {
      return JSON.stringify({ r: 'captcha' });
    }

    function isLikedBtn(btn) {
      if (!btn) return false;
      if (btn.getAttribute && btn.getAttribute('aria-pressed') === 'true') return true;
      var aria = ((btn.getAttribute && btn.getAttribute('aria-label')) || '').toLowerCase();
      if (/retirer.*j['’]aime|unlike|liked/.test(aria)) return true;
      var shapes = btn.querySelectorAll ? btn.querySelectorAll('svg, svg path, [data-e2e*="like-icon" i]') : [];
      for (var si = 0; si < shapes.length; si++) {
        var sEl = shapes[si];
        var cs = window.getComputedStyle ? getComputedStyle(sEl) : null;
        var fill = [
          sEl.getAttribute && sEl.getAttribute('fill') || '',
          cs ? (cs.fill || '') : '',
          cs ? (cs.color || '') : ''
        ].join(' ').toLowerCase();
        if (/fe2c55|rgb\(\s*254,\s*44,\s*85\s*\)|red/.test(fill)) return true;
      }
      return false;
    }

    var target = document.querySelector('[data-e2e="like-icon"], [data-e2e="browse-like-icon"], [data-e2e="feed-like-icon"], [data-e2e="video-like-button"]');
    var btn = target ? (target.closest('button, [role="button"]') || target) : null;
    if (btn && vis(btn)) {
      if (isLikedBtn(btn)) {
        return JSON.stringify({ r: 'already' });
      }
      if (safeClick(btn)) {
        return JSON.stringify({ r: 'clicked' });
      }
    }

    var all = document.querySelectorAll('button, [role="button"]');
    for (var i = 0; i < all.length; i++) {
      var b = all[i];
      if (!vis(b)) continue;
      var a = ((b.getAttribute && b.getAttribute('aria-label')) || '').toLowerCase();
      if (/^(?:j['’]aime|like|aimer la vid[ée]o|like video)\b/.test(a)) {
        if (isLikedBtn(b)) return JSON.stringify({ r: 'already' });
        if (safeClick(b)) return JSON.stringify({ r: 'clicked' });
      }
    }

    if (/Ouvrir dans TikTok|Open TikTok|Ouvrir l['’]application|Watch on TikTok|Get the full app experience|Regarder dans l['’]application/i.test(bodyTxt)) {
      return JSON.stringify({ r: 'open_app' });
    }

    return JSON.stringify({ r: 'none' });
  } catch (err) {
    return JSON.stringify({ r: 'error', msg: String(err) });
  }
})()
