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

    function fastText(e) {
      if (!e) return '';
      return String(e.textContent || e.innerText || '').replace(/\s+/g, ' ').trim();
    }

    function label(e) {
      if (!e) return '';
      var t = (e.textContent || e.innerText || '') + ' ' + ((e.getAttribute && e.getAttribute('aria-label')) || '');
      return t.replace(/\s+/g, ' ').trim();
    }

    function isDisabledBtn(el) {
      if (!el) return true;
      if (el.disabled === true) return true;
      if (el.getAttribute) {
        if (el.getAttribute('disabled') !== null) return true;
        if (el.getAttribute('aria-disabled') === 'true') return true;
      }
      var cls = String(el.className || '');
      if (/(?:^|\s|[-_])disabled(?:\s|[-_]|$)/i.test(cls)) return true;
      var par = el.parentElement;
      if (par) {
        if (par.getAttribute && par.getAttribute('aria-disabled') === 'true') return true;
        var pCls = String(par.className || '');
        if (/(?:^|\s|[-_])disabled(?:\s|[-_]|$)/i.test(pCls)) return true;
      }
      try {
        var st = getComputedStyle(el);
        if (st.pointerEvents === 'none') return true;
        var op = parseFloat(st.opacity || '1');
        if (!isNaN(op) && op < 0.45) return true;
      } catch (e) {}
      return false;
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

    function scrollAndClick(el) {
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

    var targetPlatform = String(window.__pbTargetPlatform || 'instagram').toLowerCase() === 'tiktok' ? 'tiktok' : 'instagram';
    var nonIgNonTtRe = /\b(?:You\s*Tube|Face\s*book|Twitter|Threads|Tele\s*gram|Snap\s*chat|Linked\s*In|Reddit|Pinterest|Discord|Spotify|Twitch|VK(?:ontakte)?|Rumble|Kick)\b|𝕏|(?:sur|on)\s+X\b/i;
    var otherNetworkRe = targetPlatform === 'tiktok'
      ? /\b(?:Instagram|You\s*Tube|Face\s*book|Twitter|Threads|Tele\s*gram|Snap\s*chat|Linked\s*In|Reddit|Pinterest|Discord|Spotify|Twitch|VK(?:ontakte)?|Rumble|Kick)\b|𝕏|(?:sur|on)\s+X\b/i
      : /\b(?:Tik\s*Tok|You\s*Tube|Face\s*book|Twitter|Threads|Tele\s*gram|Snap\s*chat|Linked\s*In|Reddit|Pinterest|Discord|Spotify|Twitch|VK(?:ontakte)?|Rumble|Kick)\b|𝕏|(?:sur|on)\s+X\b/i;
    var anyTaskTitleRe = /(?:(?:Abonnements?|J['’]aime|Commentaires?|Commenter|Comment|Follow|Like|Repost|Retweet|Partage|Share|Vue|View|Inscription|Sign\s*up|S['’]abonner|Suivre|Aimer)\s+(?:(?:[àa]\s+(?:un|une)\s+(?:compte|cha[îi]ne|profil|vid[ée]o|publication)\s+)?(?:(?:sur|on|[·\-–:])\s*)?)?[A-Za-zÀ-ÿ0-9𝕏 ]+|(?:Tik\s*Tok|Instagram|You\s*Tube|Face\s*book|Twitter)\s*[-–·:]?\s*(?:Abonnements?|J['’]aime|Follow|Like))/i;
    var igTaskTitleRe = /(?:Abonnements?|S['’]abonner|Suivre|J['’]aime|Aimer|Follow|Like)(?:\s+(?:(?:[àa]\s+(?:un|une)\s+(?:compte|profil|publication|vid[ée]o)\s+)?(?:(?:sur|on|[·\-–:])\s*)?)?)?\s*Instagram|Instagram\s*[-–·:]?\s*(?:Abonnements?|S['’]abonner|Suivre|J['’]aime|Aimer|Follow|Like)/i;
    var ttTaskTitleRe = /(?:Abonnements?|S['’]abonner|Suivre|J['’]aime|Aimer|Follow|Like)\s+(?:(?:[àa]\s+(?:un|une)\s+(?:compte|cha[îi]ne|profil|vid[ée]o|publication)\s+)?(?:(?:sur|on|[·\-–:])\s*)?)?Tik\s*Tok|Tik\s*Tok\s*[-–·:]?\s*(?:Abonnements?|S['’]abonner|Suivre|J['’]aime|Aimer|Follow|Like)/i;
    var targetTaskTitleRe = targetPlatform === 'tiktok' ? ttTaskTitleRe : igTaskTitleRe;
    var screenshotTaskRe = /Ajoutez une capture d['’][ée]cran|Ajouter une capture|Upload(?: a)? screenshot|Add(?: a)? screenshot|screenshot required/i;

    function findSheetClose(root) {
      var byLabel = find(/^(?:Fermer|Close)$/i);
      if (byLabel && (!root || root.contains(byLabel))) return byLabel;
      var scope = root || document;
      var btns = scope.querySelectorAll('button, a, [role="button"]');
      for (var i = 0; i < btns.length; i++) {
        var el = btns[i];
        if (!vis(el)) continue;
        var aria = ((el.getAttribute && (el.getAttribute('aria-label') || el.getAttribute('title'))) || '').trim();
        var txt = (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim();
        if (/^(?:Fermer|Close|Dismiss)$/i.test(aria) || /^[×✕✖]$/.test(txt)) {
          return el;
        }
      }
      if (root) {
        var rBox = root.getBoundingClientRect();
        for (var j = 0; j < btns.length; j++) {
          var b = btns[j];
          if (!vis(b)) continue;
          var br = b.getBoundingClientRect();
          var bt = (b.innerText || b.textContent || '').replace(/\s+/g, ' ').trim();
          if (bt === '' && b.querySelector && b.querySelector('svg')
            && br.width <= 52 && br.height <= 52
            && br.top >= rBox.top - 4 && br.top <= rBox.top + 96
            && br.right >= rBox.right - 96) {
            return b;
          }
        }
      }
      return null;
    }

    function findOpenTaskPanel() {
      var dialogs = document.querySelectorAll('[role="dialog"], [aria-modal="true"], .modal.show, .modal');
      for (var di = 0; di < dialogs.length; di++) {
        if (vis(dialogs[di])) {
          var dt = (dialogs[di].innerText || '').replace(/\s+/g, ' ').trim();
          if (anyTaskTitleRe.test(dt) || /(?:R[ÉE]COMPENSE|REWARD|PLACES RESTANTES|SPOTS LEFT)/i.test(dt) || screenshotTaskRe.test(dt)) {
            return dialogs[di];
          }
        }
      }
      var anchors = document.querySelectorAll('button, a, [role="button"], input[type="button"], input[type="submit"]');
      for (var ai = 0; ai < anchors.length; ai++) {
        var ab = anchors[ai];
        if (!vis(ab)) continue;
        var at = label(ab);
        if (!/(?:^|\s)(?:Commencer|D[ée]marrer|Start task|Begin task)\b|^Start$|V[ée]rifier|Verify|Ajoutez une capture|Upload(?: a)? screenshot|Annuler la t[âa]che|Cancel task/i.test(at)) {
          continue;
        }
        var root = ab;
        for (var k = 0; k < 12 && root; k++) {
          if (root === document.body || root === document.documentElement) break;
          var pt = (root.innerText || '').replace(/\s+/g, ' ').trim();
          if (pt.length > 1400) break;
          var priceHits = pt.match(/\$\s*\d+[.,]\d+/g);
          if (priceHits && priceHits.length >= 4) break;
          if ((/(?:R[ÉE]COMPENSE|REWARD|PLACES RESTANTES|SPOTS LEFT)/i.test(pt) || screenshotTaskRe.test(pt))
            && anyTaskTitleRe.test(pt)) {
            return root;
          }
          root = root.parentElement;
        }
      }
      return null;
    }

    function headingOfPanel(panel) {
      if (!panel) return '';
      var nodes = panel.querySelectorAll('h1, h2, h3, h4, strong, b, div, span, p');
      for (var i = 0; i < nodes.length; i++) {
        var el = nodes[i];
        if (!vis(el)) continue;
        var t = (el.innerText || el.textContent || '').replace(/\s+/g, ' ').trim();
        if (t.length >= 8 && t.length <= 90 && anyTaskTitleRe.test(t)) {
          var m = t.match(anyTaskTitleRe);
          if (m) return m[0];
        }
      }
      var fm = (panel.innerText || '').replace(/\s+/g, ' ').trim().match(anyTaskTitleRe);
      return fm ? fm[0] : '';
    }

    var otherNetworkIconRe = targetPlatform === 'tiktok'
      ? /\b(?:instagram|ig_icon|insta|you\s*tube|youtu\.be|face\s*book|fb\.com|fb\.watch|twitter|x\.com|t\.me|tele\s*gram|threads|snap\s*chat|linked\s*in|reddit|pinterest|discord|spotify|twitch|vkontakte|vk\.com|rumble|kick)\b/i
      : /\b(?:tik\s*tok|you\s*tube|youtu\.be|face\s*book|fb\.com|fb\.watch|twitter|x\.com|t\.me|tele\s*gram|threads|snap\s*chat|linked\s*in|reddit|pinterest|discord|spotify|twitch|vkontakte|vk\.com|rumble|kick)\b/i;
    var nonIgNonTtIconRe = /\b(?:you\s*tube|youtu\.be|face\s*book|fb\.com|fb\.watch|twitter|x\.com|t\.me|tele\s*gram|threads|snap\s*chat|linked\s*in|reddit|pinterest|discord|spotify|twitch|vkontakte|vk\.com|rumble|kick)\b/i;
    var instagramIconRe = /\b(?:instagram|ig_icon|insta)\b|instagram\.com/i;
    var tiktokIconRe = /\b(?:tik\s*tok|tt_icon|douyin)\b|tiktok\.com/i;
    var lockedHighRewardRe = /R[ée]mun[ée]ration plus [ée]lev[ée]e|d[ée]bloqu[ée]es? au niveau|Higher reward|unlocked at level/i;

    function collectElementMarkers(el) {
      if (!el) return '';
      var parts = [];
      try {
        if (el.getAttribute) {
          parts.push(
            el.getAttribute('aria-label') || '',
            el.getAttribute('title') || '',
            el.getAttribute('data-platform') || '',
            el.getAttribute('data-network') || '',
            el.getAttribute('data-social') || '',
            el.getAttribute('href') || '',
            el.getAttribute('data-href') || '',
            el.getAttribute('data-url') || '',
            el.getAttribute('data-link') || '',
            el.getAttribute('class') || ''
          );
        }
      } catch (e0) {}
      try {
        var nodes = el.querySelectorAll ? el.querySelectorAll('img, svg, use, a[href], [data-href], [data-url], [data-link], [data-platform], [data-network], [data-social], [aria-label]') : [];
        var limit = Math.min(nodes.length, 30);
        for (var ni = 0; ni < limit; ni++) {
          var n = nodes[ni];
          if (!n || !n.getAttribute) continue;
          parts.push(
            n.getAttribute('alt') || '',
            n.getAttribute('src') || '',
            n.getAttribute('href') || '',
            n.getAttribute('data-href') || '',
            n.getAttribute('data-url') || '',
            n.getAttribute('data-link') || '',
            n.getAttribute('xlink:href') || '',
            n.getAttribute('aria-label') || '',
            n.getAttribute('title') || '',
            n.getAttribute('data-platform') || '',
            n.getAttribute('data-network') || '',
            n.getAttribute('data-social') || '',
            n.getAttribute('class') || ''
          );
          if (n.tagName && n.tagName.toLowerCase() === 'svg') {
            var svgTitle = n.querySelector && n.querySelector('title');
            if (svgTitle && svgTitle.textContent) parts.push(svgTitle.textContent);
          }
        }
      } catch (e1) {}
      return parts.join(' ');
    }

    function hasTikTokBrandIcon(el) {
      if (!el || !el.querySelectorAll) return false;
      try {
        var nodes = el.querySelectorAll('svg, svg path, svg g, svg circle, svg rect, svg stop');
        var hasCyan = false;
        var hasPinkRed = false;
        var lim = Math.min(nodes.length, 40);
        for (var i = 0; i < lim; i++) {
          var n = nodes[i];
          var attrs = [
            n.getAttribute && n.getAttribute('fill') || '',
            n.getAttribute && n.getAttribute('stroke') || '',
            n.getAttribute && n.getAttribute('stop-color') || '',
            n.style && n.style.fill || '',
            n.style && n.style.color || ''
          ].join(' ').toLowerCase();
          if (/#(?:25f4ee|00f2ea|69c9d0|0ff)\b|rgb\(\s*(?:37,\s*244,\s*238|0,\s*242,\s*234|105,\s*201,\s*208)/.test(attrs)) {
            hasCyan = true;
          }
          if (/#(?:fe2c55|ee1d52|ff0050)\b|rgb\(\s*(?:254,\s*44,\s*85|238,\s*29,\s*82|255,\s*0,\s*80)/.test(attrs)) {
            hasPinkRed = true;
          }
        }
        return (hasCyan && hasPinkRed) || hasCyan;
      } catch (e) {}
      return false;
    }

    function hasInstagramGradientIcon(el) {
      if (!el || !el.querySelectorAll) return false;
      // Avoid expensive getComputedStyle scans on large layout containers
      var rawLen = (el.textContent || '').length;
      if (rawLen > 420) return false;
      try {
        var svgs = el.querySelectorAll('svg linearGradient stop, svg radialGradient stop');
        var hasWarm = false;
        var hasMagenta = false;
        for (var i = 0; i < svgs.length; i++) {
          var c = String(svgs[i].getAttribute('stop-color') || (svgs[i].style && svgs[i].style.stopColor) || '').toLowerCase();
          if (/#f[0-9a-f]{5}|#e[0-9a-f]{5}|orange|yellow/.test(c)) hasWarm = true;
          if (/#(?:c|d|e|8|9)[0-9a-f]{5}|magenta|purple|pink/.test(c)) hasMagenta = true;
        }
        if (hasWarm && hasMagenta) return true;
        var boxes = el.querySelectorAll('div, span, img');
        var lim = Math.min(boxes.length, 8);
        for (var bi = 0; bi < lim; bi++) {
          var box = boxes[bi];
          if (box.children && box.children.length > 2) continue;
          var bg = getComputedStyle(box).backgroundImage || '';
          if (bg.indexOf('gradient') >= 0 && /(?:240|245|250|253|254|221|225|193|131)/.test(bg)) {
            return true;
          }
        }
      } catch (e) {}
      return false;
    }

    function detectCardPlatform(card, fallbackBtn) {
      var target = card || fallbackBtn;
      if (!target) return 'unknown';
      var cardText = (target.innerText || target.textContent || '').replace(/\s+/g, ' ').trim();
      if (lockedHighRewardRe.test(cardText)) return 'locked';
      var titleMatch = cardText.match(anyTaskTitleRe);
      var titleText = titleMatch ? titleMatch[0] : '';
      var markers = collectElementMarkers(target);

      // Explicit non-IG/non-TT network title or icon ALWAYS disqualifies the card!
      if (titleText && nonIgNonTtRe.test(titleText)) return 'other';
      if (nonIgNonTtIconRe.test(markers) && !instagramIconRe.test(titleText) && !tiktokIconRe.test(titleText)) return 'other';
      if (nonIgNonTtIconRe.test(cardText) && !instagramIconRe.test(titleText) && !tiktokIconRe.test(titleText)) return 'other';

      // Explicit TikTok detection (title OR icon/metadata/SVG colors)
      if (ttTaskTitleRe.test(titleText || cardText)) return 'tiktok';
      if ((tiktokIconRe.test(markers) || hasTikTokBrandIcon(target)) && !instagramIconRe.test(markers) && !hasInstagramGradientIcon(target)) return 'tiktok';
      if (/\btik\s*tok\b/i.test(cardText) && !/\binstagram\b/i.test(cardText)) return 'tiktok';

      // Explicit Instagram detection (title OR icon/metadata/gradient)
      if (igTaskTitleRe.test(titleText || cardText)) {
        if ((tiktokIconRe.test(markers) || hasTikTokBrandIcon(target)) && !instagramIconRe.test(markers) && !hasInstagramGradientIcon(target)) {
          return 'tiktok';
        }
        return 'instagram';
      }
      if (instagramIconRe.test(markers) || hasInstagramGradientIcon(target)) {
        return 'instagram';
      }
      return 'unknown';
    }

    function findTaskCard(btn) {
      var cur = btn;
      var best = btn;
      for (var d = 0; d < 8 && cur && cur.parentElement; d++) {
        var parent = cur.parentElement;
        if (!parent || parent === document.body || parent === document.documentElement) break;
        var pt = fastText(parent);
        if (pt.length > 560) break;
        if (/Tous les r[ée]seaux|All networks/i.test(pt)) break;
        // Stop climbing before crossing into a container holding multiple task cards (including plural & Commenter!)
        var taskMatches = pt.match(/(?:Abonnements?|S['’]abonner|Suivre|J['’]aime|Aimer|Commentaires?|Commenter|Follow|Like|Comment)\s+(?:sur|on|[·\-–:])\s*[A-Za-zÀ-ÿ0-9𝕏]+/gi);
        if (taskMatches && taskMatches.length > 1) break;
        var priceMatches = pt.match(/\$\s*\d+[.,]\d+/g);
        if (priceMatches && priceMatches.length > 1) break;
        best = parent;
        if ((priceMatches && priceMatches.length === 1 || /\b(?:Tik\s*Tok|Instagram)\b/i.test(pt)) && pt.length >= 20) {
          return parent;
        }
        cur = parent;
      }
      return best;
    }

    function trySelectTargetTab() {
      if (window.__pbIgTabTried) return false;
      var allButtons = document.querySelectorAll('button, a, [role="tab"], [role="button"]');
      var explicitIgTab = null;
      var allTab = null;
      for (var i = 0; i < allButtons.length; i++) {
        var el = allButtons[i];
        if (!vis(el)) continue;
        var r = el.getBoundingClientRect();
        if (r.top < 36 || r.top > 360 || r.height > 110 || r.width > 160) continue;
        var txt = label(el);
        if (/\$\s*\d+[.,]\d+/.test(txt) || /(?:Abonnement|J['’]aime|Commentaire|Follow|Like|Comment)\s+(?:sur|on)/i.test(txt)) continue;
        var meta = [
          txt,
          el.getAttribute && el.getAttribute('aria-label') || '',
          el.getAttribute && el.getAttribute('title') || '',
          el.getAttribute && el.getAttribute('href') || '',
          el.getAttribute && el.getAttribute('data-platform') || '',
          el.getAttribute && el.getAttribute('data-network') || ''
        ].join(' ');
        var img = el.querySelector && el.querySelector('img[alt]');
        if (img) meta += ' ' + (img.getAttribute('alt') || '');
        var svgTitle = el.querySelector && el.querySelector('svg title');
        if (svgTitle) meta += ' ' + (svgTitle.textContent || '');
        if (!explicitIgTab && /instagram/i.test(meta) && txt.length <= 40) {
          explicitIgTab = el;
        }
        if (!allTab && /^(?:Tous|All)(?:\s+\d+)?$/i.test(txt)) {
          allTab = el;
        }
      }
      function isTabActive(tab) {
        if (!tab) return false;
        if (tab.getAttribute && (tab.getAttribute('aria-selected') === 'true' || tab.getAttribute('aria-pressed') === 'true')) return true;
        var cls = String(tab.className || '').toLowerCase();
        if (/\b(?:active|selected|current)\b/.test(cls)) return true;
        return false;
      }

      if (explicitIgTab && !isTabActive(explicitIgTab)) {
        window.__pbIgTabTried = 1;
        scrollAndClick(explicitIgTab);
        return true;
      }
      // Fallback for icon-only PR.SOCIAL filter bar: [Tous] [IG gradient icon + count] [X] [TikTok] [+N]
      if (allTab && allTab.parentElement) {
        var row = allTab.parentElement;
        var siblings = [];
        for (var si = 0; si < row.children.length; si++) {
          var ch = row.children[si];
          if (!vis(ch)) continue;
          var cr = ch.getBoundingClientRect();
          if (cr.width >= 32 && cr.width <= 140 && cr.height >= 32 && cr.height <= 110) {
            siblings.push(ch);
          }
        }
        if (siblings.length >= 3 && siblings[0] === allTab) {
          var igCandidate = siblings[1];
          var igMeta = label(igCandidate) + ' ' + ((igCandidate.getAttribute && igCandidate.getAttribute('aria-label')) || '') + ' ' + ((igCandidate.getAttribute && igCandidate.getAttribute('href')) || '');
          var hasGradientSvg = !!(igCandidate.querySelector && igCandidate.querySelector('svg linearGradient, svg radialGradient, svg stop'));
          if (hasGradientSvg && !otherNetworkRe.test(igMeta)) {
            var allBg = getComputedStyle(allTab).backgroundColor;
            var igBg = getComputedStyle(igCandidate).backgroundColor;
            var igActive = isTabActive(igCandidate) || (!isTabActive(allTab) && allBg !== igBg);
            if (!igActive) {
              window.__pbIgTabTried = 1;
              scrollAndClick(igCandidate);
              return true;
            }
          }
        }
      }
      return false;
    }

    function trySelectInstagramTab() {
      return trySelectTargetTab();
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
    window.__pbKnownTasks = window.__pbKnownTasks || {};

    var apiSnap = window.__pbLastPrApi;
    var apiFresh = apiSnap && (Date.now() - Number(apiSnap.ts || 0)) < 12000 ? apiSnap : null;
    var followLockRe = /follows?\s+(?:are|currently)\s+(?:being\s+)?checked|abonnements?\s+(?:sont\s+)?en\s+cours\s+de\s+v[ée]rification/i;

    var alertBox = document.querySelector('[role="alert"], [role="dialog"], .modal.show, .modal, .toast, [class*="toast" i], [class*="alert" i]');
    var alertText = alertBox && vis(alertBox) ? (alertBox.innerText || '').replace(/\s+/g, ' ').trim() : '';
    var bodyTextNow = (document.body ? document.body.innerText : '').replace(/\s+/g, ' ').trim();
    if (apiFresh && apiFresh.status === 429) {
      return JSON.stringify({ r: 'rate_429', retryAfter: apiFresh.retryAfter || 30, hint: (apiFresh.msg || 'HTTP 429').slice(0, 140) });
    }
    if ((apiFresh && apiFresh.followLock) || followLockRe.test(alertText) || followLockRe.test(bodyTextNow)) {
      return JSON.stringify({ r: 'follow_review_lock', hint: (alertText || (apiFresh && apiFresh.msg) || 'Follows under review').slice(0, 140) });
    }
    var inProgressRe = /Impossible de commencer la t[âa]che|Vous avez d[ée]j[àa] une t[âa]che en cours|already have a task in progress|cannot start task|task already in progress/i;
    if (inProgressRe.test(alertText) || inProgressRe.test(bodyTextNow)) {
      var nextOnAlert = find(/T[âa]che suivante|Next task/i);
      if (nextOnAlert) {
        scrollAndClick(nextOnAlert);
        return JSON.stringify({ r: 'next_task', from: 'inprogress_alert' });
      }
      var closeAlert = find(/^(?:OK|Compris|Got it|Understood|Fermer|Close|Dismiss)$/i) || document.querySelector('[aria-label*="Fermer"], [aria-label*="Close" i]');
      if (closeAlert) {
        scrollAndClick(closeAlert);
      }
      try { window.scrollTo(0, 0); } catch (e) {}
      return JSON.stringify({ r: 'inprogress_alert' });
    }

    // STRICT TARGET-NETWORK GUARD on any already-open task panel (closes wrong-network / screenshot sheets immediately!).
    var spotsTakenRe = /Toutes les places sont prises|derni[èe]re place|plus de places|aucune place|All spots (?:are )?taken|last spot|no spots? (?:left|available)/i;
    var openPanel = findOpenTaskPanel();
    if (openPanel) {
      var openHeading = headingOfPanel(openPanel);
      var openText = (openPanel.innerText || '').replace(/\s+/g, ' ').trim();
      var openIsOther = (openHeading && otherNetworkRe.test(openHeading))
        || (openHeading && !targetTaskTitleRe.test(openHeading))
        || (!openHeading && otherNetworkRe.test(openText) && !targetTaskTitleRe.test(openText))
        || screenshotTaskRe.test(openText);
      if (openIsOther) {
        var badClose = findSheetClose(openPanel);
        if (badClose) scrollAndClick(badClose);
        return JSON.stringify({ r: 'closed', wrongNetwork: true, heading: (openHeading || '').slice(0, 80) });
      }
      // Fast chaining on target sheets where all spots are already taken!
      if (spotsTakenRe.test(openText) && targetTaskTitleRe.test(openHeading || openText)) {
        var nextOnFull = find(/T[âa]che suivante|Next task/i);
        if (nextOnFull && openPanel.contains(nextOnFull)) {
          scrollAndClick(nextOnFull);
          return JSON.stringify({ r: 'next_task', spotsTaken: true });
        }
      }
    }

    // Si une tache déjà faite attend d'etre verifiee ("Vérifier mon ..." / "Revérifier" / "Verify" / "Keep task"), on la verifie avant de fermer!
    var pendingCheck = find(/V[ée]rifier mon abonnement|(?:Verify|Check) (?:my )?follow/i)
      || find(/V[ée]rifier mon j['’]aime|(?:Verify|Check) (?:my )?like/i)
      || find(/Valider la t[âa]che|Validate task|Complete task/i)
      || find(/Rev[ée]rifier(?:\s+dans\s+\d+\s*s)?|Re-?verify(?:\s+in\s+\d+\s*s)?|Verify\s+in\s+\d+\s*s/i)
      || find(/(?:^|\s)(?:V[ée]rifier|Verify)\b/i)
      || find(/^(?:Garder la t[âa]che|Keep task)/i);
    if (pendingCheck) {
      var pendingKind = /j['’]aime|like/i.test(label(pendingCheck)) ? 'like' : 'follow';
      return JSON.stringify({ r: 'pending_verify', k: pendingKind });
    }

    // Si une fiche cible est deja ouverte avec "Commencer" / "Start task", on l'analyse directement.
    var alreadyOpenStart = find(/(?:^|\s)(?:Commencer|D[ée]marrer|Start task|Begin task)\b|^Start$/i);
    if (alreadyOpenStart) {
      return JSON.stringify({ r: 'open_panel' });
    }

    // Fiche cible ouverte sans Commencer ni Vérifier : enchaîner directement sur Tâche suivante si disponible.
    if (openPanel) {
      var nextOnOpenTarget = find(/T[âa]che suivante|Next task/i);
      if (nextOnOpenTarget && openPanel.contains(nextOnOpenTarget) && targetTaskTitleRe.test(headingOfPanel(openPanel))) {
        scrollAndClick(nextOnOpenTarget);
        return JSON.stringify({ r: 'next_task' });
      }
    }

    // Une autre fiche ouverte (modale sans Vérifier ni Commencer) : fermer proprement au lieu de sauter vers une autre plateforme.
    var close = findSheetClose(openPanel);
    if (close) {
      scrollAndClick(close);
      return JSON.stringify({ r: 'closed' });
    }

    // Stay directly on the "Tous" tab (no wasted round-trips switching to the Instagram filter tab on reload!)
    // Strict per-card icon + title filtering below picks ONLY Instagram tasks and ignores YouTube/TikTok/X/etc.

    // Tache en cours : Continuer / Continue UNIQUEMENT si la carte appartient explicitement a targetPlatform (icone + titre)!
    var otherContinuePlatform = '';
    if (!window.__pbSkipContinue) {
      var allElsCont = els();
      var contAllowFollow = window.__pbAllowFollow !== undefined ? !!window.__pbAllowFollow : !window.__pbAllowLike;
      var contAllowLike = !!window.__pbAllowLike;
      for (var ci2 = 0; ci2 < allElsCont.length; ci2++) {
        var cBtn = allElsCont[ci2];
        if (!vis(cBtn)) continue;
        var cLbl = label(cBtn);
        if (!/\b(?:Continuer|Continue|Reprendre|Resume)\b/i.test(cLbl)) continue;
        var cCard = findTaskCard(cBtn);
        var cCardText = cCard ? (cCard.innerText || '').replace(/\s+/g, ' ').trim() : cLbl;
        var cPlatform = detectCardPlatform(cCard, cBtn);
        if ((cPlatform === 'tiktok' || cPlatform === 'instagram') && cPlatform !== targetPlatform && !screenshotTaskRe.test(cCardText) && !otherContinuePlatform) {
          otherContinuePlatform = cPlatform;
        }
        if (cPlatform !== targetPlatform || screenshotTaskRe.test(cCardText)) {
          continue; // Never reopen unwanted network / locked / screenshot tasks!
        }
        var cTitleMatch = cCardText.match(anyTaskTitleRe);
        var cTitle = cTitleMatch ? cTitleMatch[0] : cCardText;
        var cIsFollow = targetPlatform === 'tiktok'
          ? /(?:Abonnement|S['’]abonner|Suivre|Follow)(?:\s+(?:(?:[àa]\s+(?:un|une)\s+(?:compte|cha[îi]ne|profil)\s+)?(?:(?:sur|on)\s+)?)?)?\s*Tik\s*Tok|Tik\s*Tok\s*[-–·:]?\s*(?:Abonnement|S['’]abonner|Suivre|Follow)|\b(?:Abonnement|S['’]abonner|Suivre|Follow)\b/i.test(cTitle) && !/(?:J['’]aime|Aimer|Like)/i.test(cTitle)
          : /(?:Abonnement|Follow)\s+(?:sur|on)\s+Instagram|Instagram\s*[-–·:]?\s*(?:Abonnement|Follow)/i.test(cTitle);
        var cIsLike = targetPlatform === 'tiktok'
          ? /(?:J['’]aime|Aimer|Like)(?:\s+(?:(?:une\s+vid[ée]o\s+)?(?:(?:sur|on)\s+)?)?)?\s*Tik\s*Tok|Tik\s*Tok\s*[-–·:]?\s*(?:J['’]aime|Aimer|Like)|\b(?:J['’]aime|Aimer|Like)\b/i.test(cTitle) && !cIsFollow
          : /(?:J['’]aime|Like)\s+(?:sur|on)\s+Instagram|Instagram\s*[-–·:]?\s*(?:J['’]aime|Like)/i.test(cTitle) && !cIsFollow;
        // Fallback when PR.SOCIAL's active-task banner omits Follow/Like label ("Tâche en cours · TikTok · @user")
        if (!cIsFollow && !cIsLike && targetPlatform === 'tiktok') {
          if (/vid[ée]o|video/i.test(cCardText) && contAllowLike) cIsLike = true;
          else if (contAllowFollow) cIsFollow = true;
          else if (contAllowLike) cIsLike = true;
        }
        if ((!cIsFollow && !cIsLike) || (cIsFollow && !contAllowFollow) || (cIsLike && !contAllowLike)) {
          continue;
        }
        window.__pbCancelOther = 0;
        scrollAndClick(cBtn);
        return JSON.stringify({ r: 'continue', k: cIsLike ? 'like' : 'follow', platform: targetPlatform });
      }
    }

    if (window.__pbWaitInProgress) {
      return JSON.stringify({ r: 'none' });
    }

    var allowFollow = window.__pbAllowFollow !== undefined ? !!window.__pbAllowFollow : !window.__pbAllowLike;
    var allowLike = !!window.__pbAllowLike;

    // Detection stricte de la banniere anti-ban / limite horaire PR.SOCIAL ("Une pause pour protéger vos comptes").
    function parseStrictDuration(raw, allowBareClock) {
      if (!raw) return 0;
      var s = String(raw).replace(/[⏱⏰⏳]/g, ' ').replace(/\s+/g, ' ').trim();
      if (!s || s.length > 48) return 0;

      // Ex: "1 h 15 min", "2h", "1 heure 30"
      var hm = s.match(/^(\d{1,2})\s*h(?:eures?|r)?(?:\s*(\d{1,2})\s*m(?:in(?:utes?)?)?)?$/i);
      if (hm) {
        var h = parseInt(hm[1], 10) || 0;
        var m = parseInt(hm[2] || '0', 10) || 0;
        if (h >= 0 && h <= 24 && m >= 0 && m < 60 && (h > 0 || m > 0)) {
          return h * 3600 + m * 60;
        }
        return 0;
      }

      // Ex: "2 min", "15 minutes", "1m"
      var minOnly = s.match(/^(\d{1,3})\s*min(?:utes?)?$/i) || s.match(/^(\d{1,3})\s*m$/i);
      if (minOnly) {
        var mins = parseInt(minOnly[1], 10) || 0;
        if (mins > 0 && mins <= 180) return mins * 60;
        return 0;
      }

      // Ex: "45 s", "30 sec", "30 secondes"
      var secOnly = s.match(/^(\d{1,3})\s*s(?:ec(?:ondes?)?)?$/i);
      if (secOnly) {
        var sc = parseInt(secOnly[1], 10) || 0;
        if (sc > 0 && sc <= 300) return sc;
        return 0;
      }

      // Ex: "04:32", "15:00" (uniquement si autorise comme badge minuteur)
      if (allowBareClock) {
        var mmss = s.match(/^(\d{1,2}):(\d{2})$/);
        if (mmss) {
          var cm = parseInt(mmss[1], 10) || 0;
          var cs = parseInt(mmss[2], 10) || 0;
          if (cm <= 120 && cs < 60 && (cm > 0 || cs > 0)) {
            return cm * 60 + cs;
          }
        }
      }
      return 0;
    }

    function isInstagramText(raw) {
      return /\binstagram\b|\big\b/i.test(String(raw || ''));
    }

    function isTikTokText(raw) {
      return /\btik\s*tok\b/i.test(String(raw || ''));
    }

    function isOtherPlatformText(raw) {
      var s = String(raw || '');
      if (!s) return false;
      var namedRe = /\b(?:twitter|you\s*tube|face\s*book|snap\s*chat|tele\s*gram|threads|linked\s*in|reddit|pinterest|discord|spotify|twitch|vkontakte|rumble|kick)\b/i;
      if (namedRe.test(s)) {
        return true;
      }
      if (/𝕏/.test(s)) {
        return true;
      }
      // Delimited standalone "X" platform name (e.g., "· X", "X ·", "sur X", "on X", "compte X", "X (Twitter)", "X Limite", "X Abonnements")
      if (/(?:^|[·•|:\-\/(,\s])X(?=\s*(?:[·•|:\-\/),]|$|\(|limite|limit|pause|abonnements?|j['’]aime|follow|like|comment|post|repost|retweet|t[âa]ches?|tasks?))/i.test(s)) {
        return true;
      }
      if (/\b(?:sur|on|pour|for|compte(?:s)?|account(?:s)?)\s+X\b/i.test(s)) {
        return true;
      }
      return false;
    }

    function parseFutureDatePause(raw) {
      var s = String(raw || '').replace(/\s+/g, ' ').trim();
      var months = {
        'janv': 0, 'jan': 0, 'janvier': 0, 'january': 0,
        'fevr': 1, 'fev': 1, 'fevrier': 1, 'feb': 1, 'february': 1,
        'mars': 2, 'mar': 2, 'march': 2,
        'avr': 3, 'avril': 3, 'apr': 3, 'april': 3,
        'mai': 4, 'may': 4,
        'juin': 5, 'jun': 5, 'june': 5,
        'juil': 6, 'juillet': 6, 'jul': 6, 'july': 6,
        'aout': 7, 'aug': 7, 'august': 7,
        'sept': 8, 'sep': 8, 'septembre': 8, 'september': 8,
        'oct': 9, 'octobre': 9, 'october': 9,
        'nov': 10, 'novembre': 10, 'november': 10,
        'dec': 11, 'decembre': 11, 'december': 11
      };
      var norm = s.normalize ? s.normalize('NFD').replace(/[\u0300-\u036f]/g, '') : s;
      var dm = norm.match(/(?:jusqu['’]?\s*au|avant\s+le|until|before)\s+(\d{1,2})\s+([a-z]{3,10})\.?(?:[\s,]+(?:a\s+)?(\d{1,2})[:h](\d{2}))?/i);
      if (dm) {
        var day = parseInt(dm[1], 10);
        var monKey = String(dm[2] || '').toLowerCase().replace(/\.$/, '');
        var monIdx = months.hasOwnProperty(monKey) ? months[monKey] : -1;
        if (monIdx >= 0 && day >= 1 && day <= 31) {
          var now = new Date();
          var target = new Date(now.getFullYear(), monIdx, day, dm[3] ? parseInt(dm[3], 10) : 9, dm[4] ? parseInt(dm[4], 10) : 0, 0, 0);
          if (target.getTime() < now.getTime() - 3600000) {
            target.setFullYear(now.getFullYear() + 1);
          }
          var diffSec = Math.round((target.getTime() - now.getTime()) / 1000);
          if (diffSec > 0) {
            return { secs: Math.min(diffSec, 14 * 24 * 3600), text: dm[0].trim() };
          }
        }
      }
      var bare = norm.match(/(?:jusqu['’]?\s*au|avant\s+le|until|before)\s+(?:le\s+)?(\d{1,2})(?:[\s,]+(?:a\s+)?(\d{1,2})[:h](\d{2}))?(?!\s*(?:h|min|s|sec))/i);
      if (bare) {
        var bDay = parseInt(bare[1], 10);
        if (bDay >= 1 && bDay <= 31) {
          var bNow = new Date();
          var bTarget = new Date(bNow.getFullYear(), bNow.getMonth(), bDay, bare[2] ? parseInt(bare[2], 10) : 9, bare[3] ? parseInt(bare[3], 10) : 0, 0, 0);
          if (bTarget.getTime() < bNow.getTime() - 3600000) {
            bTarget.setMonth(bNow.getMonth() + 1);
          }
          var bDiff = Math.round((bTarget.getTime() - bNow.getTime()) / 1000);
          if (bDiff > 0) {
            return { secs: Math.min(bDiff, 14 * 24 * 3600), text: bare[0].trim() };
          }
        }
      }
      return null;
    }

    function isInsidePlatformTabStrip(el) {
      var cur = el;
      for (var i = 0; i < 4 && cur; i++) {
        var tag = (cur.tagName || '').toLowerCase();
        if (tag === 'button' || tag === 'a' || (cur.getAttribute && cur.getAttribute('role') === 'tab')) {
          var t = (cur.innerText || cur.textContent || '').replace(/\s+/g, ' ').trim();
          if (t.length <= 28 && !/Une pause pour prot|Limite (?:horaire|journali)|en pause jusqu|avant le \d/i.test(t)) {
            return true;
          }
        }
        cur = cur.parentElement;
      }
      return false;
    }

    function detectPrPauseBanner(wantedPlatform) {
      var headlineRe = /Une pause pour prot[ée]ger vos comptes|Limite (?:horaire|journali[èe]re|quotidienne) atteinte|sont en pause jusqu['’]|est en pause jusqu['’]|t[âa]ches? .* en pause|ne pouvez pas (?:encore )?faire de t[âa]ches? avant|pause to protect your accounts|hourly limit reached|daily limit reached|tasks? (?:are |is )?paused until|cannot do tasks? (?:yet )?before/i;
      var rowLimitHintRe = /limite|limit|pause|quota|atteint|reached|horaire|quotidien|journali[èe]r|daily|hourly/i;
      var stopExpandRe = /\$\s*\d+[.,]\d+|(?:Commentaire|Abonnement|J['’]aime|Follow|Like)\s+(?:sur|on)\s+(?:Instagram|X|Twitter|TikTok|YouTube|Facebook|Snapchat|Telegram)|il y a\s+\d+\s*(?:min|h|heure|jour|sec)|\bago\b/i;
      var multiNetworkHeaderRe = /Tous les r[ée]seaux|All networks/i;

      function platformFlagsForElement(el) {
        var txt = fastText(el);
        var markers = collectElementMarkers(el);
        return {
          text: txt,
          markers: markers,
          ig: isInstagramText(txt) || instagramIconRe.test(markers) || hasInstagramGradientIcon(el),
          tt: isTikTokText(txt) || tiktokIconRe.test(markers),
          other: isOtherPlatformText(txt) || nonIgNonTtIconRe.test(markers) || nonIgNonTtIconRe.test(txt)
        };
      }

      function countDistinctPlatforms(flags) {
        return (flags.ig ? 1 : 0) + (flags.tt ? 1 : 0) + (flags.other ? 1 : 0);
      }

      function matchesOnlyPlatform(flags, platform) {
        if (platform === 'instagram') return flags.ig && !flags.tt && !flags.other;
        if (platform === 'tiktok') return flags.tt && !flags.ig && !flags.other;
        return false;
      }

      function extractDurationFromCard(targetCard, targetText) {
        var secs = 0;
        var durationSource = 'fallback';
        var durationText = '';

        // 0. Priorite absolue aux dates longues ("jusqu'au 4 janv., 08:25", "avant le 13")
        var futureDate = parseFutureDatePause(targetText);
        if (futureDate && futureDate.secs > 0) {
          secs = futureDate.secs;
          durationSource = 'date';
          durationText = futureDate.text;
        }

        // 1. Badge horloge autonome (ex: "2 min", "15 min", "1 h 10 min").
        if (secs <= 0 && targetCard && targetCard.querySelectorAll) {
          var inner = targetCard.querySelectorAll('span, small, strong, b, div, time');
          for (var bi = 0; bi < inner.length; bi++) {
            var bEl = inner[bi];
            if (!vis(bEl)) continue;
            if (bEl.children && bEl.children.length > 2) continue;
            var bTxt = (bEl.innerText || bEl.textContent || '').replace(/\s+/g, ' ').trim();
            if (!bTxt || bTxt.length > 28) continue;
            var hasClockIcon = !!(bEl.querySelector && bEl.querySelector('svg'))
              || /[⏱⏰⏳]/.test(bTxt)
              || !!(bEl.parentElement && bEl.parentElement.querySelector && bEl.parentElement.querySelector('svg'));
            var parsedBadge = parseStrictDuration(bTxt, hasClockIcon);
            if (parsedBadge > 0) {
              secs = parsedBadge;
              durationSource = 'badge';
              durationText = bTxt;
              break;
            }
          }
        }

        // 2. Fallback cible : phrases explicites de duree.
        if (secs <= 0) {
          var cleaned = targetText
            .replace(/(?:atteinte|reached|limit(?:e)?)\s*[:·\-]?\s*\d+/gi, ' ')
            .replace(/\d+\s*(?:t[âa]ches?|tasks?)/gi, ' ')
            .replace(/il y a\s*\d+\s*(?:h(?:eures?)?|min(?:utes?)?|s(?:ec(?:ondes?)?)?|j(?:ours?)?)/gi, ' ')
            .replace(/\d+\s*(?:h|hr|m|min|s|sec)\s*ago\b/gi, ' ');

          var phraseHm = cleaned.match(/(?:dans|reprise dans|attendre|in|wait|retry in)?\s*\b(\d{1,2})\s*h(?:eures?|r)?(?:\s*(\d{1,2})\s*m(?:in(?:utes?)?)?)?\b/i);
          var phraseMin = cleaned.match(/(?:dans|reprise dans|attendre|in|wait|retry in)?\s*\b(\d{1,3})\s*min(?:utes?)?\b/i);
          var phraseSec = cleaned.match(/(?:dans|reprise dans|attendre|in|wait|retry in)\s*\b(\d{1,3})\s*s(?:ec(?:ondes?)?)?\b/i);

          if (phraseHm) {
            var ph = parseInt(phraseHm[1], 10) || 0;
            var pm = parseInt(phraseHm[2] || '0', 10) || 0;
            if (ph <= 24 && pm < 60 && (ph > 0 || pm > 0)) {
              secs = ph * 3600 + pm * 60;
              durationSource = 'phrase';
              durationText = phraseHm[0].trim();
            }
          }
          if (secs <= 0 && phraseMin) {
            var pMins = parseInt(phraseMin[1], 10) || 0;
            if (pMins > 0 && pMins <= 180) {
              secs = pMins * 60;
              durationSource = 'phrase';
              durationText = phraseMin[0].trim();
            }
          }
          if (secs <= 0 && phraseSec) {
            var pSecs = parseInt(phraseSec[1], 10) || 0;
            if (pSecs > 0 && pSecs <= 300) {
              secs = pSecs;
              durationSource = 'phrase';
              durationText = phraseSec[0].trim();
            }
          }
        }

        return { secs: secs, durationSource: durationSource, durationText: durationText };
      }

      // Extract a single-platform row inside a shared multi-platform pause card
      // (e.g., Instagram "14 min" + YouTube "7 h 50 min" inside "Une pause pour protéger vos comptes").
      function extractPlatformRowFromMultiCard(container, containerText, platform) {
        if (!container || !container.querySelectorAll || !platform) return null;
        var rows = container.querySelectorAll('div, li, section, article');
        var bestWithDuration = null;
        var bestWithLimit = null;
        var platformQuickRe = platform === 'tiktok' ? /tik\s*tok/i : /instagram|\big\b/i;
        for (var ri = 0; ri < rows.length; ri++) {
          var rowEl = rows[ri];
          var rawTxt = fastText(rowEl);
          var rLen = rawTxt.length;
          if (rLen < 12 || rLen >= containerText.length || rLen > 260) continue;
          // Fast pre-filter BEFORE expensive vis()/getComputedStyle()/collectElementMarkers()
          if (!platformQuickRe.test(rawTxt) && !rowLimitHintRe.test(rawTxt) && !/\d/.test(rawTxt)) continue;
          if (!vis(rowEl) || isInsidePlatformTabStrip(rowEl)) continue;
          var rFlags = platformFlagsForElement(rowEl);
          if (!matchesOnlyPlatform(rFlags, platform)) continue;

          var durInfo = extractDurationFromCard(rowEl, rFlags.text);
          var hasLimitText = headlineRe.test(rFlags.text) || rowLimitHintRe.test(rFlags.text);
          if (durInfo.secs > 0) {
            if (!bestWithDuration || rLen < bestWithDuration.len) {
              bestWithDuration = { el: rowEl, len: rLen, flags: rFlags, dur: durInfo };
            }
          } else if (hasLimitText) {
            if (!bestWithLimit || rLen < bestWithLimit.len) {
              bestWithLimit = { el: rowEl, len: rLen, flags: rFlags, dur: durInfo };
            }
          }
        }
        return bestWithDuration || bestWithLimit;
      }

      // Fast exit when the whole page body doesn't even contain a pause/limit headline!
      if (!headlineRe.test(bodyTextNow)) return null;

      var nodes = document.querySelectorAll('div, section, article, aside, p, span, h2, h3, h4');
      var candidates = [];
      for (var p = 0; p < nodes.length; p++) {
        var el = nodes[p];
        var txt = fastText(el);
        if (txt.length < 18 || txt.length > 780) continue;
        if (!headlineRe.test(txt)) continue;
        if (!vis(el)) continue;
        if (isInsidePlatformTabStrip(el)) continue;
        candidates.push({ el: el, len: txt.length });
      }
      if (candidates.length === 0) return null;
      candidates.sort(function (a, b) { return a.len - b.len; });

      var seenCards = [];

      for (var ci = 0; ci < candidates.length; ci++) {
        var card = candidates[ci].el;
        var baseFlags = platformFlagsForElement(card);
        for (var d = 0; d < 5 && card && card.parentElement; d++) {
          var par = card.parentElement;
          if (!par || par === document.body || par === document.documentElement) break;
          var ptRaw = fastText(par);
          if (ptRaw.length > 780 || stopExpandRe.test(ptRaw) || multiNetworkHeaderRe.test(ptRaw)) break;
          var parFlags = platformFlagsForElement(par);
          // Stop climbing before crossing from a single-platform row into a shared multi-platform pause card
          var baseCount = countDistinctPlatforms(baseFlags);
          var parCount = countDistinctPlatforms(parFlags);
          if (baseCount >= 1 && parCount > baseCount) break;
          card = par;
          baseFlags = parFlags;
        }
        if (seenCards.indexOf(card) >= 0) continue;
        seenCards.push(card);

        var cardText = fastText(card);
        var cardMarkers = collectElementMarkers(card);
        var hasIg = isInstagramText(cardText) || instagramIconRe.test(cardMarkers) || hasInstagramGradientIcon(card);
        var hasTt = isTikTokText(cardText) || tiktokIconRe.test(cardMarkers);
        var hasOther = isOtherPlatformText(cardText) || nonIgNonTtIconRe.test(cardMarkers) || nonIgNonTtIconRe.test(cardText);

        // If this card bundles multiple platforms (e.g. Instagram + YouTube),
        // isolate strictly the row belonging to wantedPlatform instead of discarding the whole card.
        var totalPlatforms = (hasIg ? 1 : 0) + (hasTt ? 1 : 0) + (hasOther ? 1 : 0);
        if (totalPlatforms > 1 && wantedPlatform) {
          var isolated = extractPlatformRowFromMultiCard(card, cardText, wantedPlatform);
          if (isolated) {
            card = isolated.el;
            cardText = isolated.flags.text;
            cardMarkers = isolated.flags.markers;
            hasIg = isolated.flags.ig;
            hasTt = isolated.flags.tt;
            hasOther = isolated.flags.other;
          }
        }

        // HARD FILTER 1: Any mention/icon of X/Twitter/YouTube/VK/etc. disqualifies this pause card.
        if (hasOther) continue;

        // Inspect short ancestor wrappers if icon/label sits just outside the inner alert box
        var anc = card.parentElement;
        var blockedByAncestor = false;
        for (var ad = 0; ad < 3 && anc && anc !== document.body && anc !== document.documentElement; ad++) {
          var ancTxt = (anc.innerText || '').replace(/\s+/g, ' ').trim();
          if (ancTxt.length > 780 || multiNetworkHeaderRe.test(ancTxt) || stopExpandRe.test(ancTxt)) break;
          var ancMarkers = collectElementMarkers(anc);
          var ancOther = isOtherPlatformText(ancTxt) || nonIgNonTtIconRe.test(ancMarkers) || nonIgNonTtIconRe.test(ancTxt);
          var ancIg = isInstagramText(ancTxt) || instagramIconRe.test(ancMarkers) || hasInstagramGradientIcon(anc);
          var ancTt = isTikTokText(ancTxt) || tiktokIconRe.test(ancMarkers);
          if (ancOther && !hasIg && !hasTt) {
            blockedByAncestor = true;
            break;
          }
          if (!hasIg && !hasTt && !ancOther) {
            if (ancIg) hasIg = true;
            if (ancTt) hasTt = true;
          }
          anc = anc.parentElement;
        }
        if (blockedByAncestor) continue;

        var bannerPlatform = (hasIg && !hasTt) ? 'instagram' : (hasTt && !hasIg) ? 'tiktok' : '';
        if (!bannerPlatform) continue;
        if (wantedPlatform && bannerPlatform !== wantedPlatform) continue;

        var parsedDur = extractDurationFromCard(card, cardText);
        var secs = parsedDur.secs;
        var durationSource = parsedDur.durationSource;
        var durationText = parsedDur.durationText;

        if (secs <= 0) {
          secs = 120;
          durationSource = 'fallback';
          durationText = '2 min (defaut)';
        }

        var hasFollow = /Abonnements?|Follow/i.test(cardText);
        var hasLike = /J['’]aime|Like/i.test(cardText);
        var scope = (hasFollow && !hasLike) ? 'follow' : (hasLike && !hasFollow) ? 'like' : 'all';

        return {
          pauseSeconds: secs,
          scope: scope,
          platform: bannerPlatform,
          durationSource: durationSource,
          durationText: durationText,
          hint: cardText.slice(0, 140)
        };
      }

      return null;
    }

    var prPause = detectPrPauseBanner(targetPlatform);
    var otherPlatformName = targetPlatform === 'tiktok' ? 'instagram' : 'tiktok';
    var shouldScanOtherPause = (otherPlatformName === 'instagram') || !!window.__pbTikTokConnected;
    var otherPlatformPause = shouldScanOtherPause ? detectPrPauseBanner(otherPlatformName) : null;
    if (prPause) {
      if (prPause.scope === 'all' || (prPause.scope === 'follow' && !allowLike) || (prPause.scope === 'like' && !allowFollow)) {
        return JSON.stringify({
          r: 'pr_pause',
          pauseSeconds: prPause.pauseSeconds,
          scope: prPause.scope,
          platform: prPause.platform,
          durationSource: prPause.durationSource,
          durationText: prPause.durationText,
          hint: prPause.hint
        });
      }
      if (prPause.scope === 'follow') allowFollow = false;
      if (prPause.scope === 'like') allowLike = false;
    }

    // Toujours revenir en haut lors d'un nouveau cycle de scan pour ne jamais rater une nouvelle tache.
    if (!window.__pbScroll && window.scrollY > 40) {
      window.scrollTo(0, 0);
    }

    // Trier par les mieux payees (une fois par chargement, sans jamais boucler sur "Sort by" / "Top reward").
    if (!window.__pbSorted) {
      var bestSortRe = /^(?:Les mieux pay[ée]es|Mieux pay[ée]es?|Highest paying|Top reward|Best reward|Top paying|Most rewarding)\b/i;
      var alreadySortedRe = /mieux pay|highest|top reward|best reward|top pay|most reward/i;
      var tri = null;
      var bestSort = null;
      var openSortSheet = null;

      var dialogs = document.querySelectorAll('[role="dialog"], [aria-modal="true"], .modal.show');
      for (var di = 0; di < dialogs.length; di++) {
        if (!vis(dialogs[di])) continue;
        var dTxt = (dialogs[di].innerText || '').replace(/\s+/g, ' ').trim();
        if (/^(?:Sort by|Trier par|Tri\b)/i.test(dTxt)) {
          openSortSheet = dialogs[di];
          break;
        }
      }

      if (openSortSheet) {
        var sheetItems = openSortSheet.querySelectorAll('button, a, [role="button"], [role="option"], [role="menuitem"], li, div');
        var sheetBest = null;
        var sheetClose = null;
        for (var si = 0; si < sheetItems.length; si++) {
          var item = sheetItems[si];
          if (!vis(item)) continue;
          var itemTxt = label(item);
          if (!sheetBest && itemTxt.length <= 40 && bestSortRe.test(itemTxt)) {
            sheetBest = item;
          }
          if (!sheetClose && (/^(?:Fermer|Close|[×✕✖])$/i.test(itemTxt) || /close|fermer/i.test((item.getAttribute && item.getAttribute('aria-label')) || ''))) {
            sheetClose = item;
          }
        }
        if (sheetBest) {
          scrollAndClick(sheetBest);
        } else if (sheetClose) {
          scrollAndClick(sheetClose);
        }
        window.__pbSorted = 1;
        return JSON.stringify({ r: 'scrolled' });
      }

      var opts = els();
      for (var s = 0; s < opts.length; s++) {
        if (!vis(opts[s])) continue;
        var st = label(opts[s]);
        // Ne jamais confondre le titre de la modale "Sort by" avec le bouton d'ouverture du tri.
        if (!tri && /^(?:Tri|Sort)\b/i.test(st) && !/^(?:Sort by|Trier par)\b/i.test(st)) {
          tri = opts[s];
        }
        if (!bestSort && st.length <= 40 && bestSortRe.test(st)) {
          bestSort = opts[s];
        }
      }
      window.__pbSortAttempts = (window.__pbSortAttempts || 0) + 1;
      if (bestSort && (!tri || bestSort !== tri)) {
        scrollAndClick(bestSort);
        window.__pbSorted = 1;
        return JSON.stringify({ r: 'scrolled' });
      }
      if (tri && !alreadySortedRe.test(label(tri)) && window.__pbSortAttempts <= 2) {
        scrollAndClick(tri);
        return JSON.stringify({ r: 'scrolled' });
      }
      window.__pbSorted = 1;
    }

    var reFollow = targetPlatform === 'tiktok'
      ? /(?:Abonnements?|S['’]abonner|Suivre|Follow)(?:\s+(?:(?:[àa]\s+(?:un|une)\s+(?:compte|cha[îi]ne|profil)\s+)?(?:(?:sur|on|[·\-–:])\s*)?)?)?\s*Tik\s*Tok|Tik\s*Tok\s*[-–·:]?\s*(?:Abonnements?|S['’]abonner|Suivre|Follow)/i
      : /(?:Abonnements?|S['’]abonner|Suivre|Follow)(?:\s+(?:(?:[àa]\s+(?:un|une)\s+(?:compte|profil)\s+)?(?:(?:sur|on|[·\-–:])\s*)?)?)?\s*Instagram|Instagram\s*[-–·:]?\s*(?:Abonnements?|S['’]abonner|Suivre|Follow)/i;
    var reLike = targetPlatform === 'tiktok'
      ? /(?:J['’]aime|Aimer|Like)(?:\s+(?:(?:une\s+vid[ée]o\s+)?(?:(?:sur|on|[·\-–:])\s*)?)?)?\s*Tik\s*Tok|Tik\s*Tok\s*[-–·:]?\s*(?:J['’]aime|Aimer|Like)/i
      : /(?:J['’]aime|Aimer|Like)(?:\s+(?:(?:une\s+publication\s+)?(?:(?:sur|on|[·\-–:])\s*)?)?)?\s*Instagram|Instagram\s*[-–·:]?\s*(?:J['’]aime|Aimer|Like)/i;
    var genericTaskBtnRe = /^(?:Commencer|D[ée]marrer|Ouvrir|Voir|Faire|Start|Open|View|Go)$/i;
    var otherTaskQuickRe = targetPlatform === 'tiktok' ? /instagram/i : /tik\s*tok/i;

    var list = Array.prototype.slice.call(els());
    // Also support SPA task cards rendered as clickable divs/list items with no role="button"
    var extraCards = document.querySelectorAll('[data-task-id], div.cursor-pointer, li.cursor-pointer, div[onclick]');
    for (var ei = 0; ei < extraCards.length; ei++) {
      var ex = extraCards[ei];
      var exTxt = fastText(ex);
      if (exTxt.length >= 12 && exTxt.length <= 220 && (reFollow.test(exTxt) || reLike.test(exTxt))) {
        list.push(ex);
      }
    }

    var newFollow = null;
    var newLike = null;
    var oldFollow = null;
    var oldLike = null;
    var otherTargetVisibleCount = 0;
    var otherTargetName = targetPlatform === 'tiktok' ? 'instagram' : 'tiktok';
    var seenCardEls = [];
    var pageTaskSnippets = [];

    for (var i = 0; i < list.length; i++) {
      var b = list[i];
      var t = label(b);
      if (t.length < 2 || t.length > 220) {
        continue;
      }
      var directFollow = reFollow.test(t);
      var directLike = reLike.test(t) && !directFollow;
      var maybeGenericCardBtn = !directFollow && !directLike && genericTaskBtnRe.test(t);
      var maybeOtherTask = !directFollow && !directLike && otherTaskQuickRe.test(t) && !!window.__pbTikTokConnected;
      // Fast pre-filter: skip header/nav/footer/pagination buttons BEFORE expensive vis()/findTaskCard()/getComputedStyle()
      if (!directFollow && !directLike && !maybeGenericCardBtn && !maybeOtherTask) {
        continue;
      }
      if (!vis(b) || isDisabledBtn(b)) {
        continue;
      }

      var cardCheck = findTaskCard(b);
      if (!cardCheck) continue;
      if (maybeOtherTask) {
        var otherPlat = detectCardPlatform(cardCheck, b);
        if (otherPlat === otherTargetName) otherTargetVisibleCount++;
        continue;
      }

      var cardText = fastText(cardCheck);
      var isFollow = directFollow;
      var isLike = directLike;
      if (maybeGenericCardBtn) {
        isFollow = reFollow.test(cardText);
        isLike = reLike.test(cardText) && !isFollow;
        if (!isFollow && !isLike) continue;
      }
      // Deduplicate nested clickable elements inside the same task card
      if (seenCardEls.indexOf(cardCheck) >= 0) continue;

      // Une ligne d'historique n'est pas une tache disponible (FR + EN).
      if (/il y a \d+\s*(min|h|heure|jour|sec)|ago\b/i.test(t) || /\b(Pay[ée]e?s?|Rejet[ée]e?s?|Approuv[ée]e?s?|Paid|Rejected|Approved|On review|In review|Pending|Completed)\b/i.test(t)) {
        continue;
      }
      if ((isFollow && !allowFollow) || (isLike && !allowLike)) {
        continue;
      }

      var cardPlatform = detectCardPlatform(cardCheck, b);
      if (cardPlatform === otherTargetName) {
        otherTargetVisibleCount++;
      }
      if (cardPlatform !== targetPlatform || screenshotTaskRe.test(cardText) || lockedHighRewardRe.test(cardText)) {
        continue;
      }
      seenCardEls.push(cardCheck);
      if (pageTaskSnippets.length < 5) {
        pageTaskSnippets.push(cardText.slice(0, 48));
      }

      var priceMatch = cardText.match(/\$\s*(\d+[.,]\d+)/);
      var priceStr = priceMatch ? ('$' + priceMatch[1]) : '';
      var linkEl = cardCheck.querySelector ? cardCheck.querySelector('a[href]') : null;
      var taskHref = linkEl ? (linkEl.getAttribute('href') || linkEl.href || '') : '';
      var dataId = (b.getAttribute && (b.getAttribute('data-id') || b.getAttribute('data-task-id') || b.id))
        || (cardCheck.getAttribute ? (cardCheck.getAttribute('data-id') || cardCheck.getAttribute('data-task-id') || cardCheck.id || '') : '');
      var cachedTask = (dataId && window.__pbPrTaskCache) ? window.__pbPrTaskCache[String(dataId)] : null;
      var rewardNum = priceMatch ? (parseFloat(priceMatch[1].replace(',', '.')) || 0) : (cachedTask ? Number(cachedTask.reward || 0) : 0);
      var igMatch = cardText.match(/@[A-Za-z0-9_.]+/);
      var igHandle = igMatch ? igMatch[0] : '';
      var hasStrongId = !!(dataId || igHandle || taskHref);
      // Include slot index when PR.SOCIAL omits @handle/data-id/href so distinct $0.001 cards never collide!
      var uniqueKey = hasStrongId
        ? [dataId, isFollow ? 'F' : 'L', igHandle, priceStr, taskHref.slice(0, 80), cardText.slice(0, 60)].join('|')
        : ['slot' + i, isFollow ? 'F' : 'L', priceStr, cardText.slice(0, 60)].join('|');

      if ((b.getAttribute && b.getAttribute('data-pb-tried'))
        || (dataId && window.__pbTried[String(dataId)])
        || (hasStrongId && window.__pbTried[uniqueKey])) {
        continue;
      }

      var isBrandNew = !window.__pbKnownTasks[uniqueKey];
      window.__pbKnownTasks[uniqueKey] = 1;

      var candLabel = (directFollow || directLike) ? t : cardText.slice(0, 140);
      var cand = { el: b, key: uniqueKey, dataId: dataId, hasStrongId: hasStrongId, reward: rewardNum, label: candLabel, kind: isFollow ? 'follow' : 'like' };
      if (isBrandNew) {
        if (isFollow && (!newFollow || cand.reward > newFollow.reward)) newFollow = cand;
        else if (isLike && (!newLike || cand.reward > newLike.reward)) newLike = cand;
      } else {
        if (isFollow && (!oldFollow || cand.reward > oldFollow.reward)) oldFollow = cand;
        else if (isLike && (!oldLike || cand.reward > oldLike.reward)) oldLike = cand;
      }
    }

    // Priorite absolue aux nouvelles taches les mieux payees (Follow puis Like).
    var chosen = newFollow || newLike || oldFollow || oldLike;
    if (chosen) {
      if (chosen.hasStrongId) window.__pbTried[chosen.key] = 1;
      if (chosen.dataId) window.__pbTried[String(chosen.dataId)] = 1;
      if (chosen.el.setAttribute) chosen.el.setAttribute('data-pb-tried', '1');
      window.__pbLastPageSig = '';
      window.__pbNextClicks = 0;
      scrollAndClick(chosen.el);
      return JSON.stringify({
        r: 'clicked',
        platform: targetPlatform,
        t: chosen.label.slice(0, 140),
        k: chosen.kind,
        key: chosen.key,
        reward: chosen.reward,
        isNew: !!(newFollow || newLike)
      });
    }

    // Page suivante de taches (FR + EN) — ignorer strictement les boutons desactives ou bloques sur la meme page!
    var nextRe = /^(?:T[âa]ches?|Page)\s+suivante|^Next\s+(?:task|page)|^(?:Suivant|Next)$/i;
    var next = null;
    var allBtnsForNext = els();
    for (var ni2 = 0; ni2 < allBtnsForNext.length; ni2++) {
      var nEl = allBtnsForNext[ni2];
      var nLbl = label(nEl);
      if (nLbl.length > 36 || !nextRe.test(nLbl)) continue;
      if (!vis(nEl) || isDisabledBtn(nEl)) continue;
      next = nEl;
      break;
    }
    if (next) {
      var curPageSig = [location.href, pageTaskSnippets.join('~'), bodyTextNow.slice(0, 120), bodyTextNow.length].join('#');
      var prevClicks = window.__pbNextClicks || 0;
      // Stop pagination if clicking Next didn't change the page OR we already hit the safe page cap
      if ((window.__pbLastPageSig && window.__pbLastPageSig === curPageSig) || prevClicks >= 4) {
        window.__pbLastPageSig = '';
        window.__pbNextClicks = 0;
      } else {
        window.__pbLastPageSig = curPageSig;
        window.__pbNextClicks = prevClicks + 1;
        scrollAndClick(next);
        return JSON.stringify({ r: 'next', pageClicks: window.__pbNextClicks });
      }
    }

    // Defilement rapide (max 3 sauts, fenetre ou conteneur interne) puis retour immediat en haut pour actualiser s'il n'y a rien (FR + EN).
    if (!/Aucune t[âa]che(?! en cours)|Pas de t[âa]che|Tout est fait|Revenez plus tard|No tasks?(?: available)?|All done|Nothing here|Come back later|Check back later/i.test(bodyTextNow)) {
      window.__pbScroll = (window.__pbScroll || 0) + 1;
      if (window.__pbScroll <= 3) {
        var didInnerScroll = false;
        var scrollers = document.querySelectorAll('main, section, div');
        for (var scIdx = 0; scIdx < scrollers.length; scIdx++) {
          var sEl = scrollers[scIdx];
          if (sEl.scrollHeight > sEl.clientHeight + 80 && sEl.clientHeight > 220 && vis(sEl)) {
            var prevTop = sEl.scrollTop;
            sEl.scrollTop = sEl.scrollTop + Math.round(sEl.clientHeight * 0.85);
            if (sEl.scrollTop > prevTop + 5) {
              didInnerScroll = true;
              break;
            }
          }
        }
        if (!didInnerScroll) {
          var prevY = window.scrollY;
          window.scrollBy(0, Math.round((window.innerHeight || 800) * 0.85));
          if (window.scrollY <= prevY + 5 && window.__pbScroll >= 2) {
            window.__pbScroll = 4; // Already at bottom -> trigger refresh right away!
          }
        }
        if (window.__pbScroll <= 3) {
          return JSON.stringify({ r: 'scrolled' });
        }
      }
    }

    if (prPause) {
      return JSON.stringify({
        r: 'pr_pause',
        pauseSeconds: prPause.pauseSeconds,
        scope: prPause.scope,
        platform: prPause.platform,
        durationSource: prPause.durationSource,
        durationText: prPause.durationText,
        hint: prPause.hint
      });
    }

    window.scrollTo(0, 0);
    return JSON.stringify({
      r: 'none',
      platform: targetPlatform,
      otherAvailable: otherTargetVisibleCount,
      otherPaused: !!otherPlatformPause,
      otherContinuePlatform: otherContinuePlatform || '',
      rows: document.querySelectorAll('button, a, [role="button"]').length,
      scrolled: window.__pbScroll || 0,
      allowFollow: allowFollow,
      allowLike: allowLike,
      text: bodyTextNow.slice(0, 200)
    });
  } catch (err) {
    return JSON.stringify({ r: 'error', msg: String(err) });
  }
})()
