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

    function isGenericIgUrl(link) {
      try {
        var path = (link.replace(/^https?:\/\/[^\/]+/i, '').split(/[?#]/)[0] || '/').toLowerCase();
        if (path === '' || path === '/') return true;
        if (/^\/(?:accounts|legal|about|privacy|explore|terms|help|direct|developer|directory|topics|locations|web|lite|threads|api|graphql|static)(?:\/|$)/.test(path)) {
          return true;
        }
      } catch (e) {}
      return false;
    }

    function insta(raw) {
      if (!raw) {
        return null;
      }
      var u = String(raw);
      if (/(?:^|\/\/)(?:t\.me|telegram\.me|telegram\.org)|^(?:tg|telegram):\/\//i.test(u)) {
        return null;
      }
      try {
        u = decodeURIComponent(u);
      } catch (e) {
        u = String(raw);
      }
      // Unwrap l.instagram.com/?u=... redirect links
      var lRedir = u.match(/l\.instagram\.com\/\?[^#\s]*?u=([^&\s]+)/i);
      if (lRedir && lRedir[1]) {
        try { u = decodeURIComponent(lRedir[1]); } catch (e0) { u = lRedir[1]; }
      }
      // Check S.browser_fallback_url inside Android intent:// links first
      var fb = u.match(/browser_fallback_url=([^;\s]+)/);
      if (fb && fb[1]) {
        var fbUrl = fb[1];
        try { fbUrl = decodeURIComponent(fbUrl); } catch (e2) {}
        if (/instagram\.com|instagr\.am/i.test(fbUrl)) {
          u = fbUrl;
        }
      }
      // Strip #Intent;...;end suffix if present
      u = u.replace(/#Intent;[\s\S]*$/i, '');

      // Convert instagram://user?username=foo deep links to https://www.instagram.com/foo/
      var igDeepUser = u.match(/instagram:\/\/user\?[^#\s]*?username=([A-Za-z0-9_.]+)/i);
      if (igDeepUser && igDeepUser[1]) {
        return 'https://www.instagram.com/' + igDeepUser[1] + '/';
      }

      // Normalize instagr.am short domain to www.instagram.com
      u = u.replace(/(?:https?:\/\/)?(?:www\.)?instagr\.am\//i, 'https://www.instagram.com/');

      var m = u.match(/(?:https?:\/\/)?(?:[a-z0-9-]+\.)?instagram\.com\/[A-Za-z0-9_.\-\/?=&%#]+/i);
      if (!m) {
        return null;
      }
      var link = m[0].replace(/[.,;:'")\]]+$/, '');
      if (link.indexOf('http') !== 0) {
        link = 'https://' + link;
      }
      link = link.replace(/^(https?:\/\/(?:[a-z0-9-]+\.)?instagram\.com)\/_u\/([A-Za-z0-9_.]+)\/?/i, '$1/$2/');
      if (isGenericIgUrl(link)) {
        return null;
      }
      return link;
    }

    function inChromeNav(el) {
      return !!(el && el.closest && el.closest('header, footer, nav'));
    }

    function findModalRoot() {
      var dialog = document.querySelector('[role="dialog"], .modal.show, .modal');
      if (dialog && vis(dialog)) return dialog;
      var allButtons = document.querySelectorAll('button, a, [role="button"], input[type="button"], input[type="submit"]');
      for (var cb = 0; cb < allButtons.length; cb++) {
        var tb = ((allButtons[cb].innerText || allButtons[cb].textContent || '') + ' '
          + (allButtons[cb].getAttribute('aria-label') || '')).replace(/\s+/g, ' ').trim();
        if (vis(allButtons[cb]) && /^(?:Fermer|Close)$/i.test(tb)) {
          var rootM = allButtons[cb];
          for (var km = 0; km < 10 && rootM; km++) {
            var mt = (rootM.innerText || '').replace(/\s+/g, ' ').trim();
            if (/(?:R[ÉE]COMPENSE|REWARD)/i.test(mt) && /Instagram/i.test(mt)) {
              return rootM;
            }
            rootM = rootM.parentElement;
          }
        }
      }
      return null;
    }

    function searchScope(scope) {
      if (!scope) return null;
      var anchors = scope.querySelectorAll('a[href]');
      for (var i = 0; i < anchors.length; i++) {
        if (!vis(anchors[i]) || (scope === document && inChromeNav(anchors[i]))) continue;
        var l = insta(anchors[i].getAttribute('href') || anchors[i].href || '');
        if (l) return l;
      }
      var attrs = scope.querySelectorAll('[href], [data-href], [data-url], [data-link], input, textarea');
      for (var j = 0; j < attrs.length; j++) {
        var e = attrs[j];
        if (scope === document && inChromeNav(e)) continue;
        var v = e.getAttribute('href') || e.getAttribute('data-href') || e.getAttribute('data-url') || e.getAttribute('data-link') || e.value || '';
        var l2 = insta(v);
        if (l2) return l2;
      }
      return null;
    }

    // 1. Search strictly inside the active task modal/panel first (avoids grabbing PR.SOCIAL footer/header links!)
    var modalRoot = findModalRoot();
    var scopedLink = modalRoot ? searchScope(modalRoot) : null;
    if (scopedLink) {
      return JSON.stringify({ r: 'link', u: scopedLink });
    }
    if (modalRoot) {
      var modalTextLink = insta(modalRoot.innerText || '');
      if (modalTextLink) {
        return JSON.stringify({ r: 'link', u: modalTextLink });
      }
    }

    // 2. Fallback: search document outside header/footer/nav
    var docLink = searchScope(document);
    if (docLink) {
      return JSON.stringify({ r: 'link', u: docLink });
    }

    // 3. Last resort: body text scan
    var l3 = insta(document.body ? document.body.innerText : '');
    if (l3) {
      return JSON.stringify({ r: 'link', u: l3 });
    }

    var modal = modalRoot ? (modalRoot.innerText || '').replace(/\s+/g, ' ').trim() : '';
    var allowLike = !!window.__pbAllowLike;
    var allowFollow = window.__pbAllowFollow !== undefined ? !!window.__pbAllowFollow : !allowLike;
    var isFollow = /(?:Abonnement|Follow)\s+(?:sur|on)\s+Instagram/i.test(modal);
    var isLike = /(?:J['’]aime|Like)\s+(?:sur|on)\s+Instagram/i.test(modal) && !isFollow;
    var isComment = /(?:Commenter|Commentaire|Comment)\s+(?:sur|on)\s+Instagram/i.test(modal);
    if (isComment || (isLike && !allowLike) || (isFollow && !allowFollow)) {
      return JSON.stringify({ r: 'skipped' });
    }

    var buttons = document.querySelectorAll('button, a, [role="button"], input[type="button"], input[type="submit"]');
    for (var k = 0; k < buttons.length; k++) {
      var t = ((buttons[k].innerText || buttons[k].textContent || '') + ' ' + (buttons[k].getAttribute('aria-label') || ''))
        .replace(/\s+/g, ' ').trim();
      if (vis(buttons[k]) && /(?:^|\s)(?:Commencer|D[ée]marrer|Start task|Begin task)\b|^Start$/i.test(t)) {
        safeClick(buttons[k]);
        return JSON.stringify({ r: 'waiting' });
      }
    }

    for (var n = 0; n < buttons.length; n++) {
      var tn = ((buttons[n].innerText || buttons[n].textContent || '') + ' ' + (buttons[n].getAttribute('aria-label') || ''))
        .replace(/\s+/g, ' ').trim();
      if (vis(buttons[n]) && /T[âa]che suivante|Next task/i.test(tn)) {
        safeClick(buttons[n]);
        return JSON.stringify({ r: 'next_task' });
      }
    }

    var scrolled = false;
    var all = document.querySelectorAll('*');
    for (var s = 0; s < all.length && !scrolled; s++) {
      var el = all[s];
      if (el.scrollHeight > el.clientHeight + 40 && el.clientHeight > 120) {
        el.scrollTop = el.scrollTop + Math.round(el.clientHeight * 0.6);
        scrolled = true;
      }
    }
    if (!scrolled) {
      window.scrollBy(0, Math.round((window.innerHeight || 800) * 0.5));
    }

    var anchorsAll = document.querySelectorAll('a[href]');
    var seen = [];
    for (var z = 0; z < anchorsAll.length && seen.length < 3; z++) {
      var h = anchorsAll[z].getAttribute('href') || '';
      if (h) {
        seen.push(h.slice(0, 45));
      }
    }
    return JSON.stringify({ r: 'none', l: seen.join(' , ') });
  } catch (err) {
    return JSON.stringify({ r: 'error', msg: String(err) });
  }
})()
