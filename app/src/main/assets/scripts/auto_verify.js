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

    function isDisabled(e) {
      if (!e) return true;
      if (e.disabled === true) return true;
      var ad = e.getAttribute ? e.getAttribute('aria-disabled') : null;
      return ad === 'true';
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

    var targetPlatform = String(window.__pbTargetPlatform || 'instagram').toLowerCase() === 'tiktok' ? 'tiktok' : 'instagram';
    var anyTaskTitleRe = /(?:(?:Abonnement|J['’]aime|Commentaire|Commenter|Comment|Follow|Like|Repost|Retweet|Partage|Share|Vue|View|Inscription|Sign\s*up|S['’]abonner|Suivre|Aimer)\s+(?:(?:[àa]\s+(?:un|une)\s+(?:compte|cha[îi]ne|profil|vid[ée]o|publication)\s+)?(?:(?:sur|on)\s+)?)?[A-Za-zÀ-ÿ0-9𝕏 ]+|(?:Tik\s*Tok|Instagram|You\s*Tube|Face\s*book|Twitter)\s*[-–·:]?\s*(?:Abonnement|J['’]aime|Follow|Like))/i;
    var otherNetworkRe = targetPlatform === 'tiktok'
      ? /\b(?:Instagram|You\s*Tube|Face\s*book|Twitter|Threads|Tele\s*gram|Snap\s*chat|Linked\s*In|Reddit|Pinterest|Discord|Spotify|Twitch|VK(?:ontakte)?|Rumble|Kick)\b|𝕏|(?:sur|on)\s+X\b/i
      : /\b(?:Tik\s*Tok|You\s*Tube|Face\s*book|Twitter|Threads|Tele\s*gram|Snap\s*chat|Linked\s*In|Reddit|Pinterest|Discord|Spotify|Twitch|VK(?:ontakte)?|Rumble|Kick)\b|𝕏|(?:sur|on)\s+X\b/i;

    function panelTextFor(anchorEl) {
      var dialogs = document.querySelectorAll('[role="dialog"], [aria-modal="true"], .modal.show, .modal');
      for (var di = 0; di < dialogs.length; di++) {
        if (vis(dialogs[di])) return (dialogs[di].innerText || '').replace(/\s+/g, ' ').trim();
      }
      var root = anchorEl;
      for (var k = 0; k < 12 && root; k++) {
        if (root === document.body || root === document.documentElement) break;
        var pt = (root.innerText || '').replace(/\s+/g, ' ').trim();
        if (pt.length > 1400) break;
        if (pt.length > 35 && (/(?:R[ÉE]COMPENSE|REWARD|PLACES RESTANTES|SPOTS LEFT)/i.test(pt) && anyTaskTitleRe.test(pt))) {
          return pt;
        }
        root = root.parentElement;
      }
      return '';
    }

    var mode = window.__pbVerifyMode || 'click';
    var fullText = (document.body ? document.body.innerText : '').replace(/\s+/g, ' ').trim();

    // Detect "Revérifier dans Xs" / "Verify in Xs" countdown button
    var reverifyCountdownBtn = find(/Rev[ée]rifier\s+dans\s+\d+\s*s|Re-?verify\s+in\s+\d+\s*s/i)
      || find(/(?:V[ée]rifier\s+dans|Verify\s+in)\s+\d+\s*s/i);
    var countdownSecs = 0;
    if (reverifyCountdownBtn) {
      var cm = label(reverifyCountdownBtn).match(/(\d+)\s*s/i);
      if (cm && cm[1]) countdownSecs = parseInt(cm[1], 10) || 2;
      if (countdownSecs < 1) countdownSecs = 2;
    }

    // Active verify / reverify button (not locked by countdown)
    var check = find(/V[ée]rifier mon abonnement|(?:Verify|Check) (?:my )?follow/i)
      || find(/V[ée]rifier mon j['’]aime|(?:Verify|Check) (?:my )?like/i)
      || find(/Valider la t[âa]che|Validate task|Complete task/i)
      || find(/^(?:Rev[ée]rifier|Re-?verify|Verify)$/i)
      || find(/(?:^|\s)(?:Rev[ée]rifier|V[ée]rifier|Verify)\b/i);

    if (check && (/dans\s+\d+\s*s|in\s+\d+\s*s/i.test(label(check)) || isDisabled(check))) {
      var cm2 = label(check).match(/(\d+)\s*s/i);
      if (cm2 && cm2[1] && countdownSecs === 0) countdownSecs = parseInt(cm2[1], 10) || 2;
      if (!reverifyCountdownBtn) reverifyCountdownBtn = check;
      check = null;
    }

    var nextTask = find(/T[âa]che suivante|Next task/i);
    var cont = find(/\b(?:Continuer|Continue)\b/i);
    var close = find(/^(?:Fermer|Close)$/i);
    var keepTask = find(/^(?:Garder la t[âa]che|Keep task)/i);
    var confirmCancel = find(/^Oui,?\s*(?:l['’])?annuler|^Yes,?\s*cancel/i);

    var rawPopupClose = find(/^(?:OK|Compris|Got it|Understood|Fermer l['’]alerte|Close alert|Dismiss)$/i)
      || document.querySelector('[role="alert"] button');
    var popupClose = (rawPopupClose
      && rawPopupClose !== check
      && rawPopupClose !== reverifyCountdownBtn
      && rawPopupClose !== nextTask
      && rawPopupClose !== cont
      && rawPopupClose !== keepTask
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

    var anchor = check || reverifyCountdownBtn || close || keepTask;
    var diagText = anchor ? panelTextFor(anchor) : fullText.slice(0, 700);
    var alertBox = document.querySelector('[role="alert"]');
    var alertText = alertBox && vis(alertBox) ? (alertBox.innerText || '').replace(/\s+/g, ' ').trim() : '';

    var apiSnap = window.__pbLastPrApi;
    var apiFresh = apiSnap && (Date.now() - Number(apiSnap.ts || 0)) < 10000 ? apiSnap : null;
    var followLockRe = /follows?\s+(?:are|currently)\s+(?:being\s+)?checked|abonnements?\s+(?:sont\s+)?en\s+cours\s+de\s+v[ée]rification/i;
    var followLock = (apiFresh && apiFresh.followLock) || followLockRe.test(diagText + ' ' + alertText);
    var apiRate429 = apiFresh && apiFresh.status === 429;
    var apiConflict409 = apiFresh && apiFresh.status === 409;

    var alreadyInProgress = /Impossible de commencer la t[âa]che|Vous avez d[ée]j[àa] une t[âa]che en cours|already have a task in progress|cannot start task|task already in progress/i.test(alertText || fullText);
    var tooFast = !!reverifyCountdownBtn
      || /un peu trop vite|trop vite|veuillez patienter quelques secondes|puis v[ée]rifiez de nouveau|too fast|wait a (?:few seconds|moment)|try again in|rev[ée]rifier dans|re-?verify in|verify in \d+\s*s/i.test(diagText + ' ' + alertText);
    var notDone = !tooFast && /vous n['’][êe]tes pas abonn[ée]|n['’]avez pas aim[ée]|n['’]avez pas lik[ée]|pas encore abonn[ée]|pas encore aim[ée]|veuillez d['’]abord|abonnez-vous d['’]abord|aimez la publication d['’]abord|action non effectu[ée]e|not followed|not liked|haven['’]t followed|haven['’]t liked|didn['’]t follow|didn['’]t like|please follow|please like|follow first|like the post first|action not completed|not completed|v[ée]rification [ée]chou[ée]e|impossible de v[ée]rifier|verification failed|unable to verify|could not verify/i.test(diagText + ' ' + alertText);
    var waitRetry = tooFast || /veuillez patienter|r[ée]essayer|attendez|please wait|try again|v[ée]rifiez votre connexion|check your connection/i.test(diagText + ' ' + alertText);
    var expired = /d[ée]j[àa]\s+(?:[ée]t[ée]\s+)?compl[ée]t[ée]|expir[ée]e|indisponible|plus\s+disponible|termin[ée]e|annul[ée]e|already (?:completed|done|submitted)|no longer available|unavailable|expired|cancel{1,2}ed/i.test(diagText);
    var rate = /limite|trop de tentatives|rate limit|too many attempts|slow down|hourly limit|daily limit|bloque|blocked/i.test(fullText);
    var confirmedToast = /t[âa]che valid[ée]e|r[ée]compense attribu[ée]e|vous avez gagn[ée]|succ[èe]s|cr[ée]dit[ée]e?|task (?:validated|completed|approved)|reward (?:credited|awarded|earned)|you earned|\bsuccess\b|\bverified\b/i.test(alertText || fullText);

    // Check if PR.SOCIAL is still mid-verification spinner ("Vérification...")
    var verifyingInFlight = !!find(/^V[ée]rification(?:\.\.\.|…)?$|^Verifying(?:\.\.\.|…)?$/i);

    var obstacle = 'none';
    if (followLock) obstacle = 'follow_review_lock';
    else if (apiRate429) obstacle = 'rate_429';
    else if (apiConflict409 && !check) obstacle = 'conflict_409';
    else if (alreadyInProgress && !check && !reverifyCountdownBtn) obstacle = 'already_in_progress';
    else if (tooFast) obstacle = 'too_fast';
    else if (notDone) obstacle = 'not_done';
    else if (expired) obstacle = 'expired';
    else if (waitRetry) obstacle = 'wait_retry';
    else if (rate) obstacle = 'rate';
    else if (popupClose && vis(popupClose)) obstacle = 'popup_blocking';

    // Network safety guard: check the sheet's own heading — never verify non-Instagram tasks
    var titleMatch = (diagText || '').match(anyTaskTitleRe);
    var taskHeading = titleMatch ? titleMatch[0] : '';
    if (check && taskHeading && otherNetworkRe.test(taskHeading)) {
      return JSON.stringify({ r: 'none', obstacle: 'wrong_network' });
    }

    // CHECK-ONLY MODE: Confirm whether the prior Verify click actually succeeded
    if (mode === 'check_only') {
      var apiEligibleConfirmed = !!(apiFresh && /\/api-check/i.test(apiFresh.url) && apiFresh.ok && apiFresh.eligible === true);
      var hasAnyPendingUi = !!check || !!reverifyCountdownBtn || verifyingInFlight || tooFast || notDone || alreadyInProgress || !!keepTask;
      var isConfirmed = !hasAnyPendingUi && (
        (!close)
        || confirmedToast
        || !!nextTask
        || apiEligibleConfirmed
      );
      if (isConfirmed) {
        return JSON.stringify({
          r: 'confirmed',
          hasContinue: !!cont,
          hasNextTask: !!nextTask,
          viaApi: apiEligibleConfirmed,
          obstacle: 'none'
        });
      }
      return JSON.stringify({
        r: 'still_pending',
        obstacle: obstacle,
        waitSeconds: apiRate429 ? (apiFresh.retryAfter || 30) : (countdownSecs > 0 ? countdownSecs : (tooFast ? 3 : 0)),
        hasCheck: !!check,
        hasCountdown: !!reverifyCountdownBtn,
        verifyingInFlight: verifyingInFlight,
        hasContinue: !!cont,
        hasClose: !!close,
        hasNextTask: !!nextTask,
        hasPopup: !!(popupClose && vis(popupClose)),
        hint: (apiFresh && apiFresh.msg ? apiFresh.msg : diagText).slice(0, 140)
      });
    }

    // If the inline cancel confirmation ("Annuler cette tâche ?") popped up accidentally,
    // KEEP the task unless explicit forceCancel is requested so we never throw away a followed task!
    if (keepTask && !window.__pbForceCancel) {
      safeClick(keepTask);
      return JSON.stringify({ r: 'kept_task', obstacle: 'cancel_prompt_dismissed', hint: 'Garder la tâche' });
    }
    if (confirmCancel && window.__pbForceCancel) {
      safeClick(confirmCancel);
      return JSON.stringify({ r: 'obstacle', obstacle: 'cancel_prompt', hint: 'Confirmation annulation' });
    }

    if (followLock) {
      return JSON.stringify({
        r: 'obstacle',
        obstacle: 'follow_review_lock',
        hint: (apiFresh && apiFresh.msg ? apiFresh.msg : diagText).slice(0, 140)
      });
    }
    if (apiRate429) {
      return JSON.stringify({
        r: 'obstacle',
        obstacle: 'rate_429',
        waitSeconds: apiFresh.retryAfter || 30,
        hint: (apiFresh.msg || 'HTTP 429').slice(0, 140)
      });
    }

    // If countdown button "Revérifier dans Xs" is active, wait cleanly on PR.SOCIAL (never reload Instagram!)
    if (reverifyCountdownBtn) {
      return JSON.stringify({
        r: 'wait_countdown',
        obstacle: 'too_fast',
        waitSeconds: countdownSecs > 0 ? countdownSecs : 2,
        hint: label(reverifyCountdownBtn)
      });
    }

    // If still showing "Vérification..." spinner, let it finish before clicking again
    if (verifyingInFlight && !check) {
      return JSON.stringify({
        r: 'wait_countdown',
        obstacle: 'verifying',
        waitSeconds: 1,
        hint: 'Vérification en cours'
      });
    }

    // CLICK MODE: Handle in-progress alert ONLY if we don't already have the Verify button open
    if (alreadyInProgress && !check) {
      if (nextTask) {
        safeClick(nextTask);
        return JSON.stringify({
          r: 'obstacle',
          obstacle: 'next_task_clicked',
          hasContinue: !!cont,
          hint: fullText.slice(0, 120)
        });
      }
      if (cont) {
        safeClick(cont);
        return JSON.stringify({ r: 'resumed', obstacle: 'already_in_progress', hasContinue: true });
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
