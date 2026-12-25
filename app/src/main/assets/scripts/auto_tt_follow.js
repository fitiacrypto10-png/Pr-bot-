// PR SRY · TikTok Follow (FR + EN)
// Retourne un objet JSON { ok, status, detail, targetHandle, buttonText, cx, cy, vw, vh }
(function () {
  try {
    var href = String(location.href || "");
    var bodyText = String((document.body && document.body.innerText) || "").replace(/\s+/g, " ").trim();
    var lowerText = bodyText.toLowerCase();
    var locateOnly = !!window.__pbLocateOnly;
    var checkOnly = !!window.__pbCheckOnly;

    function vis(el) {
      if (!el || !el.getBoundingClientRect) return false;
      var r = el.getBoundingClientRect();
      if (r.width < 18 || r.height < 16) return false;
      var s = window.getComputedStyle(el);
      if (s.display === "none" || s.visibility === "hidden" || parseFloat(s.opacity || "1") < 0.05) return false;
      return true;
    }

    function out(ok, status, detail, extra) {
      var payload = Object.assign({ ok: ok, status: status, detail: detail, url: href }, extra || {});
      try {
        if (window.AndroidBridge && typeof window.AndroidBridge.log === "function") {
          window.AndroidBridge.log(ok ? "INFO" : "WARN", "TT_FOLLOW", status + ": " + detail);
        }
      } catch (_) {}
      return JSON.stringify(payload);
    }

    function boxCoords(el) {
      var r = el.getBoundingClientRect();
      return {
        cx: r.left + r.width / 2,
        cy: r.top + r.height / 2,
        vw: window.innerWidth || document.documentElement.clientWidth || 0,
        vh: window.innerHeight || document.documentElement.clientHeight || 0
      };
    }

    // 1. Détection Captcha / Puzzle TikTok (priorité absolue : pause humaine)
    var captchaNodes = document.querySelectorAll(
      '#captcha-verify-image, .captcha-verify-container, [id*="captcha" i], [class*="captcha-verify" i], iframe[src*="captcha" i]'
    );
    var hasCaptchaEl = false;
    for (var ci = 0; ci < captchaNodes.length; ci++) {
      if (vis(captchaNodes[ci])) {
        hasCaptchaEl = true;
        break;
      }
    }
    if (
      hasCaptchaEl ||
      /verify to continue|slide the puzzle|drag the slider|fais glisser|faites glisser|résoudre le puzzle|vérifiez pour continuer|sécurité.*vérification/i.test(lowerText)
    ) {
      return out(false, "CAPTCHA", "Captcha ou puzzle TikTok détecté — résolution manuelle requise.");
    }

    // 2. Détection page de connexion / session expirée
    if (
      /\/login\b|\/signup\b/i.test(href) ||
      (/log in to tiktok|se connecter à tiktok|connectez-vous à tiktok/i.test(lowerText) && !document.querySelector('[data-e2e="user-title"], [data-e2e="follow-button"], [data-e2e="user-follow-btn"]'))
    ) {
      return out(false, "LOGIN_REQUIRED", "Session TikTok non connectée.");
    }

    // 3. Détection limitation / anti-spam
    if (
      /too many requests|you are following too fast|vous vous abonnez trop rapidement|action bloquée|temporarily unavailable|essayez plus tard|try again later|rate limit/i.test(lowerText)
    ) {
      return out(false, "RATE_LIMIT", "Limite temporaire TikTok détectée — pause recommandée.");
    }

    // 4. Détection compte introuvable / banni
    if (
      /couldn't find this account|account not found|compte introuvable|ce compte n'existe pas|page not available|page indisponible/i.test(lowerText)
    ) {
      return out(false, "UNAVAILABLE", "Compte TikTok introuvable ou supprimé.");
    }

    // Extraire le @handle depuis l'URL si présent
    var mHandle = href.match(/tiktok\.com\/@([A-Za-z0-9._-]+)/i);
    var targetHandle = mHandle ? "@" + mHandle[1] : "";

    // Attention : en FR "S'abonner" = Follow (pas encore suivi), "Abonné" / "Abonné(e)" / "Suivi" / "Amis" = Already following!
    var followingRe = /^(following|suivie?s?|abonn[eé](?:\(e\)|e)?s?|friends|amis|requested|demand[eé]|en attente|message|envoyer un message)$/i;
    var followRe = /^(follow|suivre|s'abonner|follow back|suivre en retour|s'abonner en retour)$/i;

    // 5. Chercher d'abord les boutons officiels data-e2e
    var candidates = [];
    var primaryNodes = document.querySelectorAll(
      '[data-e2e="follow-button"], [data-e2e="user-follow-btn"], button[data-e2e*="follow" i], [role="button"][data-e2e*="follow" i]'
    );
    for (var i = 0; i < primaryNodes.length; i++) {
      if (vis(primaryNodes[i])) candidates.push(primaryNodes[i]);
    }

    // Secours : tous les boutons visibles de la page
    if (candidates.length === 0) {
      var allButtons = document.querySelectorAll('button, [role="button"]');
      for (var j = 0; j < allButtons.length; j++) {
        var b = allButtons[j];
        if (!vis(b)) continue;
        var t = String(b.innerText || b.getAttribute("aria-label") || "").replace(/\s+/g, " ").trim();
        if (followRe.test(t) || followingRe.test(t)) {
          candidates.push(b);
        }
      }
    }

    var alreadyBtn = null;
    var followBtn = null;

    for (var k = 0; k < candidates.length; k++) {
      var el = candidates[k];
      var txt = String(el.innerText || "").replace(/\s+/g, " ").trim();
      var aria = String(el.getAttribute("aria-label") || "").replace(/\s+/g, " ").trim();
      var label = txt || aria;

      if (el.getAttribute("aria-pressed") === "true" || followingRe.test(txt) || (!followRe.test(txt) && /^(?:following|suivie?s?|abonn[eé](?:\(e\)|e)?s?|friends|amis|requested|demand[eé])$/i.test(aria))) {
        if (!alreadyBtn) alreadyBtn = { el: el, text: label };
        continue;
      }
      if (followRe.test(txt) || /^follow\b|^suivre\b|^s'abonner\b/i.test(aria)) {
        if (!followBtn) followBtn = { el: el, text: label };
      }
    }

    if (alreadyBtn) {
      return out(true, "ALREADY_FOLLOWING", "Compte déjà suivi (« " + alreadyBtn.text + " »).", {
        targetHandle: targetHandle,
        buttonText: alreadyBtn.text
      });
    }

    if (checkOnly) {
      return out(false, "NOT_YET", followBtn ? "Pas encore suivi." : "Bouton non trouvé.", {
        targetHandle: targetHandle
      });
    }

    if (followBtn) {
      followBtn.el.scrollIntoView({ behavior: "auto", block: "center" });
      var coords = boxCoords(followBtn.el);
      if (locateOnly) {
        return out(true, "LOCATED", "Bouton localisé (« " + followBtn.text + " »).", Object.assign({
          targetHandle: targetHandle,
          buttonText: followBtn.text
        }, coords));
      }
      try {
        followBtn.el.dispatchEvent(new PointerEvent("pointerdown", { bubbles: true, cancelable: true, clientX: coords.cx, clientY: coords.cy }));
        followBtn.el.dispatchEvent(new PointerEvent("pointerup", { bubbles: true, cancelable: true, clientX: coords.cx, clientY: coords.cy }));
      } catch (_) {}
      try {
        followBtn.el.dispatchEvent(new MouseEvent("mousedown", { bubbles: true, cancelable: true, clientX: coords.cx, clientY: coords.cy }));
        followBtn.el.dispatchEvent(new MouseEvent("mouseup", { bubbles: true, cancelable: true, clientX: coords.cx, clientY: coords.cy }));
      } catch (_) {}
      followBtn.el.click();

      return out(true, "CLICKED", "Clic effectué sur « " + followBtn.text + " ».", Object.assign({
        targetHandle: targetHandle,
        buttonText: followBtn.text
      }, coords));
    }

    return out(false, "BUTTON_NOT_FOUND", "Bouton Suivre/Follow introuvable sur cette page TikTok.", {
      targetHandle: targetHandle
    });
  } catch (e) {
    return JSON.stringify({ ok: false, status: "ERROR", detail: String((e && e.message) || e) });
  }
})();
