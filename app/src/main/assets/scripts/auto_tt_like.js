// PR SRY · TikTok Like (FR + EN)
// Retourne un objet JSON { ok, status, detail, buttonLabel, cx, cy, vw, vh }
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
      if (r.width < 16 || r.height < 16) return false;
      var s = window.getComputedStyle(el);
      if (s.display === "none" || s.visibility === "hidden" || parseFloat(s.opacity || "1") < 0.05) return false;
      return true;
    }

    function out(ok, status, detail, extra) {
      var payload = Object.assign({ ok: ok, status: status, detail: detail, url: href }, extra || {});
      try {
        if (window.AndroidBridge && typeof window.AndroidBridge.log === "function") {
          window.AndroidBridge.log(ok ? "INFO" : "WARN", "TT_LIKE", status + ": " + detail);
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

    // 1. Détection Captcha / Puzzle TikTok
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

    // 2. Détection connexion requise
    if (/\/login\b|\/signup\b/i.test(href)) {
      return out(false, "LOGIN_REQUIRED", "Session TikTok non connectée.");
    }

    // 3. Détection limitation / anti-spam
    if (
      /too many requests|tapping too fast|vous aimez trop rapidement|action bloquée|temporarily unavailable|try again later|essayez plus tard|rate limit/i.test(lowerText)
    ) {
      return out(false, "RATE_LIMIT", "Limite temporaire TikTok détectée — pause recommandée.");
    }

    // 4. Détection vidéo indisponible / supprimée
    if (
      /video currently unavailable|vidéo actuellement indisponible|this video is private|cette vidéo est privée|couldn't find this video|vidéo introuvable/i.test(lowerText)
    ) {
      return out(false, "UNAVAILABLE", "Vidéo TikTok indisponible ou privée.");
    }

    // 5. Rechercher le bouton J'aime / Like officiel
    var selectors = [
      '[data-e2e="like-icon"]',
      '[data-e2e="browse-like-icon"]',
      '[data-e2e="video-like-icon"]',
      '[data-e2e="like-button"]',
      'button[aria-label*="like video" i]',
      'button[aria-label*="j\'aime" i]',
      'button[aria-label*="aimer la vidéo" i]',
      'button[aria-label*="aimé" i]',
      '[role="button"][aria-label*="like" i]',
      '[role="button"][aria-label*="aime" i]'
    ];

    var target = null;
    for (var s = 0; s < selectors.length && !target; s++) {
      var list = document.querySelectorAll(selectors[s]);
      for (var i = 0; i < list.length; i++) {
        var el = list[i];
        var clickable = el.closest('button, [role="button"]') || el;
        if (!vis(clickable)) continue;
        // Exclure les boutons Dislike / Commentaire / Partage / Favori / Repost
        var ariaRaw = String(clickable.getAttribute("aria-label") || el.getAttribute("aria-label") || "").toLowerCase();
        if (/dislike|unlike comment|comment|share|partag|favor|bookmark|enregistr|repost/i.test(ariaRaw)) continue;
        target = { el: clickable, rawNode: el, aria: ariaRaw };
        break;
      }
    }

    if (!target) {
      return out(false, "BUTTON_NOT_FOUND", "Bouton J'aime/Like introuvable sur cette vidéo TikTok.");
    }

    // Vérifier si la vidéo est déjà aimée (aria-pressed ou couleur rouge/rose TikTok)
    var pressed =
      target.el.getAttribute("aria-pressed") === "true" ||
      target.rawNode.getAttribute("aria-pressed") === "true";
    var unlikeLabel = /unlike|retirer le j'aime|ne plus aimer|liked|\baim[eé]\b/i.test(target.aria);

    var svg = target.el.querySelector("svg") || target.rawNode.querySelector("svg");
    var isRedHeart = false;
    if (svg) {
      var fill = String(svg.getAttribute("fill") || window.getComputedStyle(svg).fill || "").toLowerCase();
      var color = String(window.getComputedStyle(svg).color || "").toLowerCase();
      if (
        fill.indexOf("254, 44, 85") !== -1 ||
        fill.indexOf("#fe2c55") !== -1 ||
        color.indexOf("254, 44, 85") !== -1 ||
        color.indexOf("#fe2c55") !== -1 ||
        fill.indexOf("255, 59, 92") !== -1 ||
        fill.indexOf("255, 44, 85") !== -1 ||
        color.indexOf("255, 59, 92") !== -1
      ) {
        isRedHeart = true;
      }
    }

    if (pressed || unlikeLabel || isRedHeart) {
      return out(true, "ALREADY_LIKED", "Vidéo TikTok déjà aimée.", {
        buttonLabel: target.aria || "like-icon"
      });
    }

    if (checkOnly) {
      return out(false, "NOT_YET", "Vidéo pas encore aimée.", {
        buttonLabel: target.aria || "like-icon"
      });
    }

    target.el.scrollIntoView({ behavior: "auto", block: "center" });
    var coords = boxCoords(target.el);
    if (locateOnly) {
      return out(true, "LOCATED", "Bouton J'aime localisé.", Object.assign({
        buttonLabel: target.aria || "like-icon"
      }, coords));
    }
    try {
      target.el.dispatchEvent(new PointerEvent("pointerdown", { bubbles: true, cancelable: true, clientX: coords.cx, clientY: coords.cy }));
      target.el.dispatchEvent(new PointerEvent("pointerup", { bubbles: true, cancelable: true, clientX: coords.cx, clientY: coords.cy }));
    } catch (_) {}
    try {
      target.el.dispatchEvent(new MouseEvent("mousedown", { bubbles: true, cancelable: true, clientX: coords.cx, clientY: coords.cy }));
      target.el.dispatchEvent(new MouseEvent("mouseup", { bubbles: true, cancelable: true, clientX: coords.cx, clientY: coords.cy }));
    } catch (_) {}
    target.el.click();

    return out(true, "CLICKED", "Clic effectué sur le bouton J'aime TikTok.", Object.assign({
      buttonLabel: target.aria || "like-icon"
    }, coords));
  } catch (e) {
    return JSON.stringify({ ok: false, status: "ERROR", detail: String((e && e.message) || e) });
  }
})();
