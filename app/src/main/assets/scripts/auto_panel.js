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

  function find(re) {
    var list = document.querySelectorAll('button, a, [role="button"], input[type="button"], input[type="submit"]');
    for (var i = 0; i < list.length; i++) {
      if (vis(list[i]) && re.test(label(list[i]))) {
        return list[i];
      }
    }
    return null;
  }

  function panelText() {
    var close = find(/^Fermer/i);
    var root = close;
    for (var k = 0; k < 10 && root; k++) {
      var t = (root.innerText || '').replace(/\s+/g, ' ').trim();
      if (/R[ÉE]COMPENSE/i.test(t) && /Instagram/i.test(t)) {
        return t;
      }
      root = root.parentElement;
    }
    return (document.body ? document.body.innerText : '').replace(/\s+/g, ' ').trim();
  }

  var start = find(/^Commencer/i);
  var check = find(/V[ée]رifier mon abonnement/i) || find(/V[ée]rifier mon abonnement/i) || find(/V[ée]rifier mon j['’]aime/i);
  var close = find(/^Fermer/i);
  var text = panelText();

  var confirmCancel = find(/^Oui, l['’]annuler/i);
  if (confirmCancel) {
    confirmCancel.click();
    return JSON.stringify({ r: window.__pbForceCancel ? 'cancelled' : 'skipped' });
  }

  if (window.__pbForceCancel) {
    var cancelForce = find(/Annuler la t[âa]che/i);
    if (cancelForce) {
      cancelForce.click();
      return JSON.stringify({ r: 'confirming' });
    }
    var contForce = find(/Continuer/i);
    if (contForce) {
      contForce.click();
      return JSON.stringify({ r: 'opening' });
    }
    if (close) {
      close.click();
      return JSON.stringify({ r: 'closed' });
    }
    return JSON.stringify({ r: 'none' });
  }

  // Detect "Vous avez déjà une tâche en cours" concurrency error popup
  var isAlreadyInProgress = /Impossible de commencer la t[âa]che|Vous avez d[ée]j[àa] une t[âa]che en cours/i.test(text);
  if (isAlreadyInProgress) {
    var closeAlert = find(/^Fermer|×|X|OK/i) || document.querySelector('.close, [aria-label*="Fermer"], [aria-label*="Close"], button.btn-close');
    if (closeAlert) {
      closeAlert.click();
    } else if (close) {
      close.click();
    }
    return JSON.stringify({ r: 'inprogress_alert', text: text.slice(0, 100) });
  }

  // Detect already completed, expired, or unavailable tasks inside panel
  var isExpiredOrDone = /d[ée]j[àa]\s+(?:[ée]t[ée]\s+)?compl[ée]ت[ée]|expir[ée]e|indisponible|plus\s+disponible|termin[ée]e|d[ée]j[àa]\s+effectu[ée]e/i.test(text);
  var nextTask = find(/^T[âa]che suivante/i);
  if (isExpiredOrDone) {
    if (nextTask) {
      nextTask.click();
    } else if (close) {
      close.click();
    }
    return JSON.stringify({ r: 'skipped', expired: true });
  }

  var isFollow = /Abonnement sur Instagram/i.test(text);
  var isLike = /(J['’]aime|Like) sur Instagram/i.test(text) && !isFollow;
  var isComment = /Commenter sur Instagram/i.test(text);
  var allowFollow = window.__pbAllowFollow !== undefined ? !!window.__pbAllowFollow : !window.__pbAllowLike;
  var allowLike = !!window.__pbAllowLike;

  // Une tache qu'on ne veut pas (commentaire, autre reseau, ou type desactive par le mode)
  // ne doit JAMAIS etre demarree : on l'annule ou on ferme la fiche.
  if (isComment || (!isFollow && !isLike) || (isLike && !allowLike) || (isFollow && !allowFollow)) {
    var cancel = find(/Annuler la t[âa]che/i);
    if (cancel) {
      cancel.click();
      return JSON.stringify({ r: 'skipped', text: text.slice(0, 120) });
    }
    if (close) {
      close.click();
    }
    return JSON.stringify({ r: 'skipped', text: text.slice(0, 120) });
  }

  if (!start && !check && nextTask) {
    nextTask.click();
    return JSON.stringify({ r: 'skipped' });
  }

  var r = start ? 'start' : (check ? 'inprogress' : (close ? 'waiting' : 'next'));

  return JSON.stringify({
    r: r,
    k: isLike ? 'like' : 'follow',
    start: !!start,
    check: !!check,
    text: text.slice(0, 160)
  });
})()
