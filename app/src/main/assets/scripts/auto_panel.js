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

  function scrollAndClick(el) {
    if (!el) return;
    try {
      el.scrollIntoView({ behavior: 'auto', block: 'center', inline: 'center' });
    } catch (e) {}
    el.click();
  }

  var start = find(/^Commencer/i);
  var check = find(/V[ée]rifier mon abonnement/i)
    || find(/V[ée]rifier mon j['’]aime/i)
    || find(/Valider la t[âa]che/i)
    || find(/^V[ée]rifier/i);
  var close = find(/^Fermer/i);
  var nextTask = find(/T[âa]che suivante/i);
  var text = panelText();

  var confirmCancel = find(/^Oui, l['’]annuler/i);
  if (confirmCancel) {
    scrollAndClick(confirmCancel);
    return JSON.stringify({ r: window.__pbForceCancel ? 'cancelled' : 'skipped' });
  }

  if (window.__pbForceCancel) {
    var cancelForce = find(/Annuler la t[âa]che/i);
    if (cancelForce) {
      scrollAndClick(cancelForce);
      return JSON.stringify({ r: 'confirming' });
    }
    var contForce = find(/Continuer/i);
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

  // Detect "Vous avez déjà une tâche en cours" / double-opened task -> press Tâche suivante instead of X
  var fullBodyText = (document.body ? document.body.innerText : '').replace(/\s+/g, ' ').trim();
  var isAlreadyInProgress = /Impossible de commencer la t[âa]che|Vous avez d[ée]j[àa] une t[âa]che en cours/i.test(text)
    || /Impossible de commencer la t[âa]che|Vous avez d[ée]j[àa] une t[âa]che en cours/i.test(fullBodyText);
  if (isAlreadyInProgress) {
    if (nextTask) {
      scrollAndClick(nextTask);
      return JSON.stringify({ r: 'next_task', text: text.slice(0, 120) });
    }
    var okAlert = find(/^(OK|Compris)$/i) || close;
    if (okAlert) {
      scrollAndClick(okAlert);
    }
    try { window.scrollTo(0, 0); } catch (e) {}
    return JSON.stringify({ r: 'inprogress_alert', text: text.slice(0, 120) });
  }

  // Detect already completed, expired, or unavailable tasks inside panel
  var isExpiredOrDone = /d[ée]j[àa]\s+(?:[ée]t[ée]\s+)?compl[ée]t[ée]|expir[ée]e|indisponible|plus\s+disponible|termin[ée]e|d[ée]j[àa]\s+effectu[ée]e/i.test(text);
  if (isExpiredOrDone) {
    if (nextTask) {
      scrollAndClick(nextTask);
      return JSON.stringify({ r: 'next_task', expired: true });
    } else if (close) {
      scrollAndClick(close);
    }
    return JSON.stringify({ r: 'skipped', expired: true });
  }

  var isFollow = /Abonnement sur Instagram/i.test(text);
  var isLike = /(J['’]aime|Like) sur Instagram/i.test(text) && !isFollow;
  var isComment = /Commenter sur Instagram/i.test(text);
  var allowFollow = window.__pbAllowFollow !== undefined ? !!window.__pbAllowFollow : !window.__pbAllowLike;
  var allowLike = !!window.__pbAllowLike;

  // Une tache qu'on ne veut pas (commentaire, autre reseau, ou type desactive par le mode)
  // ne doit JAMAIS etre demarree : passer a Tâche suivante si possible, sinon annuler/fermer.
  if (isComment || (!isFollow && !isLike) || (isLike && !allowLike) || (isFollow && !allowFollow)) {
    if (nextTask) {
      scrollAndClick(nextTask);
      return JSON.stringify({ r: 'next_task', text: text.slice(0, 120) });
    }
    var cancel = find(/Annuler la t[âa]che/i);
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
})()
