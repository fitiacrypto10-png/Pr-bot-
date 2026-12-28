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

    var targetPlatform = String(window.__pbTargetPlatform || 'instagram').toLowerCase() === 'tiktok' ? 'tiktok' : 'instagram';
    var otherNetworkRe = targetPlatform === 'tiktok'
      ? /\b(?:Instagram|You\s*Tube|Face\s*book|Twitter|Threads|Tele\s*gram|Snap\s*chat|Linked\s*In|Reddit|Pinterest|Discord|Spotify|Twitch|VK(?:ontakte)?|Rumble|Kick)\b|𝕏|(?:sur|on)\s+X\b/i
      : /\b(?:Tik\s*Tok|You\s*Tube|Face\s*book|Twitter|Threads|Tele\s*gram|Snap\s*chat|Linked\s*In|Reddit|Pinterest|Discord|Spotify|Twitch|VK(?:ontakte)?|Rumble|Kick)\b|𝕏|(?:sur|on)\s+X\b/i;
    var anyTaskTitleRe = /(?:(?:Abonnement|J['’]aime|Commentaire|Commenter|Comment|Follow|Like|Repost|Retweet|Partage|Share|Vue|View|Inscription|Sign\s*up|S['’]abonner|Suivre|Aimer)\s+(?:(?:[àa]\s+(?:un|une)\s+(?:compte|cha[îi]ne|profil|vid[ée]o|publication)\s+)?(?:(?:sur|on)\s+)?)?[A-Za-zÀ-ÿ0-9𝕏 ]+|(?:Tik\s*Tok|Instagram|You\s*Tube|Face\s*book|Twitter)\s*[-–·:]?\s*(?:Abonnement|J['’]aime|Follow|Like))/i;
    var screenshotTaskRe = /Ajoutez une capture d['’][ée]cran|Ajouter une capture|Upload(?: a)? screenshot|Add(?: a)? screenshot|screenshot required/i;

    function findSheetClose(root) {
      var byLabel = find(/^(?:Fermer|Close)$/i);
      if (byLabel) return byLabel;
      var scope = root || document;
      var btns = scope.querySelectorAll('button, a, [role="button"]');
      for (var i = 0; i < btns.length; i++) {
        var el = btns[i];
        if (!vis(el)) continue;
        var aria = ((el.getAttribute && (el.getAttribute('aria-label') || el.getAttribute('title'))) || '').trim();
        var txt = (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim();
        if (/^(?:Fermer|Close|Dismiss)$/i.test(aria) || /^[×✕✖]$/.test(txt)) {
          return el;
        }
      }
      if (root) {
        var rBox = root.getBoundingClientRect();
        for (var j = 0; j < btns.length; j++) {
          var b = btns[j];
          if (!vis(b)) continue;
          var br = b.getBoundingClientRect();
          var bt = (b.innerText || b.textContent || '').replace(/\s+/g, ' ').trim();
          if (bt === '' && b.querySelector && b.querySelector('svg')
            && br.width <= 52 && br.height <= 52
            && br.top >= rBox.top - 4 && br.top <= rBox.top + 96
            && br.right >= rBox.right - 96) {
            return b;
          }
        }
      }
      return null;
    }

    function panelContainer(anchor) {
      var dialogs = document.querySelectorAll('[role="dialog"], [aria-modal="true"], .modal.show, .modal');
      for (var di = 0; di < dialogs.length; di++) {
        if (vis(dialogs[di])) {
          return dialogs[di];
        }
      }
      var root = anchor;
      var best = null;
      for (var k = 0; k < 12 && root; k++) {
        if (root === document.body || root === document.documentElement) break;
        var t = (root.innerText || '').replace(/\s+/g, ' ').trim();
        if (t.length > 1400) break;
        var priceHits = t.match(/\$\s*\d+[.,]\d+/g);
        if (priceHits && priceHits.length >= 4) break;
        if ((/(?:R[ÉE]COMPENSE|REWARD|PLACES RESTANTES|SPOTS LEFT)/i.test(t) || screenshotTaskRe.test(t))
          && anyTaskTitleRe.test(t)) {
          best = root;
          break;
        }
        root = root.parentElement;
      }
      return best;
    }

    function getPanelHeadingText(container, fallbackText) {
      if (!container) return '';
      var nodes = container.querySelectorAll('h1, h2, h3, h4, strong, b, div, span, p');
      for (var i = 0; i < nodes.length; i++) {
        var el = nodes[i];
        if (!vis(el)) continue;
        var t = (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim();
        if (t.length >= 8 && t.length <= 90 && anyTaskTitleRe.test(t)) {
          var m = t.match(anyTaskTitleRe);
          if (m) return m[0];
        }
      }
      var fm = (fallbackText || '').match(anyTaskTitleRe);
      return fm ? fm[0] : '';
    }

    var start = find(/(?:^|\s)(?:Commencer|D[ée]marrer|Start task|Begin task)\b|^Start$/i);
    var check = find(/V[ée]rifier mon abonnement|(?:Verify|Check) (?:my )?follow/i)
      || find(/V[ée]rifier mon j['’]aime|(?:Verify|Check) (?:my )?like/i)
      || find(/Valider la t[âa]che|Validate task|Complete task/i)
      || find(/Rev[ée]rifier(?:\s+dans\s+\d+\s*s)?|Re-?verify(?:\s+in\s+\d+\s*s)?|Verify\s+in\s+\d+\s*s/i)
      || find(/(?:^|\s)(?:V[ée]rifier|Verify)\b/i);
    var nextTask = find(/T[âa]che suivante|Next task/i);
    var keepTask = find(/^(?:Garder la t[âa]che|Keep task)/i);
    var uploadShot = find(/Ajoutez une capture|Ajouter une capture|Upload(?: a)? screenshot|Add(?: a)? screenshot/i);
    var container = panelContainer(start || check || uploadShot || nextTask || keepTask || findSheetClose(null));
    var close = findSheetClose(container);
    var text = container
      ? (container.innerText || '').replace(/\s+/g, ' ').trim()
      : '';
    var headingText = getPanelHeadingText(container, text);

    if (keepTask && !window.__pbForceCancel) {
      scrollAndClick(keepTask);
      return JSON.stringify({ r: 'inprogress', k: /j['’]aime|like/i.test(headingText || text) ? 'like' : 'follow', start: false, check: true, text: (headingText || text).slice(0, 120) });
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
    var alertEl = document.querySelector('[role="alert"], .toast, [class*="toast" i], [class*="alert" i]');
    var alertText = alertEl && vis(alertEl) ? (alertEl.innerText || '').replace(/\s+/g, ' ').trim() : '';
    var apiSnap = window.__pbLastPrApi;
    var apiFresh = apiSnap && (Date.now() - Number(apiSnap.ts || 0)) < 10000 ? apiSnap : null;
    var followLockRe = /follows?\s+(?:are|currently)\s+(?:being\s+)?checked|abonnements?\s+(?:sont\s+)?en\s+cours\s+de\s+v[ée]rification/i;
    if ((apiFresh && apiFresh.followLock) || followLockRe.test(alertText) || (text && followLockRe.test(text))) {
      if (close) scrollAndClick(close);
      return JSON.stringify({ r: 'follow_review_lock', text: (alertText || (apiFresh && apiFresh.msg) || text).slice(0, 140) });
    }
    if (apiFresh && apiFresh.status === 429) {
      return JSON.stringify({ r: 'rate_429', retryAfter: apiFresh.retryAfter || 30, text: (apiFresh.msg || 'HTTP 429').slice(0, 140) });
    }
    if (apiFresh && apiFresh.status === 409) {
      return JSON.stringify({ r: 'conflict_409', text: (apiFresh.msg || alertText || '409').slice(0, 140) });
    }
    var inProgressRe = /Impossible de commencer la t[âa]che|Vous avez d[ée]j[àa] une t[âa]che en cours|already have a task in progress|cannot start task|task already in progress/i;
    if ((text && inProgressRe.test(text)) || inProgressRe.test(alertText)) {
      var okAlert = find(/^(?:OK|Compris|Got it|Understood|Dismiss)$/i) || close;
      if (okAlert) {
        scrollAndClick(okAlert);
      }
      try { window.scrollTo(0, 0); } catch (e) {}
      return JSON.stringify({ r: 'inprogress_alert', text: (headingText || text || alertText).slice(0, 120) });
    }

    // No panel container isolated yet — never fall back to document.body (which leaks background Instagram cards)!
    if (!container) {
      if (close) {
        scrollAndClick(close);
      }
      return JSON.stringify({ r: 'skipped', text: 'no_panel_container' });
    }

    // Detect already completed, expired, unavailable, or "all spots taken" inside panel (FR + EN)
    var spotsTakenRe = /Toutes les places sont prises|derni[èe]re place|plus de places|aucune place|All spots (?:are )?taken|last spot|no spots? (?:left|available)/i;
    var isSpotsTaken = spotsTakenRe.test(text);
    var isExpiredOrDone = /d[ée]j[àa]\s+(?:[ée]t[ée]\s+)?compl[ée]t[ée]|expir[ée]e|indisponible|plus\s+disponible|termin[ée]e|d[ée]j[àa]\s+effectu[ée]e|already\s+(?:completed|done|submitted)|no\s+longer\s+available|unavailable|expired|task\s+(?:closed|ended)/i.test(text);

    // STRICT TARGET-NETWORK CLASSIFICATION using the isolated sheet title first!
    var titleToCheck = headingText || text;
    var isFollow = targetPlatform === 'tiktok'
      ? /(?:Abonnement|S['’]abonner|Suivre|Follow)(?:\s+(?:(?:[àa]\s+(?:un|une)\s+(?:compte|cha[îi]ne|profil)\s+)?(?:(?:sur|on)\s+)?)?)?\s*Tik\s*Tok|Tik\s*Tok\s*[-–·:]?\s*(?:Abonnement|S['’]abonner|Suivre|Follow)/i.test(titleToCheck)
      : /(?:Abonnement|Follow)\s+(?:sur|on)\s+Instagram|Instagram\s*[-–·:]?\s*(?:Abonnement|Follow)/i.test(titleToCheck);
    var isLike = targetPlatform === 'tiktok'
      ? /(?:J['’]aime|Aimer|Like)(?:\s+(?:(?:une\s+vid[ée]o\s+)?(?:(?:sur|on)\s+)?)?)?\s*Tik\s*Tok|Tik\s*Tok\s*[-–·:]?\s*(?:J['’]aime|Aimer|Like)/i.test(titleToCheck) && !isFollow
      : /(?:J['’]aime|Like)\s+(?:sur|on)\s+Instagram|Instagram\s*[-–·:]?\s*(?:J['’]aime|Like)/i.test(titleToCheck) && !isFollow;
    var isComment = targetPlatform === 'tiktok'
      ? /(?:Commenter|Commentaire|Comment)(?:\s+(?:(?:sur|on)\s+)?)?\s*Tik\s*Tok/i.test(titleToCheck)
      : /(?:Commenter|Commentaire|Comment)\s+(?:sur|on)\s+Instagram/i.test(titleToCheck);
    var isOtherNetwork = otherNetworkRe.test(titleToCheck);
    var isScreenshot = !!uploadShot || screenshotTaskRe.test(text);
    var allowFollow = window.__pbAllowFollow !== undefined ? !!window.__pbAllowFollow : !window.__pbAllowLike;
    var allowLike = !!window.__pbAllowLike;

    // Never start or jump via Next task on unwanted tasks (TikTok, LinkedIn, X, comment, screenshot, or disabled mode).
    // Close the sheet directly so PR SRY stays strictly on Instagram!
    var unwanted = isOtherNetwork || isComment || isScreenshot
      || (!isFollow && !isLike)
      || (isLike && !allowLike) || (isFollow && !allowFollow);
    if (unwanted) {
      if (close) {
        scrollAndClick(close);
      }
      return JSON.stringify({
        r: 'skipped',
        wrongNetwork: isOtherNetwork || (!isFollow && !isLike),
        screenshot: isScreenshot,
        text: (headingText || text).slice(0, 120)
      });
    }

    // Verified Instagram sheet with "All spots taken" / expired / no Start button: chain straight to Next task instantly!
    if (isSpotsTaken || isExpiredOrDone || (!start && !check && nextTask)) {
      if (nextTask) {
        scrollAndClick(nextTask);
        return JSON.stringify({
          r: 'next_task',
          spotsTaken: isSpotsTaken,
          expired: isExpiredOrDone,
          text: (headingText || text).slice(0, 120)
        });
      }
      if (close) {
        scrollAndClick(close);
      }
      return JSON.stringify({ r: 'skipped', expired: isExpiredOrDone, spotsTaken: isSpotsTaken, text: (headingText || text).slice(0, 120) });
    }

    var r = start ? 'start' : (check ? 'inprogress' : (close ? 'waiting' : 'next'));

    return JSON.stringify({
      r: r,
      k: isLike ? 'like' : 'follow',
      start: !!start,
      check: !!check,
      text: (headingText || text).slice(0, 160)
    });
  } catch (err) {
    return JSON.stringify({ r: 'error', msg: String(err) });
  }
})()
