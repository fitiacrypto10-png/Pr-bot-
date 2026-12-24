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

    function label(e) {
      if (!e) return '';
      var t = (e.innerText || e.textContent || '') + ' ' + (e.getAttribute && e.getAttribute('aria-label') || '');
      return t.replace(/\s+/g, ' ').trim();
    }

    function find(re) {
      var list = document.querySelectorAll('button, a, [role="button"], input[type="button"], input[type="submit"]');
      for (var i = 0; i < list.length; i++) {
        if (vis(list[i]) && re.test(label(list[i]))) {
          return list[i];
        }
      }
      return null;
    }

    function scrollAndClick(el) {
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

    function panelContainer(anchor) {
      var dialog = document.querySelector('[role="dialog"], .modal.show, .modal');
      if (dialog && vis(dialog)) {
        return dialog;
      }
      var root = anchor;
      for (var k = 0; k < 10 && root; k++) {
        var t = (root.innerText || '').replace(/\s+/g, ' ').trim();
        if (/(?:R[ÉE]COMPENSE|REWARD)/i.test(t) && /Instagram|TikTok|YouTube|Facebook|Twitter|Telegram|Threads/i.test(t)) {
          return root;
        }
        root = root.parentElement;
      }
      return null;
    }

    var start = find(/(?:^|\s)(?:Commencer|D[ée]marrer|Start task|Begin task)\b|^Start$/i);
    var check = find(/V[ée]rifier mon abonnement|(?:Verify|Check) (?:my )?follow/i)
      || find(/V[ée]rifier mon j['’]aime|(?:Verify|Check) (?:my )?like/i)
      || find(/Valider la t[âa]che|Validate task|Complete task/i)
      || find(/Rev[ée]rifier(?:\s+dans\s+\d+\s*s)?|Re-?verify(?:\s+in\s+\d+\s*s)?|Verify\s+in\s+\d+\s*s/i)
      || find(/(?:^|\s)(?:V[ée]rifier|Verify)\b/i);
    var close = find(/^(?:Fermer|Close)$/i);
    var nextTask = find(/T[âa]che suivante|Next task/i);
    var keepTask = find(/^(?:Garder la t[âa]che|Keep task)/i);
    var container = panelContainer(start || check || nextTask || keepTask || close);
    var text = container
      ? (container.innerText || '').replace(/\s+/g, ' ').trim()
      : (document.body ? document.body.innerText : '').replace(/\s+/g, ' ').trim();

    if (keepTask && !window.__pbForceCancel) {
      scrollAndClick(keepTask);
      return JSON.stringify({ r: 'inprogress', k: /j['’]aime|like/i.test(text) ? 'like' : 'follow', start: false, check: true, text: text.slice(0, 120) });
    }

    var confirmCancel = find(/^Oui,?\s*(?:l['’])?annuler|^Yes,?\s*cancel/i);
    if (confirmCancel && window.__pbForceCancel) {
      scrollAndClick(confirmCancel);
      return JSON.stringify({ r: 'cancelled' });
    }

    if (window.__pbForceCancel) {
      var cancelForce = find(/Annuler la t[âa]che|Cancel task/i);
      if (cancelForce) {
        scrollAndClick(cancelForce);
        return JSON.stringify({ r: 'confirming' });
      }
      var contForce = find(/\b(?:Continuer|Continue)\b/i);
      if (contForce) {
        scrollAndClick(contForce);
        return JSON.stringify({ r: 'opening' });
      }
      if (nextTask) {
        scrollAndClick(nextTask);
        return JSON.stringify({ r: 'next_task' });
      }
      if (close) {
        scrollAndClick(close);
        return JSON.stringify({ r: 'closed' });
      }
      return JSON.stringify({ r: 'none' });
    }

    // Scope alert checks to modal/alert first so background list text does not cause false positives
    var alertEl = document.querySelector('[role="alert"]');
    var alertText = alertEl && vis(alertEl) ? (alertEl.innerText || '').replace(/\s+/g, ' ').trim() : '';
    var inProgressRe = /Impossible de commencer la t[âa]che|Vous avez d[ée]j[àa] une t[âa]che en cours|already have a task in progress|cannot start task/i;
    if (inProgressRe.test(text) || inProgressRe.test(alertText)) {
      if (nextTask) {
        scrollAndClick(nextTask);
        return JSON.stringify({ r: 'next_task', text: text.slice(0, 120) });
      }
      var okAlert = find(/^(?:OK|Compris|Got it|Understood|Dismiss)$/i) || close;
      if (okAlert) {
        scrollAndClick(okAlert);
      }
      try { window.scrollTo(0, 0); } catch (e) {}
      return JSON.stringify({ r: 'inprogress_alert', text: text.slice(0, 120) });
    }

    // Detect already completed, expired, or unavailable tasks inside panel (FR + EN)
    var isExpiredOrDone = /d[ée]j[àa]\s+(?:[ée]t[ée]\s+)?compl[ée]t[ée]|expir[ée]e|indisponible|plus\s+disponible|termin[ée]e|d[ée]j[àa]\s+effectu[ée]e|already\s+(?:completed|done|submitted)|no\s+longer\s+available|unavailable|expired|task\s+(?:closed|ended)/i.test(text);
    if (isExpiredOrDone) {
      if (nextTask) {
        scrollAndClick(nextTask);
        return JSON.stringify({ r: 'next_task', expired: true });
      } else if (close) {
        scrollAndClick(close);
      }
      return JSON.stringify({ r: 'skipped', expired: true });
    }

    var isFollow = /(?:Abonnement|Follow)\s+(?:sur|on)\s+Instagram|Instagram\s*[-–·:]?\s*(?:Abonnement|Follow)/i.test(text);
    var isLike = /(?:J['’]aime|Like)\s+(?:sur|on)\s+Instagram|Instagram\s*[-–·:]?\s*(?:J['’]aime|Like)/i.test(text) && !isFollow;
    var isComment = /(?:Commenter|Commentaire|Comment)\s+(?:sur|on)\s+Instagram/i.test(text);
    var isOtherNetwork = /(?:sur|on)\s+(?:TikTok|YouTube|Facebook|Twitter|Threads|Telegram|Snapchat|LinkedIn|Reddit|Pinterest|Discord|Spotify|Twitch|X\b)/i.test(text) && !/Instagram/i.test(text);
    var allowFollow = window.__pbAllowFollow !== undefined ? !!window.__pbAllowFollow : !window.__pbAllowLike;
    var allowLike = !!window.__pbAllowLike;

    // Never start unwanted tasks (comment, other network, or disabled mode)
    var unwanted = isComment || isOtherNetwork || (text.length > 35 && container && !isFollow && !isLike)
      || (isLike && !allowLike) || (isFollow && !allowFollow);
    if (unwanted) {
      if (nextTask) {
        scrollAndClick(nextTask);
        return JSON.stringify({ r: 'next_task', text: text.slice(0, 120) });
      }
      var cancel = find(/Annuler la t[âa]che|Cancel task/i);
      if (cancel) {
        scrollAndClick(cancel);
        return JSON.stringify({ r: 'skipped', text: text.slice(0, 120) });
      }
      if (close) {
        scrollAndClick(close);
      }
      return JSON.stringify({ r: 'skipped', text: text.slice(0, 120) });
    }

    if (!start && !check && nextTask) {
      scrollAndClick(nextTask);
      return JSON.stringify({ r: 'next_task' });
    }

    var r = start ? 'start' : (check ? 'inprogress' : (close ? 'waiting' : 'next'));

    return JSON.stringify({
      r: r,
      k: isLike ? 'like' : 'follow',
      start: !!start,
      check: !!check,
      text: text.slice(0, 160)
    });
  } catch (err) {
    return JSON.stringify({ r: 'error', msg: String(err) });
  }
})()
