(function () {
  function vis(e) {
    var r = e.getBoundingClientRect();
    if (r.width < 2 || r.height < 2) {
      return false;
    }
    var s = getComputedStyle(e);
    return s.visibility !== 'hidden' && s.display !== 'none' && s.opacity !== '0';
  }

  function insta(raw) {
    if (!raw) {
      return null;
    }
    var u = raw;
    try {
      u = decodeURIComponent(raw);
    } catch (e) {
      u = raw;
    }
    // Check S.browser_fallback_url inside Android intent:// links first
    var fb = u.match(/browser_fallback_url=([^;\s]+)/);
    if (fb && fb[1]) {
      var fbUrl = fb[1];
      try { fbUrl = decodeURIComponent(fbUrl); } catch (e2) {}
      if (/instagram\.com/i.test(fbUrl)) {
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
    return link;
  }

  var anchors = document.querySelectorAll('a[href]');
  for (var i = 0; i < anchors.length; i++) {
    if (!vis(anchors[i])) {
      continue;
    }
    var l = insta(anchors[i].getAttribute('href') || anchors[i].href || '');
    if (l) {
      return JSON.stringify({ r: 'link', u: l });
    }
  }

  var attrs = document.querySelectorAll('[href], [data-href], [data-url], input, textarea');
  for (var j = 0; j < attrs.length; j++) {
    var e = attrs[j];
    var v = e.getAttribute('href') || e.getAttribute('data-href') || e.getAttribute('data-url') || e.value || '';
    var l2 = insta(v);
    if (l2) {
      return JSON.stringify({ r: 'link', u: l2 });
    }
  }

  var l3 = insta(document.body ? document.body.innerText : '');
  if (l3) {
    return JSON.stringify({ r: 'link', u: l3 });
  }

  var modal = '';
  var closeBtn = null;
  var allButtons = document.querySelectorAll('button, a, [role="button"], input[type="button"], input[type="submit"]');
  for (var cb = 0; cb < allButtons.length; cb++) {
    var tb = ((allButtons[cb].innerText || allButtons[cb].textContent || '') + ' '
      + (allButtons[cb].getAttribute('aria-label') || '')).replace(/\s+/g, ' ').trim();
    if (vis(allButtons[cb]) && /^Fermer/i.test(tb)) {
      closeBtn = allButtons[cb];
      break;
    }
  }
  if (closeBtn) {
    var rootM = closeBtn;
    for (var km = 0; km < 10 && rootM; km++) {
      modal = (rootM.innerText || '').replace(/\s+/g, ' ').trim();
      if (/R[ÉE]COMPENSE/i.test(modal) && /Instagram/i.test(modal)) {
        break;
      }
      rootM = rootM.parentElement;
    }
  }

  var allowLike = !!window.__pbAllowLike;
  var allowFollow = window.__pbAllowFollow !== undefined ? !!window.__pbAllowFollow : !allowLike;
  var isFollow = /Abonnement sur Instagram/i.test(modal);
  var isLike = /(J['’]aime|Like) sur Instagram/i.test(modal) && !isFollow;
  var isComment = /Commenter sur Instagram/i.test(modal);
  if (isComment || (isLike && !allowLike) || (isFollow && !allowFollow)) {
    return JSON.stringify({ r: 'skipped' });
  }

  var buttons = document.querySelectorAll('button, a, [role="button"], input[type="button"], input[type="submit"]');
  for (var k = 0; k < buttons.length; k++) {
    var t = ((buttons[k].innerText || buttons[k].textContent || '') + ' ' + (buttons[k].getAttribute('aria-label') || ''))
      .replace(/\s+/g, ' ').trim();
    if (vis(buttons[k]) && /^Commencer/i.test(t)) {
      buttons[k].click();
      return JSON.stringify({ r: 'waiting' });
    }
  }

  var buttons2 = document.querySelectorAll('button, a, [role="button"], input[type="button"], input[type="submit"]');
  for (var n = 0; n < buttons2.length; n++) {
    var tn = ((buttons2[n].innerText || buttons2[n].textContent || '') + ' ' + (buttons2[n].getAttribute('aria-label') || ''))
      .replace(/\s+/g, ' ').trim();
    if (vis(buttons2[n]) && /T[âa]che suivante/i.test(tn)) {
      buttons2[n].click();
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

  var seen = [];
  for (var z = 0; z < anchors.length && seen.length < 3; z++) {
    var h = anchors[z].getAttribute('href') || '';
    if (h) {
      seen.push(h.slice(0, 45));
    }
  }
  return JSON.stringify({ r: 'none', l: seen.join(' , ') });
})()
