(function () {
  try {
    var RESERVED = {
      explore: 1, reel: 1, reels: 1, direct: 1, accounts: 1, p: 1, stories: 1,
      developer: 1, legal: 1, about: 1, emails: 1, session: 1, search: 1,
      notifications: 1, settings: 1, your_activity: 1, saved: 1, archive: 1,
      challenge: 1, privacy: 1, terms: 1, help: 1, nametag: 1, create: 1,
      threads: 1, lite: 1, web: 1, graphql: 1, api: 1, static: 1,
      directory: 1, topics: 1, locations: 1, popular: 1, tv: 1, oauth: 1
    };

    var login = /\/accounts\/login/.test(location.href)
      || !!document.querySelector('input[name="username"]');

    if (login) {
      return JSON.stringify({ r: 'none', u: '', login: true });
    }

    function extractUser(links) {
      for (var j = 0; j < links.length; j++) {
        var href = links[j].getAttribute('href') || '';
        var m = href.match(/^\/([A-Za-z0-9._]{2,30})\/$/);
        if (m && !RESERVED[m[1].toLowerCase()]) {
          return m[1];
        }
      }
      return '';
    }

    var user = '';
    // 1. Mobile/desktop profile link whose avatar img mentions "profile"/"profil"
    var profileImgs = document.querySelectorAll('a[href^="/"] img[alt*="profile" i], a[href^="/"] img[alt*="profil" i]');
    for (var p = 0; p < profileImgs.length && !user; p++) {
      var anchor = profileImgs[p].closest ? profileImgs[p].closest('a[href^="/"]') : null;
      if (anchor) {
        user = extractUser([anchor]);
      }
    }

    // 2. Classic nav bar anchor near "/direct/inbox/"
    if (!user) {
      var dm = document.querySelector('a[href="/direct/inbox/"]')
        || document.querySelector('a[href^="/direct/"]');
      if (dm) {
        var node = dm;
        for (var i = 0; i < 8 && node && !user; i++) {
          var links = node.querySelectorAll('a[href^="/"]');
          if (links.length >= 4) {
            user = extractUser(links);
          }
          node = node.parentElement;
        }
      }
    }

    return JSON.stringify({ r: user.length > 0 ? 'ok' : 'none', u: user, login: false });
  } catch (err) {
    return JSON.stringify({ r: 'none', u: '', login: false });
  }
})()
