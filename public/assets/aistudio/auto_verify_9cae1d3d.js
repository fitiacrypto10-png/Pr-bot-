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

  var check = find(/V[ée]rifier mon abonnement/i)
    || find(/V[ée]rifier mon j['’]aime/i)
    || find(/^V[ée]rifier/i);

  // Derniere garde : ne jamais valider une fiche d'un autre reseau.
  if (check) {
    var panel = '';
    var root = check;
    for (var k = 0; k < 12 && root; k++) {
      var pt = (root.innerText || '').replace(/\s+/g, ' ').trim();
      if (pt.length > 40 && /€|\$/.test(pt)) {
        panel = pt;
        break;
      }
      root = root.parentElement;
    }
    var other = /sur (TikTok|YouTube|Facebook|Twitter|Threads|Telegram)/i.test(panel)
      && !/sur Instagram/i.test(panel);
    if (other) {
      return JSON.stringify({ r: 'none' });
    }
  }
  if (check) {
    check.click();
    return JSON.stringify({ r: 'verified' });
  }

  // Tache en cours : Continuer ouvre le detail avec le bouton de verification.
  var cont = find(/Continuer/i);
  if (cont) {
    cont.click();
    return JSON.stringify({ r: 'resumed' });
  }

  return JSON.stringify({ r: 'none' });
})()
