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

    function findTaskCard(btn) {
      var cur = btn;
      var best = btn;
      for (var d = 0; d < 6 && cur && cur.parentElement; d++) {
        var parent = cur.parentElement;
        if (!parent || parent === document.body || parent === document.documentElement) break;
        var pt = (parent.innerText || '').replace(/\s+/g, ' ').trim();
        if (pt.length > 420) break;
        var taskMatches = pt.match(/(?:Abonnement|J['’]aime|Follow|Like)\s+(?:sur|on)\s+Instagram/gi);
        if (taskMatches && taskMatches.length > 1) break;
        best = parent;
        if (/\$\s*\d+[.,]\d+/.test(pt) && pt.length >= 25) {
          return parent;
        }
        cur = parent;
      }
      return best;
    }

    var password = document.querySelector('input[type=password]');
    if (password && vis(password)) {
      return JSON.stringify({ r: 'login' });
    }

    // La page "Mes taches" est un historique : jamais de selection dessus.
    if (location.href.indexOf('/my-tasks') >= 0) {
      return JSON.stringify({ r: 'none' });
    }

    window.__pbTried = window.__pbTried || {};
    window.__pbKnownTasks = window.__pbKnownTasks || {};

    var alertBox = document.querySelector('[role="alert"], [role="dialog"], .modal.show, .modal');
    var alertText = alertBox && vis(alertBox) ? (alertBox.innerText || '').replace(/\s+/g, ' ').trim() : '';
    var bodyTextNow = (document.body ? document.body.innerText : '').replace(/\s+/g, ' ').trim();
    var inProgressRe = /Impossible de commencer la t[âa]che|Vous avez d[ée]j[àa] une t[âa]che en cours|already have a task in progress|cannot start task/i;
    if (inProgressRe.test(alertText) || inProgressRe.test(bodyTextNow)) {
      var nextOnAlert = find(/T[âa]che suivante|Next task/i);
      if (nextOnAlert) {
        scrollAndClick(nextOnAlert);
        return JSON.stringify({ r: 'next_task', from: 'inprogress_alert' });
      }
      var contOnAlert = find(/Continuer|Continue/i);
      if (contOnAlert) {
        var contAlertKind = /J['’]aime|Like/i.test(label(contOnAlert)) ? 'like' : 'follow';
        scrollAndClick(contOnAlert);
        return JSON.stringify({ r: 'continue', k: contAlertKind });
      }
      var closeAlert = find(/^(OK|Compris|Fermer|Close)$/i) || document.querySelector('[aria-label*="Fermer"]');
      if (closeAlert) {
        scrollAndClick(closeAlert);
      }
      try { window.scrollTo(0, 0); } catch (e) {}
      return JSON.stringify({ r: 'inprogress_alert' });
    }

    // Si une tache déjà faite attend d'etre verifiee ("Vérifier mon ..." / "Revérifier" / "Valider la tâche"), on la verifie avant de fermer!
    var pendingCheck = find(/V[ée]rifier mon abonnement|Verify (?:my )?follow/i)
      || find(/V[ée]rifier mon j['’]aime|Verify (?:my )?like/i)
      || find(/Valider la t[âa]che|Validate task|Complete task/i)
      || find(/Rev[ée]rifier(?:\s+dans\s+\d+\s*s)?|Re-?verify/i)
      || find(/(?:^|\s)V[ée]rifier\b/i)
      || find(/^Garder la t[âa]che/i);
    if (pendingCheck) {
      var pendingKind = /j['’]aime|like/i.test(label(pendingCheck)) ? 'like' : 'follow';
      return JSON.stringify({ r: 'pending_verify', k: pendingKind });
    }

    // Si une fiche est deja ouverte avec "Commencer" (ex: juste apres "Tâche suivante"), on l'analyse directement.
    var alreadyOpenStart = find(/(?:^|\s)(?:Commencer|D[ée]marrer|Start task)\b/i);
    if (alreadyOpenStart) {
      return JSON.stringify({ r: 'open_panel' });
    }

    // Une autre fiche ouverte (modale sans Vérifier ni Commencer) : preferer Tâche suivante au lieu de fermer.
    var close = find(/^(?:Fermer|Close)$/i);
    if (close) {
      var nextInsteadOfClose = find(/T[âa]che suivante|Next task/i);
      if (nextInsteadOfClose) {
        scrollAndClick(nextInsteadOfClose);
        return JSON.stringify({ r: 'next_task' });
      }
      scrollAndClick(close);
      return JSON.stringify({ r: 'closed' });
    }

    // Tache en cours : Continuer ouvre le detail, puis Verifier.
    var cont = window.__pbSkipContinue ? null : find(/\bContinuer\b/i);
    if (cont) {
      window.__pbCancelOther = /Instagram/i.test(label(cont)) ? 0 : 1;
      var contKind = /J['’]aime|Like/i.test(label(cont)) ? 'like' : 'follow';
      scrollAndClick(cont);
      return JSON.stringify({ r: 'continue', k: contKind });
    }

    if (window.__pbWaitInProgress) {
      return JSON.stringify({ r: 'none' });
    }

    var allowFollow = window.__pbAllowFollow !== undefined ? !!window.__pbAllowFollow : !window.__pbAllowLike;
    var allowLike = !!window.__pbAllowLike;

    // Toujours revenir en haut lors d'un nouveau cycle de scan pour ne jamais rater une nouvelle tache.
    if (!window.__pbScroll && window.scrollY > 40) {
      window.scrollTo(0, 0);
    }

    // Trier par les mieux payees (une fois par chargement).
    if (!window.__pbSorted) {
      var tri = null;
      var bestSort = null;
      var opts = els();
      for (var s = 0; s < opts.length; s++) {
        if (!vis(opts[s])) continue;
        var st = label(opts[s]);
        if (!tri && /^Tri\b|^Sort\b/i.test(st)) {
          tri = opts[s];
        }
        if (!bestSort && /^(Les mieux pay[ée]es|Highest paying)$/i.test(st)) {
          bestSort = opts[s];
        }
      }
      if (bestSort) {
        scrollAndClick(bestSort);
        window.__pbSorted = 1;
        return JSON.stringify({ r: 'scrolled' });
      }
      if (tri && !/mieux pay|highest/i.test(label(tri))) {
        scrollAndClick(tri);
        return JSON.stringify({ r: 'scrolled' });
      }
      window.__pbSorted = 1;
    }

    var reFollow = /(?:Abonnement|Follow)\s+(?:sur|on)\s+Instagram|Instagram\s*[-–·:]?\s*(?:Abonnement|Follow)/i;
    var reLike = /(?:J['’]aime|Like)\s+(?:sur|on)\s+Instagram|Instagram\s*[-–·:]?\s*(?:J['’]aime|Like)/i;

    var list = els();
    var newFollow = null;
    var newLike = null;
    var oldFollow = null;
    var oldLike = null;

    for (var i = 0; i < list.length; i++) {
      var b = list[i];
      if (!vis(b)) {
        continue;
      }
      var t = label(b);
      if (t.length > 220) {
        continue;
      }
      var isFollow = reFollow.test(t);
      var isLike = reLike.test(t) && !isFollow;
      if (!isFollow && !isLike) {
        continue;
      }
      // Une ligne d'historique n'est pas une tache disponible.
      if (/il y a \d+\s*(min|h|heure|jour|sec)|ago\b/i.test(t) || /\b(Pay[ée]e?s?|Rejet[ée]e?s?|Paid|Rejected)\b/i.test(t)) {
        continue;
      }
      if ((isFollow && !allowFollow) || (isLike && !allowLike)) {
        continue;
      }

      var card = findTaskCard(b);
      var cardText = card ? (card.innerText || '').replace(/\s+/g, ' ').trim() : t;
      var priceMatch = cardText.match(/\$\s*\d+[.,]\d+/);
      var priceStr = priceMatch ? priceMatch[0].replace(/\s+/g, '') : '';
      var igMatch = cardText.match(/@[A-Za-z0-9_.]+/);
      var igHandle = igMatch ? igMatch[0] : '';
      var linkEl = card && card.querySelector ? card.querySelector('a[href]') : null;
      var taskHref = linkEl ? (linkEl.getAttribute('href') || linkEl.href || '') : '';
      var dataId = (b.getAttribute && (b.getAttribute('data-id') || b.getAttribute('data-task-id') || b.id))
        || (card && card.getAttribute ? (card.getAttribute('data-id') || card.getAttribute('data-task-id') || card.id || '') : '');
      // Unique key combines id, type, handle, price, target URL, and card text snippet
      var uniqueKey = [dataId, isFollow ? 'F' : 'L', igHandle, priceStr, taskHref.slice(0, 80), cardText.slice(0, 60)].join('|');

      if (window.__pbTried[uniqueKey] || (b.getAttribute && b.getAttribute('data-pb-tried'))) {
        continue;
      }

      var isBrandNew = !window.__pbKnownTasks[uniqueKey];
      window.__pbKnownTasks[uniqueKey] = 1;

      if (isBrandNew) {
        if (isFollow && !newFollow) newFollow = { el: b, key: uniqueKey, label: t, kind: 'follow' };
        else if (isLike && !newLike) newLike = { el: b, key: uniqueKey, label: t, kind: 'like' };
      } else {
        if (isFollow && !oldFollow) oldFollow = { el: b, key: uniqueKey, label: t, kind: 'follow' };
        else if (isLike && !oldLike) oldLike = { el: b, key: uniqueKey, label: t, kind: 'like' };
      }
    }

    // Priorite absolue aux nouvelles taches qui viennent d'apparaitre (Follow puis Like).
    var chosen = newFollow || newLike || oldFollow || oldLike;
    if (chosen) {
      window.__pbTried[chosen.key] = 1;
      if (chosen.el.setAttribute) chosen.el.setAttribute('data-pb-tried', '1');
      scrollAndClick(chosen.el);
      return JSON.stringify({
        r: 'clicked',
        t: chosen.label.slice(0, 140),
        k: chosen.kind,
        key: chosen.key,
        isNew: !!(newFollow || newLike)
      });
    }

    // Page suivante de taches.
    var next = find(/^(?:T[âa]ches?|Page)\s+suivante|^Next\s+(?:task|page)/i);
    if (next) {
      scrollAndClick(next);
      return JSON.stringify({ r: 'next' });
    }

    // Defilement rapide (max 3 sauts) puis retour immediat en haut pour actualiser s'il n'y a rien.
    if (!/Aucune t[âa]che(?! en cours)|Pas de t[âa]che|Tout est fait|Revenez plus tard|No tasks? available/i.test(bodyTextNow)) {
      window.__pbScroll = (window.__pbScroll || 0) + 1;
      if (window.__pbScroll <= 3) {
        window.scrollBy(0, Math.round((window.innerHeight || 800) * 0.85));
        return JSON.stringify({ r: 'scrolled' });
      }
    }

    window.scrollTo(0, 0);
    return JSON.stringify({
      r: 'none',
      rows: document.querySelectorAll('button, a, [role="button"]').length,
      scrolled: window.__pbScroll || 0,
      allowFollow: allowFollow,
      allowLike: allowLike,
      text: bodyTextNow.slice(0, 200)
    });
  } catch (err) {
    return JSON.stringify({ r: 'error', msg: String(err) });
  }
})()
