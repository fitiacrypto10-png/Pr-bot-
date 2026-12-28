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

    var alertEl = document.querySelector('[role="alert"], .toast, [class*="toast" i], [class*="alert" i]');
    var alertText = alertEl && vis(alertEl) ? (alertEl.innerText || '').replace(/\s+/g, ' ').trim() : '';
    var apiSnap = window.__pbLastPrApi;
    var apiFresh = apiSnap && (Date.now() - Number(apiSnap.ts || 0)) < 10000 ? apiSnap : null;
    var followLockRe = /follows?\s+(?:are|currently)\s+(?:being\s+)?checked|abonnements?\s+(?:sont\s+)?en\s+cours\s+de\s+v[ée]rification/i;
    if ((apiFresh && apiFresh.followLock) || followLockRe.test(alertText)) {
      return JSON.stringify({ r: 'follow_review_lock', hint: (alertText || (apiFresh && apiFresh.msg) || 'Follows under review').slice(0, 140) });
    }
    if (apiFresh && apiFresh.status === 429) {
      return JSON.stringify({ r: 'rate_429', retryAfter: apiFresh.retryAfter || 30, hint: (apiFresh.msg || 'HTTP 429').slice(0, 140) });
    }
    if (apiFresh && apiFresh.status === 409) {
      return JSON.stringify({ r: 'conflict_409', hint: (apiFresh.msg || alertText || '409').slice(0, 140) });
    }
    var inProgressRe = /Impossible de commencer la t[âa]che|Vous avez d[ée]j[àa] une t[âa]che en cours|already have a task in progress|cannot start task|task already in progress/i;
    if (inProgressRe.test(alertText)) {
      var nextTask = find(/T[âa]che suivante|Next task/i);
      if (nextTask) {
        safeClick(nextTask);
        return JSON.stringify({ r: 'next_task' });
      }
      var closeInProg = find(/^(?:OK|Compris|Got it|Understood|Fermer|Close|Dismiss)$/i);
      if (closeInProg) safeClick(closeInProg);
      return JSON.stringify({ r: 'inprogress_alert' });
    }

    var targetPlatform = String(window.__pbTargetPlatform || 'instagram').toLowerCase() === 'tiktok' ? 'tiktok' : 'instagram';
    var otherNetworkRe = targetPlatform === 'tiktok'
      ? /\b(?:Instagram|You\s*Tube|Face\s*book|Twitter|Threads|Tele\s*gram|Snap\s*chat|Linked\s*In|Reddit|Pinterest|Discord|Spotify|Twitch|VK(?:ontakte)?|Rumble|Kick)\b|𝕏|(?:sur|on)\s+X\b/i
      : /\b(?:Tik\s*Tok|You\s*Tube|Face\s*book|Twitter|Threads|Tele\s*gram|Snap\s*chat|Linked\s*In|Reddit|Pinterest|Discord|Spotify|Twitch|VK(?:ontakte)?|Rumble|Kick)\b|𝕏|(?:sur|on)\s+X\b/i;
    var anyTaskTitleRe = /(?:(?:Abonnement|J['’]aime|Commentaire|Commenter|Comment|Follow|Like|Repost|Retweet|Partage|Share|Vue|View|Inscription|Sign\s*up|S['’]abonner|Suivre|Aimer)\s+(?:(?:[àa]\s+(?:un|une)\s+(?:compte|cha[îi]ne|profil|vid[ée]o|publication)\s+)?(?:(?:sur|on)\s+)?)?[A-Za-zÀ-ÿ0-9𝕏 ]+|(?:Tik\s*Tok|Instagram|You\s*Tube|Face\s*book|Twitter)\s*[-–·:]?\s*(?:Abonnement|J['’]aime|Follow|Like))/i;
    var igTaskTitleRe = /(?:Abonnement|J['’]aime|Follow|Like)\s+(?:sur|on)\s+Instagram|Instagram\s*[-–·:]?\s*(?:Abonnement|J['’]aime|Follow|Like)/i;
    var ttTaskTitleRe = /(?:Abonnement|S['’]abonner|Suivre|J['’]aime|Aimer|Follow|Like)(?:\s+(?:(?:[àa]\s+(?:un|une)\s+(?:compte|cha[îi]ne|profil|vid[ée]o|publication)\s+)?(?:(?:sur|on)\s+)?)?)?\s*Tik\s*Tok|Tik\s*Tok\s*[-–·:]?\s*(?:Abonnement|S['’]abonner|Suivre|J['’]aime|Aimer|Follow|Like)/i;
    var targetTaskTitleRe = targetPlatform === 'tiktok' ? ttTaskTitleRe : igTaskTitleRe;

    function findPanel(anchor) {
      var dialogs = document.querySelectorAll('[role="dialog"], [aria-modal="true"], .modal.show, .modal');
      for (var di = 0; di < dialogs.length; di++) {
        if (vis(dialogs[di])) return dialogs[di];
      }
      var root = anchor;
      for (var k = 0; k < 12 && root; k++) {
        if (root === document.body || root === document.documentElement) break;
        var t = (root.innerText || '').replace(/\s+/g, ' ').trim();
        if (t.length > 1400) break;
        if (/(?:R[ÉE]COMPENSE|REWARD|PLACES RESTANTES|SPOTS LEFT)/i.test(t) && anyTaskTitleRe.test(t)) {
          return root;
        }
        root = root.parentElement;
      }
      return null;
    }

    function headingOf(panel) {
      if (!panel) return '';
      var nodes = panel.querySelectorAll('h1, h2, h3, h4, strong, b, div, span, p');
      for (var i = 0; i < nodes.length; i++) {
        var el = nodes[i];
        if (!vis(el)) continue;
        var t = (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim();
        if (t.length >= 8 && t.length <= 90 && anyTaskTitleRe.test(t)) {
          var m = t.match(anyTaskTitleRe);
          if (m) return m[0];
        }
      }
      var txt = (panel.innerText || '').replace(/\s+/g, ' ').trim();
      var fm = txt.match(anyTaskTitleRe);
      return fm ? fm[0] : '';
    }

    function findClose(panel) {
      var byLabel = find(/^(?:Fermer|Close)$/i);
      if (byLabel) return byLabel;
      var scope = panel || document;
      var btns = scope.querySelectorAll('button, a, [role="button"]');
      for (var i = 0; i < btns.length; i++) {
        var el = btns[i];
        if (!vis(el)) continue;
        var aria = ((el.getAttribute && (el.getAttribute('aria-label') || el.getAttribute('title'))) || '').trim();
        var txt = (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim();
        if (/^(?:Fermer|Close|Dismiss)$/i.test(aria) || /^[×✕✖]$/.test(txt)) return el;
      }
      return null;
    }

    var start = find(/(?:^|\s)(?:Commencer|D[ée]marrer|Start task|Begin task)\b|^Start$/i);
    if (start) {
      var panel = findPanel(start);
      var heading = headingOf(panel);
      var isTarget = !!heading && targetTaskTitleRe.test(heading) && !otherNetworkRe.test(heading);
      var isComment = /(?:Commenter|Commentaire|Comment)\s+(?:sur|on)\s+Instagram/i.test(heading);
      if (!isTarget || isComment) {
        var closeBtn = findClose(panel);
        if (closeBtn) safeClick(closeBtn);
        return JSON.stringify({ r: 'skipped', reason: 'non_instagram', heading: heading.slice(0, 80) });
      }
      safeClick(start);
      return JSON.stringify({ r: 'started' });
    }

    var spotsTakenRe = /Toutes les places sont prises|derni[èe]re place|plus de places|aucune place|All spots (?:are )?taken|last spot|no spots? (?:left|available)/i;
    var nextTaskBtn = find(/T[âa]che suivante|Next task/i);
    if (nextTaskBtn) {
      var nPanel = findPanel(nextTaskBtn);
      var nHeading = headingOf(nPanel);
      var nText = nPanel ? (nPanel.innerText || '').replace(/\s+/g, ' ').trim() : '';
      if (nHeading && targetTaskTitleRe.test(nHeading) && !otherNetworkRe.test(nHeading) && spotsTakenRe.test(nText)) {
        safeClick(nextTaskBtn);
        return JSON.stringify({ r: 'next_task', spotsTaken: true });
      }
    }

    var close = findClose(null);
    return JSON.stringify({ r: close ? 'waiting' : 'none' });
  } catch (err) {
    return JSON.stringify({ r: 'error', msg: String(err) });
  }
})()
