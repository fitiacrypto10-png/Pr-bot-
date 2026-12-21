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

  var els = document.querySelectorAll('[aria-label]');
  var like = null;
  var unlike = null;
  for (var i = 0; i < els.length; i++) {
    if (!vis(els[i])) {
      continue;
    }
    var t = els[i].getAttribute('aria-label') || '';
    if (!unlike && /^(Unlike|Je n['’]aime plus)$/i.test(t)) {
      unlike = els[i];
    }
    if (!like && /^(Like|J['’]aime)$/i.test(t)) {
      like = els[i];
    }
  }

  if (unlike) {
    return JSON.stringify({ r: 'already', rate: rate });
  }
  if (like) {
    like.click();
    return JSON.stringify({ r: 'clicked', rate: rate });
  }
  return JSON.stringify({ r: 'notfound', rate: rate });
})()
