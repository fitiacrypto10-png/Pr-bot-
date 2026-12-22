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

    function els() {
      return document.querySelectorAll('button, a, [role="button"], input[type="button"], input[type="submit"]');
    }

    function find(re) {
      var list = els();
      for (var i = 0; i < list.length; i++) {
        if (vis(list[i]) && re.test(label(list[i]))) {
          return list[i];
        }
      }
      return null;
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

    function panelTextFor(anchorEl) {
      var root = anchorEl;
      for (var k = 0; k < 12 && root; k++) {
        var pt = (root.innerText || '').replace(/\s+/g, ' ').trim();
        if (pt.length > 35 && (/(?:R[ÉE]COMPENSE|REWARD)/i.test(pt) || /€|\$/.test(pt) || /Instagram/i.test(pt))) {
          return pt;
        }
        root = root.parentElement;
      }
      return (document.body ? document.body.innerText : '').replace(/\s+/g, ' ').trim();
    }

    var mode = window.__pbVerifyMode || 'click';
    var fullText = (document.body ? document.body.innerText : '').replace(/\s+/g, ' ').trim();
    var check = find(/V[ée]rifier mon abonnement|Verify (?:my )?follow/i)
      || find(/V[ée]rifier mon j['’]aime|Verify (?:my )?like/i)
      || find(/Valider la t[âa]che|Validate task|Complete task/i)
      || find(/(?:^|\s)(?:V[ée]rifier|Verify)\b/i);
    var nextTask = find(/T[âa]che suivante|Next task/i);
    var cont = find(/\bContinuer\b/i);
    var close = find(/^(?:Fermer|Close)$/i);
    var confirmCancel = find(/^Oui, l['’]annuler|^Yes, cancel/i);

    var rawPopupClose = find(/^(OK|Compris|Fermer l['’]alerte|Dismiss)$/i)
      || document.querySelector('[role="alert"] button');
    var popupClose = (rawPopupClose
      && rawPopupClose !== check
      && rawPopupClose !== nextTask
      && rawPopupClose !== cont
      && rawPopupClose !== confirmCancel)
      ? rawPopupClose
      : null;

    if (mode === 'next_task') {
      if (nextTask) {
        safeClick(nextTask);
        return JSON.stringify({ r: 'next_clicked' });
      }
      return JSON.stringify({ r: 'none' });
    }

    var diagText = check ? panelTextFor(check) : (close ? panelTextFor(close) : fullText.slice(0, 700));
    var alertBox = document.querySelector('[role="alert"]');
    var alertText = alertBox && vis(alertBox) ? (alertBox.innerText || '').replace(/\s+/g, ' ').trim() : '';
    var alreadyInProgress = /Impossible de commencer la t[âa]che|Vous avez d[ée]j[àa] une t[âa]che en cours|already have a task in progress/i.test(alertText || fullText);
    var notDone = /vous n['’][êe]tes pas abonn[ée]|n['’]avez pas aim[ée]|n['’]avez pas lik[ée]|pas encore abonn[ée]|pas encore aim[ée]|veuillez d['’]abord|abonnez-vous d['’]abord|aimez la publication d['’]abord|action non effectu[ée]e|not followed|not liked|haven['’]t followed|haven['’]t liked|v[ée]rification [ée]chou[ée]e|impossible de v[ée]rifier|verification failed/i.test(fullText);
    var waitRetry = /veuillez patienter|r[ée]essayer|trop vite|attendez|please wait|try again|v[ée]rifiez votre connexion/i.test(fullText);
    var expired = /d[ée]j[àa]\s+(?:[ée]t[ée]\s+)?compl[ée]t[ée]|expir[ée]e|indisponible|plus\s+disponible|termin[ée]e|annul[ée]e|already completed|expired/i.test(diagText);
    var rate = /limite|trop de tentatives|rate limit|bloque/i.test(fullText);
    var confirmedToast = /t[âa]che valid[ée]e|r[ée]compense attribu[ée]e|vous avez gagn[ée]|succ[èe]s|cr[ée]dit[ée]e?|task (?:validated|completed)|reward credited/i.test(alertText || fullText);

    var obstacle = 'none';
    if (alreadyInProgress) obstacle = 'already_in_progress';
    else if (notDone) obstacle = 'not_done';
    else if (expired) obstacle = 'expired';
    else if (waitRetry) obstacle = 'wait_retry';
    else if (rate) obstacle = 'rate';
    else if (popupClose && vis(popupClose)) obstacle = 'popup_blocking';

    // Network safety guard: never verify non-Instagram tasks
    if (check) {
      var other = /(?:sur|on) (TikTok|YouTube|Facebook|Twitter|Threads|Telegram)/i.test(diagText)
        && !/(?:sur|on) Instagram/i.test(diagText);
      if (other) {
        return JSON.stringify({ r: 'none', obstacle: 'wrong_network' });
      }
    }

    // CHECK-ONLY MODE: Confirm whether the prior Verify click actually succeeded
    if (mode === 'check_only') {
      var isConfirmed = (!notDone && !alreadyInProgress) && (
        (!check && !close)
        || (confirmedToast && !check)
        || (!check && !!nextTask)
      );
      if (isConfirmed) {
        return JSON.stringify({
          r: 'confirmed',
          hasContinue: !!cont,
          hasNextTask: !!nextTask,
          obstacle: 'none'
        });
      }
      return JSON.stringify({
        r: 'still_pending',
        obstacle: obstacle,
        hasCheck: !!check,
        hasContinue: !!cont,
        hasClose: !!close,
        hasNextTask: !!nextTask,
        hasPopup: !!(popupClose && vis(popupClose)),
        hint: diagText.slice(0, 140)
      });
    }

    // CLICK MODE: Dismiss blocking obstacle alert or click Vérifier / Valider / Continuer
    if (alreadyInProgress) {
      if (nextTask) {
        safeClick(nextTask);
        return JSON.stringify({
          r: 'obstacle',
          obstacle: 'next_task_clicked',
          hasContinue: !!cont,
          hint: fullText.slice(0, 120)
        });
      }
      if (popupClose && vis(popupClose)) safeClick(popupClose);
      else if (close) safeClick(close);
      try { window.scrollTo(0, 0); } catch (e) {}
      return JSON.stringify({
        r: 'obstacle',
        obstacle: 'already_in_progress',
        hasContinue: !!cont,
        hint: fullText.slice(0, 120)
      });
    }

    if (confirmCancel) {
      safeClick(confirmCancel);
      return JSON.stringify({ r: 'obstacle', obstacle: 'cancel_prompt', hint: 'Confirmation annulation' });
    }

    if (popupClose && vis(popupClose) && !check) {
      safeClick(popupClose);
      return JSON.stringify({
        r: 'obstacle',
        obstacle: 'popup_blocking',
        hasContinue: !!cont,
        hint: fullText.slice(0, 120)
      });
    }

    if (check) {
      var taskKind = /j['’]aime|like/i.test(label(check)) || /(?:J['’]aime|Like)\s+(?:sur|on)\s+Instagram/i.test(diagText) ? 'like' : 'follow';
      safeClick(check);
      return JSON.stringify({
        r: 'clicked_verify',
        k: taskKind,
        obstacle: obstacle,
        hasNextTask: !!nextTask,
        hasPopup: !!(popupClose && vis(popupClose)),
        hint: diagText.slice(0, 120)
      });
    }

    if (expired) {
      if (nextTask) safeClick(nextTask);
      else if (close) safeClick(close);
      return JSON.stringify({ r: 'obstacle', obstacle: nextTask ? 'next_task_clicked' : 'expired', hint: diagText.slice(0, 120) });
    }

    if (cont) {
      safeClick(cont);
      return JSON.stringify({ r: 'resumed', obstacle: obstacle, hasContinue: true });
    }

    return JSON.stringify({
      r: 'none',
      obstacle: obstacle,
      hasContinue: false,
      hasClose: !!close,
      hasNextTask: !!nextTask,
      hint: diagText.slice(0, 140)
    });
  } catch (err) {
    return JSON.stringify({ r: 'error', msg: String(err) });
  }
})()
