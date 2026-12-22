(function () {
  function vis(e) {
    var r = e.getBoundingClientRect();
    if (r.width < 2 || r.height < 2) {
      return false;
    }
    var s = getComputedStyle(e);
    return s.visibility !== 'hidden' && s.display !== 'none' && s.opacity !== '0';
  }

  function label(e) {
    var t = (e.innerText || e.textContent || '') + ' ' + (e.getAttribute('aria-label') || '');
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

  function scrollAndClick(el) {
    if (!el) return;
    try {
      el.scrollIntoView({ behavior: 'auto', block: 'center', inline: 'center' });
    } catch (e) {}
    el.click();
  }

  var bodyTextNow = (document.body ? document.body.innerText : '').replace(/\s+/g, ' ').trim();
  if (/Impossible de commencer la t[âa]che|Vous avez d[ée]j[àa] une t[âa]che en cours/i.test(bodyTextNow)) {
    var nextOnAlert = find(/T[âa]che suivante/i);
    if (nextOnAlert) {
      scrollAndClick(nextOnAlert);
      return JSON.stringify({ r: 'next_task', from: 'inprogress_alert' });
    }
    var contOnAlert = find(/Continuer/i);
    if (contOnAlert) {
      var contAlertKind = /J['’]aime|Like/i.test(label(contOnAlert)) ? 'like' : 'follow';
      scrollAndClick(contOnAlert);
      return JSON.stringify({ r: 'continue', k: contAlertKind });
    }
    var closeAlert = find(/^(OK|Compris|Fermer)$/i) || document.querySelector('[aria-label*="Fermer"]');
    if (closeAlert) {
      scrollAndClick(closeAlert);
    }
    try { window.scrollTo(0, 0); } catch (e) {}
    return JSON.stringify({ r: 'inprogress_alert' });
  }

  // Si une tache déjà faite attend d'etre verifiee ("Vérifier mon ..." / "Valider la tâche"), on la verifie avant de fermer!
  var pendingCheck = find(/V[ée]rifier mon abonnement/i)
    || find(/V[ée]rifier mon j['’]aime/i)
    || find(/Valider la t[âa]che/i)
    || find(/^V[ée]rifier/i);
  if (pendingCheck) {
    var pendingKind = /j['’]aime|like/i.test(label(pendingCheck)) ? 'like' : 'follow';
    return JSON.stringify({ r: 'pending_verify', k: pendingKind });
  }

  // Si une fiche est deja ouverte avec "Commencer" (ex: juste apres "Tâche suivante"), on l'analyse directement.
  var alreadyOpenStart = find(/^Commencer/i);
  if (alreadyOpenStart) {
    return JSON.stringify({ r: 'open_panel' });
  }

  // Une autre fiche ouverte (modale sans Vérifier ni Commencer) : preferer Tâche suivante au lieu de fermer.
  var close = find(/^Fermer/i);
  if (close) {
    var nextInsteadOfClose = find(/T[âa]che suivante/i);
    if (nextInsteadOfClose) {
      scrollAndClick(nextInsteadOfClose);
      return JSON.stringify({ r: 'next_task' });
    }
    scrollAndClick(close);
    return JSON.stringify({ r: 'closed' });
  }

  // Tache en cours : Continuer ouvre le detail, puis Verifier.
  var cont = window.__pbSkipContinue ? null : find(/Continuer/i);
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
    var best = null;
    var opts = els();
    for (var s = 0; s < opts.length; s++) {
      var st = label(opts[s]);
      if (!tri && /^Tri\b/i.test(st)) {
        tri = opts[s];
      }
      if (!best && /^Les mieux pay[ée]es$/i.test(st)) {
        best = opts[s];
      }
    }
    if (best) {
      best.click();
      window.__pbSorted = 1;
      return JSON.stringify({ r: 'scrolled' });
    }
    if (tri && !/mieux pay/i.test(label(tri))) {
      tri.click();
      return JSON.stringify({ r: 'scrolled' });
    }
    window.__pbSorted = 1;
  }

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
    var isFollow = /^Abonnement sur Instagram/i.test(t);
    var isLike = /^J['’]aime sur Instagram/i.test(t);
    if (!isFollow && !isLike) {
      continue;
    }
    // Une ligne d'historique n'est pas une tache disponible.
    if (/il y a \d+\s*(min|h|heure|jour)/i.test(t) || /\b(Pay[ée]e|Rejet[ée]e)\b/i.test(t)) {
      continue;
    }
    if ((isFollow && !allowFollow) || (isLike && !allowLike)) {
      continue;
    }

    var card = b.closest ? b.closest('div, tr, li, article') : b;
    var cardText = card ? (card.innerText || '').replace(/\s+/g, ' ').trim() : t;
    var priceMatch = cardText.match(/\$\s*\d+[.,]\d+/);
    var priceStr = priceMatch ? priceMatch[0] : '';
    var igMatch = cardText.match(/@[A-Za-z0-9_.]+/);
    var igHandle = igMatch ? igMatch[0] : '';
    var linkEl = card && card.querySelector ? card.querySelector('a[href]') : null;
    var taskHref = linkEl ? (linkEl.getAttribute('href') || linkEl.href || '') : '';
    // Unique key combines type, handle, price, target link URL, and card text snippet so 2 different tasks on the same account are fully distinct
    var uniqueKey = t + '|' + igHandle + '|' + priceStr + '|' + taskHref + '|' + cardText.slice(0, 50);

    if (window.__pbTried[uniqueKey] || b.getAttribute('data-pb-tried')) {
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

  // Priorite absolue aux nouvelles taches qui viennent d'apparaitre (Follow puis Like),
  // avant de continuer avec les taches deja presentes dans la liste.
  var chosen = newFollow || newLike || oldFollow || oldLike;
  if (chosen) {
    window.__pbTried[chosen.key] = 1;
    chosen.el.setAttribute('data-pb-tried', '1');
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
  var next = find(/^(T[âa]ches?|Page) suivante/i);
  if (next) {
    scrollAndClick(next);
    return JSON.stringify({ r: 'next' });
  }

  // Defilement rapide (max 3 sauts) puis retour immediat en haut pour actualiser s'il n'y a rien.
  var text = (document.body ? document.body.innerText : '').replace(/\s+/g, ' ');
  if (!/Aucune t[âa]che(?! en cours)|Pas de t[âa]che|Tout est fait|Revenez plus tard/i.test(text)) {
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
    text: text.slice(0, 200)
  });
})()
