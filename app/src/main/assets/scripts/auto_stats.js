(function () {
  try {
    var isMyTasks = location.href.indexOf('/my-tasks') >= 0;
    var text = (document.body ? document.body.innerText : '').replace(/\s+/g, ' ').trim();
    var out = { r: 'none', source: isMyTasks ? 'my-tasks' : 'tasks' };

    // 1. Live header balance pill (e.g. "Tâches $0.30" before task reward prices like "$0.0057")
    var balMatch = text.match(/(?:T[âa]ches|Tasks|Solde|Balance)\s*\$\s*(\d+(?:[.,]\d{1,2}))(?![\d])/i);
    if (balMatch) {
      var bVal = parseFloat(String(balMatch[1]).replace(',', '.'));
      if (isFinite(bVal)) out.balance = bVal;
    } else {
      var headerBtns = document.querySelectorAll('header *, nav *, [role="banner"] *, a, button, span, div');
      for (var i = 0; i < headerBtns.length && i < 160; i++) {
        var el = headerBtns[i];
        if (el.children && el.children.length > 1) continue;
        var rect = el.getBoundingClientRect();
        if (rect.top >= 0 && rect.top <= 180 && rect.width > 12 && rect.height > 10) {
          var lbl = (el.innerText || '').replace(/\s+/g, ' ').trim();
          if (lbl.length > 16) continue;
          var pm = lbl.match(/^\$\s*(\d+(?:[.,]\d{1,2}))$/);
          if (pm) {
            var pv = parseFloat(String(pm[1]).replace(',', '.'));
            if (isFinite(pv)) {
              out.balance = pv;
              break;
            }
          }
        }
      }
    }

    // 2. "En vérification" / "In review" / "Pending"
    var v = text.match(/(?:^|[^\d.,])(\d{1,6})\s*(?:t[âa]ches?\s*|tasks?\s*)?(?:En v[ée]rification|In review|Pending)\b/i)
      || text.match(/\b(?:En v[ée]rification|In review|Pending)\s*[:·•\-()]?\s*(\d{1,6})(?=[^\d.,$]|$)/i);
    if (v) {
      var vNum = parseInt(v[1], 10);
      if (isFinite(vNum)) out.verifying = vNum;
    }

    // 3. "Rejetée(s)" / "Rejected"
    var rj = text.match(/(?:^|[^\d.,])(\d{1,6})\s*(?:t[âa]ches?\s*|tasks?\s*)?(?:Rejet[ée]e?s?|Rejected)\b/i)
      || text.match(/\b(?:Rejet[ée]e?s?|Rejected)\s*[:·•\-()]?\s*(\d{1,6})(?=[^\d.,$]|$)/i);
    if (rj) {
      var rjNum = parseInt(rj[1], 10);
      if (isFinite(rjNum)) out.rejected = rjNum;
    }

    // 4. "Validée(s)" / "Payée(s)" / "Approuvée(s)" / "Approved" / "Paid"
    var valM = text.match(/(?:^|[^\d.,$])(\d{1,6})\s*(?:t[âa]ches?\s*|tasks?\s*)?(?:Valid[ée]e?s?|Pay[ée]e?s?|Approuv[ée]e?s?|Approved|Paid)\b/i)
      || text.match(/\b(?:Valid[ée]e?s?|Pay[ée]e?s?|Approuv[ée]e?s?|Approved|Paid)\s*[:·•\-()]?\s*(\d{1,6})(?=[^\d.,$]|$)/i);
    if (valM) {
      var valNum = parseInt(valM[1], 10);
      if (isFinite(valNum)) out.validated = valNum;
    }

    // 5. Fallback on /my-tasks: count visible row status badges directly
    if (isMyTasks) {
      var badgeNodes = document.querySelectorAll('span, div, p, small, strong, b');
      var cVerif = 0;
      var cRej = 0;
      var cVal = 0;
      for (var b = 0; b < badgeNodes.length; b++) {
        var node = badgeNodes[b];
        if (node.children && node.children.length > 0) continue;
        var bt = (node.innerText || node.textContent || '').replace(/\s+/g, ' ').trim();
        if (!bt || bt.length > 26) continue;
        if (/^(?:En v[ée]rification|In review|Pending)$/i.test(bt)) cVerif++;
        else if (/^(?:Rejet[ée]e?s?|Rejected)$/i.test(bt)) cRej++;
        else if (/^(?:Pay[ée]e?s?|Valid[ée]e?s?|Approuv[ée]e?s?|Approved|Paid)$/i.test(bt)) cVal++;
      }
      if (out.verifying === undefined && cVerif > 0) out.verifying = cVerif;
      if (out.rejected === undefined && cRej > 0) out.rejected = cRej;
      if (out.validated === undefined && cVal > 0) out.validated = cVal;
    }

    // 6. "AUJOURD'HUI $X.XX Y" / "TODAY $X.XX Y"
    var tFull = text.match(/(?:AUJOURD.{0,3}HUI|TODAY)\s*\$\s*(\d+(?:[.,]\d+)?)(?:\s+|[^\d.,$]+\s*)(\d{1,6})(?=[^\d.,]|$)/i);
    if (tFull) {
      var gFull = parseFloat(String(tFull[1]).replace(',', '.'));
      var cFull = parseInt(tFull[2], 10);
      if (isFinite(gFull)) out.gain = gFull;
      if (isFinite(cFull)) out.count = cFull;
    } else {
      var tRev = text.match(/(?:AUJOURD.{0,3}HUI|TODAY)\s*(\d{1,6})\s*(?:t[âa]ches?|tasks?)?\s*\$\s*(\d+(?:[.,]\d+)?)/i);
      if (tRev) {
        var cRev = parseInt(tRev[1], 10);
        var gRev = parseFloat(String(tRev[2]).replace(',', '.'));
        if (isFinite(cRev)) out.count = cRev;
        if (isFinite(gRev)) out.gain = gRev;
      } else {
        var tGainOnly = text.match(/(?:AUJOURD.{0,3}HUI|TODAY)\s*\$\s*(\d+(?:[.,]\d+)?)/i);
        if (tGainOnly) {
          var gOnly = parseFloat(String(tGainOnly[1]).replace(',', '.'));
          if (isFinite(gOnly)) out.gain = gOnly;
        }
      }
    }
    if (out.count === undefined) {
      var allNodes = document.querySelectorAll('div, section, article, li, span, p');
      for (var ti = 0; ti < allNodes.length && ti < 500; ti++) {
        var nd = allNodes[ti];
        var nt = (nd.innerText || '').replace(/\s+/g, ' ').trim();
        if (nt.length > 0 && nt.length <= 70 && /^(?:AUJOURD.{0,3}HUI|TODAY)\b/i.test(nt)) {
          var stripped = nt.replace(/\$\s*\d+(?:[.,]\d+)?/g, ' ');
          var cm = stripped.match(/(?:^|[^\d.,])(\d{1,5})(?=[^\d.,]|$)/);
          if (cm) {
            var cDom = parseInt(cm[1], 10);
            if (isFinite(cDom)) {
              out.count = cDom;
              break;
            }
          }
        }
      }
    }

    // 7. "DEPUIS LE DÉBUT $X.XX" / "ALL TIME $X.XX"
    var paid = text.match(/(?:DEPUIS LE D[ÉE]BUT|ALL TIME)\s*\$\s*(\d+(?:[.,]\d+)?)/i)
      || text.match(/\b(?:Pay[ée]e?s?|Paid)\s*[:·]?\s*\$\s*(\d+(?:[.,]\d+)?)/i);
    if (paid) {
      var pVal = parseFloat(String(paid[1]).replace(',', '.'));
      if (isFinite(pVal)) out.paid_total = pVal;
    }

    if (out.validated === undefined && out.count !== undefined) {
      out.validated = out.count;
    }

    if (
      out.balance !== undefined ||
      out.verifying !== undefined ||
      out.count !== undefined ||
      out.validated !== undefined ||
      out.gain !== undefined ||
      out.rejected !== undefined ||
      out.paid_total !== undefined
    ) {
      out.r = 'ok';
    }

    return JSON.stringify(out);
  } catch (err) {
    return JSON.stringify({ r: 'none', err: String(err) });
  }
})()
