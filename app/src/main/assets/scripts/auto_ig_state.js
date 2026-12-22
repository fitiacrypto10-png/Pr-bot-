(function () {
  function vis(e) {
    if (!e || !e.getBoundingClientRect) return false;
    var r = e.getBoundingClientRect();
    if (r.width < 2 || r.height < 2) {
      return false;
    }
    var s = getComputedStyle(e);
    return s.visibility !== 'hidden' && s.display !== 'none' && s.opacity !== '0';
  }

  var body = document.body ? document.body.innerText : '';
  var rate = /R[ée]essayer plus tard|limitons la fr[ée]quence|Action Blocked|Try Again Later|We restrict certain activity/i.test(body);

  var els = document.querySelectorAll('button, div[role="button"], a[role="button"]');
  var state = 'unknown';
  for (var i = 0; i < els.length; i++) {
    if (!vis(els[i])) {
      continue;
    }
    var t = (els[i].innerText || '').replace(/\s+/g, ' ').trim();
    if (/^(Suivi|Suivant|Following|Abonn[ée]|Demand[ée]|Requested|Vous suivez)/i.test(t)) {
      state = 'following';
      break;
    }
    if (/^(Suivre|S['’]abonner|Follow|Follow Back|Suivre en retour)$/i.test(t)) {
      state = 'follow';
    }
  }

  if (state === 'unknown' && /Se d[ée]sabonner|Vous suivez|Abonnement en cours/i.test(body)) {
    state = 'following';
  }

  return JSON.stringify({ r: state, rate: rate });
})()
