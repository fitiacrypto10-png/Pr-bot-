(function () {
  // Meme logique que le logiciel PC : on s'ancre sur la barre de navigation.
  var RESERVED = {
    explore: 1, reels: 1, direct: 1, accounts: 1, p: 1, stories: 1,
    developer: 1, legal: 1, about: 1, emails: 1, session: 1
  };

  var login = /\/accounts\/login/.test(location.href)
    || !!document.querySelector('input[name="username"]');

  if (login) {
    return JSON.stringify({ r: 'none', u: '', login: true });
  }

  // Le lien "Messages" existe toujours dans la barre quand on est connecte.
  var dm = document.querySelector('a[href="/direct/inbox/"]')
    || document.querySelector('a[href^="/direct/"]');

  var user = '';
  if (dm) {
    var node = dm;
    for (var i = 0; i < 8 && node; i++) {
      var links = node.querySelectorAll('a[href^="/"]');
      if (links.length >= 4) {
        for (var j = 0; j < links.length; j++) {
          var m = (links[j].getAttribute('href') || '').match(/^\/([A-Za-z0-9._]{2,30})\/$/);
          if (m && !RESERVED[m[1]]) {
            user = m[1];
            break;
          }
        }
        if (user) {
          break;
        }
      }
      node = node.parentElement;
    }
  }

  return JSON.stringify({ r: user.length > 0 ? 'ok' : 'none', u: user, login: false });
})()
