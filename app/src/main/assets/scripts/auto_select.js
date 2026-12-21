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

  // Une fiche ouverte (modale) bloque le reste : on la ferme d'abord.
  var close = find(/^Fermer/i);
  if (close) {
    close.click();
    return JSON.stringify({ r: 'closed' });
  }

  // Tache en cours : Continuer ouvre le detail, puis Verifier mon abonnement.
  // La carte entiere est parfois un seul bouton : on cherche le texte partout.
  var cont = window.__pbSkipContinue ? null : find(/Continuer/i);
  if (cont) {
    // Tache en cours d'un autre reseau : on ouvre le detail pour pouvoir l'annuler.
    window.__pbCancelOther = /Instagram/i.test(label(cont)) ? 0 : 1;
    cont.click();
    return JSON.stringify({ r: 'continue' });
  }

  // On vient de demarrer une tache : on attend que sa carte apparaisse
  // plutot que d'en demarrer une deuxieme.
  if (window.__pbWaitInProgress) {
    return JSON.stringify({ r: 'none' });
  }

  var allowLike = !!window.__pbAllowLike;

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

  for (var i = 0; i < list.length; i++) {
    var b = list[i];
    if (!vis(b)) {
      continue;
    }
    var t = label(b);
    var isFollow = /^Abonnement sur Instagram/i.test(t);
    var isLike = /^J['’]aime sur Instagram/i.test(t);
    // En phase "j'aime" : seulement les j'aime. Sinon : seulement les abonnements.
    if (allowLike ? !isLike : !isFollow) {
      continue;
    }
    // Une ligne d'historique n'est pas une tache disponible.
    if (/il y a \d+\s*(min|h|heure|jour)/i.test(t) || /\b(Pay[ée]e|Rejet[ée]e)\b/i.test(t)) {
      continue;
    }
    if (window.__pbTried[t] || b.getAttribute('data-pb-tried')) {
      continue;
    }
    window.__pbTried[t] = 1;
    b.setAttribute('data-pb-tried', '1');
    b.click();
    return JSON.stringify({ r: 'clicked', t: t.slice(0, 140), k: isLike ? 'like' : 'follow' });
  }

  // Page suivante de taches.
  var next = find(/^(T[âa]ches?|Page) suivante/i);
  if (next) {
    next.click();
    return JSON.stringify({ r: 'next' });
  }

  // Pas de ligne trouvee : on ne conclut "aucune tache" que si le site
  // l'affiche vraiment (sans confondre avec "Aucune tache en cours").
  // Sinon on fait defiler, la liste peut se charger au fur et a mesure.
  var text = (document.body ? document.body.innerText : '').replace(/\s+/g, ' ');
  if (!/Aucune t[âa]che(?! en cours)|Pas de t[âa]che|Tout est fait|Revenez plus tard/i.test(text)) {
    window.__pbScroll = (window.__pbScroll || 0) + 1;
    if (window.__pbScroll <= 6) {
      window.scrollBy(0, Math.round((window.innerHeight || 800) * 0.6));
      return JSON.stringify({ r: 'scrolled' });
    }
  }

  return JSON.stringify({
    r: 'none',
    rows: document.querySelectorAll('button, a, [role="button"]').length,
    scrolled: window.__pbScroll || 0,
    phase: allowLike ? 'like' : 'follow',
    text: text.slice(0, 200)
  });
})()
