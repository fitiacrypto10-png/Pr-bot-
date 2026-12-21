(function () {
  function vis(e) {
    var r = e.getBoundingClientRect();
    if (r.width < 2 || r.height < 2) {
      return false;
    }
    var s = getComputedStyle(e);
    return s.visibility !== 'hidden' && s.display !== 'none' && s.opacity !== '0';
  }

  var body = document.body ? document.body.innerText : '';
  var rate = /R[ée]essayer plus tard|limitons la fr[ée]quence|Action Blocked|Try Again Later|We restrict certain activity/i.test(body);

  if (document.querySelector('input[name="password"]')) {
    return JSON.stringify({ r: 'login', rate: rate });
  }

  var els = document.querySelectorAll('button, div[role="button"], a[role="button"]');
  var follow = null;
  var following = null;
  for (var i = 0; i < els.length; i++) {
    if (!vis(els[i])) {
      continue;
    }
    var t = (els[i].innerText || '').replace(/\s+/g, ' ').trim();
    if (!follow && /^(Suivre|Follow)$/i.test(t)) {
      follow = els[i];
    }
    if (!following && /^(Suivi|Suivant|Following|Abonné|Demandé|Requested)/i.test(t)) {
      following = els[i];
    }
  }

  // Already followed: the button says Suivi, or the profile offers "Se désabonner".
  var alreadyText = /Se d[ée]sabonner|Vous suivez|Abonnement en cours/i.test(body);

  if (following || alreadyText) {
    return JSON.stringify({ r: 'already', rate: rate });
  }
  if (follow) {
    follow.click();
    return JSON.stringify({ r: 'clicked', rate: rate });
  }
  return JSON.stringify({ r: 'notfound', rate: rate });
})()
