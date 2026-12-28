(function () {
  try {
    function vis(e) {
      if (!e || !e.getBoundingClientRect) return false;
      var r = e.getBoundingClientRect();
      if (r.width < 2 || r.height < 2) {
        return false;
      }
      var s = getComputedStyle(e);
      return s.visibility !== 'hidden' && s.display !== 'none' && s.opacity !== '0';
    }

    function safeClick(el) {
      if (!el) return false;
      try {
        el.scrollIntoView({ behavior: 'auto', block: 'center', inline: 'center' });
      } catch (e) {}
      var r = el.getBoundingClientRect();
      var cx = r.left + r.width / 2;
      var cy = r.top + r.height / 2;
      var opts = { bubbles: true, cancelable: true, view: window, clientX: cx, clientY: cy };
      try {
        if (typeof PointerEvent === 'function') {
          el.dispatchEvent(new PointerEvent('pointerdown', opts));
          el.dispatchEvent(new PointerEvent('pointerup', opts));
        }
      } catch (e1) {}
      try {
        el.dispatchEvent(new MouseEvent('mousedown', opts));
        el.dispatchEvent(new MouseEvent('mouseup', opts));
      } catch (e2) {}
      if (typeof el.click === 'function') {
        el.click();
        return true;
      }
      try {
        el.dispatchEvent(new MouseEvent('click', opts));
        return true;
      } catch (e3) {
        return false;
      }
    }

    function isOwnPrSocialHandle(h) {
      var clean = String(h || '').replace(/^@/, '').trim().toLowerCase();
      return /^(?:prsocial(?:\.app|_app|app)?|pr[._-]?social)$/.test(clean);
    }

    function extractIgUsernameFromUrl(link) {
      try {
        var path = (String(link || '').replace(/^https?:\/\/[^\/]+/i, '').split(/[?#]/)[0] || '/').toLowerCase();
        var segs = path.replace(/^\/+|\/+$/g, '').split('/');
        var first = segs[0] || '';
        if (!first) return null;
        if (first === '_u' && segs[1]) first = segs[1];
        if (/^(?:p|reel|reels|tv|stories|share)$/.test(first)) return null;
        if (segs.length >= 2 && /^(?:p|reel|reels|tv)$/.test(segs[1])) return null;
        return first;
      } catch (e) {
        return null;
      }
    }

    function isGenericIgUrl(link) {
      try {
        var path = (link.replace(/^https?:\/\/[^\/]+/i, '').split(/[?#]/)[0] || '/').toLowerCase();
        if (path === '' || path === '/') return true;
        if (/^\/(?:accounts|legal|about|privacy|explore|terms|help|direct|developer|directory|topics|locations|web|lite|threads|api|graphql|static|stories)(?:\/|$)/.test(path)) {
          return true;
        }
        if (/^\/(?:p|reel|reels|tv)\/?$/.test(path)) {
          return true;
        }
        var seg = path.replace(/^\/+|\/+$/g, '').split('/')[0] || '';
        if (seg === '_u') {
          seg = path.replace(/^\/+|\/+$/g, '').split('/')[1] || '';
        }
        if (isOwnPrSocialHandle(seg)) {
          return true;
        }
      } catch (e) {}
      return false;
    }

    function insta(raw) {
      if (!raw) {
        return null;
      }
      var u = String(raw);
      if (/(?:^|\/\/)(?:t\.me|telegram\.me|telegram\.org)|^(?:tg|telegram):\/\//i.test(u)) {
        return null;
      }
      try {
        u = decodeURIComponent(u);
      } catch (e) {
        u = String(raw);
      }
      // Unwrap l.instagram.com/?u=... redirect links
      var lRedir = u.match(/l\.instagram\.com\/\?[^#\s]*?u=([^&\s]+)/i);
      if (lRedir && lRedir[1]) {
        try { u = decodeURIComponent(lRedir[1]); } catch (e0) { u = lRedir[1]; }
      }
      // Check S.browser_fallback_url inside Android intent:// links first
      var fb = u.match(/browser_fallback_url=([^;\s]+)/);
      if (fb && fb[1]) {
        var fbUrl = fb[1];
        try { fbUrl = decodeURIComponent(fbUrl); } catch (e2) {}
        if (/instagram\.com|instagr\.am/i.test(fbUrl)) {
          u = fbUrl;
        }
      }
      // Strip #Intent;...;end suffix if present
      u = u.replace(/#Intent;[\s\S]*$/i, '');

      // Convert instagram://user?username=foo deep links to https://www.instagram.com/foo/
      var igDeepUser = u.match(/instagram:\/\/user\?[^#\s]*?username=([A-Za-z0-9_.]+)/i);
      if (igDeepUser && igDeepUser[1]) {
        var deepLink = 'https://www.instagram.com/' + igDeepUser[1] + '/';
        return isGenericIgUrl(deepLink) ? null : deepLink;
      }

      // Normalize instagr.am short domain to www.instagram.com
      u = u.replace(/(?:https?:\/\/)?(?:www\.)?instagr\.am\//i, 'https://www.instagram.com/');

      var m = u.match(/(?:https?:\/\/)?(?:[a-z0-9-]+\.)?instagram\.com\/[A-Za-z0-9_.\-\/?=&%#]+/i);
      if (!m) {
        return null;
      }
      var link = m[0].replace(/[.,;:'")\]]+$/, '');
      if (link.indexOf('http') !== 0) {
        link = 'https://' + link;
      }
      link = link.replace(/^(https?:\/\/(?:[a-z0-9-]+\.)?instagram\.com)\/_u\/([A-Za-z0-9_.]+)\/?/i, '$1/$2/');
      if (isGenericIgUrl(link)) {
        return null;
      }
      return link;
    }

    var targetPlatform = String(window.__pbTargetPlatform || 'instagram').toLowerCase() === 'tiktok' ? 'tiktok' : 'instagram';

    function isGenericTtUrl(link) {
      try {
        var path = (link.replace(/^https?:\/\/[^\/]+/i, '').split(/[?#]/)[0] || '/').toLowerCase();
        if (path === '' || path === '/') return true;
        if (/^\/(?:login|signup|explore|foryou|following|friends|messages|upload|about|legal|privacy|terms|help|live|search|discover|setting|settings)(?:\/|$)/.test(path)) {
          return true;
        }
      } catch (e) {}
      return false;
    }

    function extractTtUsernameFromUrl(link) {
      try {
        var path = (String(link || '').replace(/^https?:\/\/[^\/]+/i, '').split(/[?#]/)[0] || '/').toLowerCase();
        var m = path.match(/^\/@([a-z0-9_.]+)/);
        if (!m) return null;
        if (path.indexOf('/video/') >= 0 || path.indexOf('/photo/') >= 0) return null;
        return m[1];
      } catch (e) {
        return null;
      }
    }

    function tiktok(raw) {
      if (!raw) return null;
      var u = String(raw);
      try { u = decodeURIComponent(u); } catch (e) { u = String(raw); }
      var fb = u.match(/browser_fallback_url=([^;\s]+)/);
      if (fb && fb[1]) {
        var fbUrl = fb[1];
        try { fbUrl = decodeURIComponent(fbUrl); } catch (e2) {}
        if (/tiktok\.com/i.test(fbUrl)) u = fbUrl;
      }
      u = u.replace(/#Intent;[\s\S]*$/i, '');
      var m = u.match(/(?:https?:\/\/)?(?:[a-z0-9-]+\.)?tiktok\.com\/[A-Za-z0-9_.\-\/?=&%#@]+/i);
      if (!m) return null;
      var link = m[0].replace(/[.,;:'")\]]+$/, '');
      if (link.indexOf('http') !== 0) link = 'https://' + link;
      if (isGenericTtUrl(link)) return null;
      return link;
    }

    function extractTargetLink(raw) {
      return targetPlatform === 'tiktok' ? tiktok(raw) : insta(raw);
    }

    function isGenericTargetUrl(link) {
      return targetPlatform === 'tiktok' ? isGenericTtUrl(link) : isGenericIgUrl(link);
    }

    function extractTargetUsernameFromUrl(link) {
      return targetPlatform === 'tiktok' ? extractTtUsernameFromUrl(link) : extractIgUsernameFromUrl(link);
    }

    function inChromeNav(el) {
      return !!(el && el.closest && el.closest('header, footer, nav'));
    }

    var otherNetworkRe = targetPlatform === 'tiktok'
      ? /\b(?:Instagram|You\s*Tube|Face\s*book|Twitter|Threads|Tele\s*gram|Snap\s*chat|Linked\s*In|Reddit|Pinterest|Discord|Spotify|Twitch|VK(?:ontakte)?|Rumble|Kick)\b|𝕏|(?:sur|on)\s+X\b/i
      : /\b(?:Tik\s*Tok|You\s*Tube|Face\s*book|Twitter|Threads|Tele\s*gram|Snap\s*chat|Linked\s*In|Reddit|Pinterest|Discord|Spotify|Twitch|VK(?:ontakte)?|Rumble|Kick)\b|𝕏|(?:sur|on)\s+X\b/i;
    var anyTaskTitleRe = /(?:(?:Abonnement|J['’]aime|Commentaire|Commenter|Comment|Follow|Like|Repost|Retweet|Partage|Share|Vue|View|Inscription|Sign\s*up|S['’]abonner|Suivre|Aimer)\s+(?:(?:[àa]\s+(?:un|une)\s+(?:compte|cha[îi]ne|profil|vid[ée]o|publication)\s+)?(?:(?:sur|on)\s+)?)?[A-Za-zÀ-ÿ0-9𝕏 ]+|(?:Tik\s*Tok|Instagram|You\s*Tube|Face\s*book|Twitter)\s*[-–·:]?\s*(?:Abonnement|J['’]aime|Follow|Like))/i;
    var igTaskTitleRe = /(?:Abonnement|J['’]aime|Follow|Like)\s+(?:sur|on)\s+Instagram|Instagram\s*[-–·:]?\s*(?:Abonnement|J['’]aime|Follow|Like)/i;
    var ttTaskTitleRe = /(?:Abonnement|S['’]abonner|Suivre|J['’]aime|Aimer|Follow|Like)(?:\s+(?:(?:[àa]\s+(?:un|une)\s+(?:compte|cha[îi]ne|profil|vid[ée]o|publication)\s+)?(?:(?:sur|on)\s+)?)?)?\s*Tik\s*Tok|Tik\s*Tok\s*[-–·:]?\s*(?:Abonnement|S['’]abonner|Suivre|J['’]aime|Aimer|Follow|Like)/i;
    var targetTaskTitleRe = targetPlatform === 'tiktok' ? ttTaskTitleRe : igTaskTitleRe;
    var screenshotTaskRe = /Ajoutez une capture d['’][ée]cran|Ajouter une capture|Upload(?: a)? screenshot|Add(?: a)? screenshot/i;
    var pendingStartLinkRe = /Le lien appara[îi]t une fois la t[âa]che commenc[ée]e|The link appears once the task (?:is |has )?started|link will appear once you start/i;
    var actionLinkTextRe = /Ouvr(?:ir|ez)\s+(?:le\s+|la\s+)?(?:profil|lien|post|publication|reel|vid[ée]o)|Open\s+(?:the\s+)?(?:profile|link|post|reel|video|instagram|tiktok)|Voir\s+(?:le\s+|la\s+)?(?:profil|vid[ée]o)|View\s+(?:profile|video)|Aller\s+sur\s+(?:Instagram|Tik\s*Tok)|Go\s+to\s+(?:Instagram|Tik\s*Tok)|(?:Instagram|Tik\s*Tok)\s*[↗→]/i;

    function findModalRoot() {
      var dialogs = document.querySelectorAll('[role="dialog"], [aria-modal="true"], .modal.show, .modal');
      for (var di = 0; di < dialogs.length; di++) {
        if (!vis(dialogs[di])) continue;
        var dt = (dialogs[di].innerText || '').replace(/\s+/g, ' ').trim();
        var dPrices = dt.match(/\$\s*\d+[.,]\d+/g);
        if (dPrices && dPrices.length >= 4) continue;
        if (anyTaskTitleRe.test(dt) || /(?:R[ÉE]COMPENSE|REWARD|PLACES RESTANTES|SPOTS LEFT)/i.test(dt) || screenshotTaskRe.test(dt)) {
          return dialogs[di];
        }
      }
      var allButtons = document.querySelectorAll('button, a, [role="button"], input[type="button"], input[type="submit"]');
      for (var cb = 0; cb < allButtons.length; cb++) {
        var tb = ((allButtons[cb].innerText || allButtons[cb].textContent || '') + ' '
          + (allButtons[cb].getAttribute('aria-label') || '')).replace(/\s+/g, ' ').trim();
        if (vis(allButtons[cb]) && /^(?:Fermer|Close|Commencer|Start task|Begin task)\b|T[âa]che suivante|Next task/i.test(tb)) {
          var rootM = allButtons[cb];
          for (var km = 0; km < 12 && rootM; km++) {
            if (rootM === document.body || rootM === document.documentElement) break;
            var mt = (rootM.innerText || '').replace(/\s+/g, ' ').trim();
            if (mt.length > 1400) break;
            var mPrices = mt.match(/\$\s*\d+[.,]\d+/g);
            if (mPrices && mPrices.length >= 4) break;
            if ((/(?:R[ÉE]COMPENSE|REWARD|PLACES RESTANTES|SPOTS LEFT)/i.test(mt) || screenshotTaskRe.test(mt))
              && anyTaskTitleRe.test(mt)) {
              return rootM;
            }
            rootM = rootM.parentElement;
          }
        }
      }
      return null;
    }

    function headingOf(root) {
      if (!root) return '';
      var nodes = root.querySelectorAll('h1, h2, h3, h4, strong, b, div, span, p');
      for (var i = 0; i < nodes.length; i++) {
        var el = nodes[i];
        if (!vis(el)) continue;
        var t = (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim();
        if (t.length >= 8 && t.length <= 90 && anyTaskTitleRe.test(t)) {
          var m = t.match(anyTaskTitleRe);
          if (m) return m[0];
        }
      }
      var fm = (root.innerText || '').replace(/\s+/g, ' ').trim().match(anyTaskTitleRe);
      return fm ? fm[0] : '';
    }

    function extractTaskHandles(modalText) {
      var expected = '';
      var own = '';
      if (!modalText) return { expected: '', own: '' };
      var metaSplitIdx = modalText.search(/(?:R[ÉE]COMPENSE|REWARD|PLACES RESTANTES|SPOTS LEFT|COMPTE\b|ACCOUNT\b)/i);
      var headerSlice = metaSplitIdx > 0 ? modalText.slice(0, metaSplitIdx) : modalText.slice(0, 180);
      var expMatch = headerSlice.match(/@([A-Za-z0-9_.]{1,35})/);
      if (expMatch && expMatch[1] && !isOwnPrSocialHandle(expMatch[1])) {
        expected = expMatch[1].replace(/[.,;:'")\]!]+$/, '').toLowerCase();
      }
      if (metaSplitIdx >= 0) {
        var metaEndIdx = modalText.search(/(?:Ouvrez le profil|Open the profile|Confirmez votre|Confirm your|Commencer|Start task)/i);
        var metaSlice = modalText.slice(metaSplitIdx, metaEndIdx > metaSplitIdx ? metaEndIdx : metaSplitIdx + 180);
        var metaHandles = metaSlice.match(/@([A-Za-z0-9_.]{1,35})/g) || [];
        for (var i = 0; i < metaHandles.length; i++) {
          var mh = metaHandles[i].slice(1).replace(/[.,;:'")\]!]+$/, '').toLowerCase();
          if (mh && mh !== expected && !isOwnPrSocialHandle(mh)) {
            own = mh;
            break;
          }
        }
      }
      return { expected: expected, own: own };
    }

    function closeModal(root) {
      var scope = root || document;
      var btns = scope.querySelectorAll('button, a, [role="button"]');
      for (var i = 0; i < btns.length; i++) {
        var el = btns[i];
        if (!vis(el)) continue;
        var aria = ((el.getAttribute && (el.getAttribute('aria-label') || el.getAttribute('title'))) || '').trim();
        var txt = (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim();
        if (/^(?:Fermer|Close|Dismiss)$/i.test(aria) || /^[×✕✖]$/.test(txt)) {
          safeClick(el);
          return true;
        }
      }
      return false;
    }

    function findBestLinkInScope(scope, handles, isFollowTask, waitingForStartLink) {
      if (!scope) return { link: null, mismatch: null };
      var expected = (handles && handles.expected) ? handles.expected : '';
      var own = (handles && handles.own) ? handles.own : '';
      var exactMatch = null;
      var postLink = null;
      var explicitAction = null;
      var otherLink = null;
      var mismatch = null;

      function classify(link, el, isAnchor) {
        if (!link || isGenericTargetUrl(link)) return;
        var user = extractTargetUsernameFromUrl(link);
        if (user && isOwnPrSocialHandle(user)) return;
        if (user && own && user === own && user !== expected) return;

        var elText = ((el.innerText || el.textContent || '') + ' ' + ((el.getAttribute && el.getAttribute('aria-label')) || '')).replace(/\s+/g, ' ').trim();
        var isTargetBlank = !!(el.getAttribute && el.getAttribute('target') === '_blank');
        var looksLikeTaskAction = isAnchor && (actionLinkTextRe.test(elText) || isTargetBlank);

        if (!user) {
          // Post / reel / share link (/p/..., /reel/..., /tv/..., /user/p/..., /share/...)
          if (!postLink) postLink = link;
          return;
        }

        if (user && expected && user === expected) {
          if (!exactMatch) exactMatch = link;
          return;
        }

        if (isFollowTask && expected && user !== expected) {
          // On a follow task with an explicit @handle, trust only an explicit action link if PR.SOCIAL renamed the handle;
          // otherwise treat mismatched handles as noise so we never open the wrong profile!
          if (looksLikeTaskAction && !waitingForStartLink) {
            if (!explicitAction) explicitAction = link;
          } else if (!mismatch) {
            mismatch = link;
          }
          return;
        }

        if (looksLikeTaskAction && !explicitAction) {
          explicitAction = link;
        } else if (!otherLink) {
          otherLink = link;
        }
      }

      var anchors = scope.querySelectorAll('a[href]');
      for (var i = 0; i < anchors.length; i++) {
        var a = anchors[i];
        if (!vis(a) || inChromeNav(a)) continue;
        var l = extractTargetLink(a.getAttribute('href') || a.href || '');
        if (l) classify(l, a, true);
      }

      var attrs = scope.querySelectorAll('[href], [data-href], [data-url], [data-link], input, textarea');
      for (var j = 0; j < attrs.length; j++) {
        var e = attrs[j];
        if (!vis(e) || inChromeNav(e)) continue;
        var v = e.getAttribute('href') || e.getAttribute('data-href') || e.getAttribute('data-url') || e.getAttribute('data-link') || e.value || '';
        var l2 = extractTargetLink(v);
        if (l2) classify(l2, e, false);
      }

      if (isFollowTask) {
        if (exactMatch) return { link: exactMatch, mismatch: null };
        if (explicitAction) return { link: explicitAction, mismatch: null };
        if (!waitingForStartLink && postLink) return { link: postLink, mismatch: null };
        if (!waitingForStartLink && otherLink) return { link: otherLink, mismatch: null };
      } else {
        // On Like tasks, always prefer a real post/reel link over any profile link
        if (postLink) return { link: postLink, mismatch: null };
        if (explicitAction) return { link: explicitAction, mismatch: null };
        if (!waitingForStartLink && otherLink) return { link: otherLink, mismatch: null };
      }
      return { link: null, mismatch: mismatch };
    }

    // 1. Check first if PR.SOCIAL rejected Start because another task is already in progress!
    var inProgressRe = /Impossible de commencer la t[âa]che|Vous avez d[ée]j[àa] une t[âa]che en cours|already have a task in progress|cannot start task|task already in progress/i;
    var alertBoxLink = document.querySelector('[role="alert"], .toast, [class*="toast" i], [class*="alert" i]');
    var alertLinkTxt = alertBoxLink && vis(alertBoxLink) ? (alertBoxLink.innerText || '').replace(/\s+/g, ' ').trim() : '';

    // Search strictly inside the active task modal/panel first (avoids grabbing PR.SOCIAL footer/header links!)
    var modalRoot = findModalRoot();
    var modalHeading = headingOf(modalRoot);
    var modal = modalRoot ? (modalRoot.innerText || '').replace(/\s+/g, ' ').trim() : '';
    if (inProgressRe.test(alertLinkTxt) || inProgressRe.test(modal)) {
      closeModal(modalRoot);
      return JSON.stringify({ r: 'inprogress_alert' });
    }

    // STRICT TARGET-NETWORK GUARD: immediately close any wrong-network / screenshot modal!
    if (modalRoot && (otherNetworkRe.test(modalHeading) || screenshotTaskRe.test(modal) || (modalHeading && !targetTaskTitleRe.test(modalHeading)))) {
      closeModal(modalRoot);
      return JSON.stringify({ r: 'skipped', wrongNetwork: true });
    }

    // FAST EXIT: If all spots are already taken / expired on a verified target sheet, hit "Tâche suivante →" right away!
    var spotsTakenRe = /Toutes les places sont prises|derni[èe]re place|plus de places|aucune place|All spots (?:are )?taken|last spot|no spots? (?:left|available)/i;
    var expiredInModal = /d[ée]j[àa]\s+(?:[ée]t[ée]\s+)?compl[ée]t[ée]|expir[ée]e|plus\s+disponible|already\s+(?:completed|done|submitted)|no\s+longer\s+available|expired/i.test(modal);
    if (modalRoot && targetTaskTitleRe.test(modalHeading) && (spotsTakenRe.test(modal) || expiredInModal)) {
      var mBtns = modalRoot.querySelectorAll('button, a, [role="button"], input[type="button"], input[type="submit"]');
      for (var nb = 0; nb < mBtns.length; nb++) {
        var nbt = ((mBtns[nb].innerText || mBtns[nb].textContent || '') + ' ' + (mBtns[nb].getAttribute('aria-label') || ''))
          .replace(/\s+/g, ' ').trim();
        if (vis(mBtns[nb]) && /T[âa]che suivante|Next task/i.test(nbt)) {
          safeClick(mBtns[nb]);
          return JSON.stringify({ r: 'next_task', spotsTaken: true });
        }
      }
      closeModal(modalRoot);
      return JSON.stringify({ r: 'skipped', spotsTaken: true });
    }

    // Never fall back to document-wide links if we couldn't isolate the open task panel!
    if (!modalRoot) {
      return JSON.stringify({ r: 'skipped', reason: 'no_modal' });
    }

    var allowLike = !!window.__pbAllowLike;
    var allowFollow = window.__pbAllowFollow !== undefined ? !!window.__pbAllowFollow : !allowLike;
    var isFollow = targetPlatform === 'tiktok'
      ? /(?:Abonnement|S['’]abonner|Suivre|Follow)(?:\s+(?:(?:[àa]\s+(?:un|une)\s+(?:compte|cha[îi]ne|profil)\s+)?(?:(?:sur|on)\s+)?)?)?\s*Tik\s*Tok|Tik\s*Tok\s*[-–·:]?\s*(?:Abonnement|S['’]abonner|Suivre|Follow)/i.test(modalHeading)
      : /(?:Abonnement|Follow)\s+(?:sur|on)\s+Instagram/i.test(modalHeading);
    var isLike = targetPlatform === 'tiktok'
      ? /(?:J['’]aime|Aimer|Like)(?:\s+(?:(?:une\s+vid[ée]o\s+)?(?:(?:sur|on)\s+)?)?)?\s*Tik\s*Tok|Tik\s*Tok\s*[-–·:]?\s*(?:J['’]aime|Aimer|Like)/i.test(modalHeading) && !isFollow
      : /(?:J['’]aime|Like)\s+(?:sur|on)\s+Instagram/i.test(modalHeading) && !isFollow;
    var isComment = targetPlatform === 'tiktok'
      ? /(?:Commenter|Commentaire|Comment)(?:\s+(?:(?:sur|on)\s+)?)?\s*Tik\s*Tok/i.test(modalHeading)
      : /(?:Commenter|Commentaire|Comment)\s+(?:sur|on)\s+Instagram/i.test(modalHeading);
    if (isComment || (!isFollow && !isLike) || (isLike && !allowLike) || (isFollow && !allowFollow)) {
      closeModal(modalRoot);
      return JSON.stringify({ r: 'skipped' });
    }

    var handles = extractTaskHandles(modal);
    var waitingForStartLink = pendingStartLinkRe.test(modal);
    var searchResult = findBestLinkInScope(modalRoot, handles, isFollow, waitingForStartLink);
    if (searchResult.link) {
      return JSON.stringify({ r: 'link', u: searchResult.link, expected: handles.expected || '' });
    }

    // Only scan modal plain text for an explicit URL when the task is already started and the URL is safe (never prsocial.app or user's own account)
    if (!waitingForStartLink) {
      var modalTextLink = extractTargetLink(modal);
      if (modalTextLink) {
        var textUser = extractTargetUsernameFromUrl(modalTextLink);
        var matchesExpected = !isFollow || !handles.expected || !textUser || textUser === handles.expected;
        var notOwnAccount = !textUser || !handles.own || textUser !== handles.own || textUser === handles.expected;
        if (matchesExpected && notOwnAccount) {
          return JSON.stringify({ r: 'link', u: modalTextLink, expected: handles.expected || '' });
        }
      }
    }

    var buttons = modalRoot.querySelectorAll('button, a, [role="button"], input[type="button"], input[type="submit"]');
    for (var k = 0; k < buttons.length; k++) {
      var t = ((buttons[k].innerText || buttons[k].textContent || '') + ' ' + (buttons[k].getAttribute('aria-label') || ''))
        .replace(/\s+/g, ' ').trim();
      if (vis(buttons[k]) && /(?:^|\s)(?:Commencer|D[ée]marrer|Start task|Begin task)\b|^Start$/i.test(t)) {
        safeClick(buttons[k]);
        return JSON.stringify({ r: 'waiting', reason: 'starting', expected: handles.expected || '' });
      }
    }

    if (waitingForStartLink || searchResult.mismatch) {
      return JSON.stringify({
        r: 'waiting',
        reason: waitingForStartLink ? 'link_pending' : 'handle_mismatch',
        expected: handles.expected || '',
        candidate: searchResult.mismatch || ''
      });
    }

    var scrolled = false;
    var all = document.querySelectorAll('*');
    for (var s = 0; s < all.length && !scrolled; s++) {
      var el = all[s];
      if (el.scrollHeight > el.clientHeight + 40 && el.clientHeight > 120) {
        el.scrollTop = el.scrollTop + Math.round(el.clientHeight * 0.6);
        scrolled = true;
      }
    }
    if (!scrolled) {
      window.scrollBy(0, Math.round((window.innerHeight || 800) * 0.5));
    }

    var anchorsAll = document.querySelectorAll('a[href]');
    var seen = [];
    for (var z = 0; z < anchorsAll.length && seen.length < 3; z++) {
      var h = anchorsAll[z].getAttribute('href') || '';
      if (h) {
        seen.push(h.slice(0, 45));
      }
    }
    return JSON.stringify({ r: 'none', l: seen.join(' , ') });
  } catch (err) {
    return JSON.stringify({ r: 'error', msg: String(err) });
  }
})()
