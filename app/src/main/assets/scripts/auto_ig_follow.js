(function () {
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

  var body = document.body ? document.body.innerText : '';
  var rate = /R[ée]essayer plus tard|limitons la fr[ée]quence|Action Blocked|Try Again Later|We restrict certain activity/i.test(body);
  var unavailable = /Cette page n['’]est malheureusement pas disponible|Sorry, this page isn['’]t available|Page introuvable|Lien cass[ée]/i.test(body);

  if (document.querySelector('input[name="password"]')) {
    return JSON.stringify({ r: 'login', rate: rate });
  }
  if (unavailable) {
    return JSON.stringify({ r: 'unavailable', rate: rate });
  }

  var els = document.querySelectorAll('button, div[role="button"], a[role="button"]');
  var follow = null;
  var following = null;
  for (var i = 0; i < els.length; i++) {
    if (!vis(els[i])) {
      continue;
    }
    var t = (els[i].innerText || '').replace(/\s+/g, ' ').trim();
    if (!follow && /^(Suivre|S['’]abonner|Follow|Follow Back|Suivre en retour)$/i.test(t)) {
      follow = els[i];
    }
    if (!following && /^(Suivi|Suivant|Following|Abonn[ée]|Demand[ée]|Requested|Vous suivez)/i.test(t)) {
      following = els[i];
    }
  }

  // Already followed: the button says Suivi, or the profile offers "Se désabonner".
  var alreadyText = /Se d[ée]sabonner|Vous suivez|Abonnement en cours/i.test(body);

  if (following || alreadyText) {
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
})()
