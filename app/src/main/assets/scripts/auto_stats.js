(function () {
  var text = (document.body ? document.body.innerText : '').replace(/\s+/g, ' ').trim();
  var out = { r: 'none' };

  // 1. Live header balance pill (e.g. "Tâches $0.30" before task reward prices like "$0.0057")
  var balMatch = text.match(/(?:T[âa]ches|Tasks)\s*\$\s*(\d+(?:[.,]\d{1,2}))(?![\d])/i);
  if (balMatch) {
    var bVal = parseFloat(String(balMatch[1]).replace(',', '.'));
    if (isFinite(bVal)) out.balance = bVal;
  } else {
    var headerBtns = document.querySelectorAll('header *, nav *, [role="banner"] *, a, button, span, div');
    for (var i = 0; i < headerBtns.length && i < 120; i++) {
      var el = headerBtns[i];
      var rect = el.getBoundingClientRect();
      if (rect.top >= 0 && rect.top <= 160 && rect.width > 12 && rect.height > 10) {
        var lbl = (el.innerText || '').replace(/\s+/g, ' ').trim();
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

  // 2. "En vérification" (strict isolated integer so surrounding prices/dates never merge)
  var v = text.match(/(?:^|[^\d.,])(\d{1,5})\s*(?:t[âa]ches?\s*)?En v[ée]rification\b/i)
    || text.match(/\bEn v[ée]rification\s*[:·•\-()]?\s*(\d{1,5})(?=[^\d.,]|$)/i);
  if (v) {
    var vNum = parseInt(v[1], 10);
    if (isFinite(vNum)) out.verifying = vNum;
  }

  // 3. "Rejetée" / "Rejetées" (strict isolated integer)
  var rj = text.match(/(?:^|[^\d.,])(\d{1,5})\s*(?:t[âa]ches?\s*)?Rejet[ée]e?s?\b/i)
    || text.match(/\bRejet[ée]e?s?\s*[:·•\-()]?\s*(\d{1,5})(?=[^\d.,]|$)/i);
  if (rj) {
    var rjNum = parseInt(rj[1], 10);
    if (isFinite(rjNum)) out.rejected = rjNum;
  }

  // 4. "AUJOURD'HUI $X.XX Y" — require whitespace/separator between gain and task count so "$0.30" never splits into "0.3" + "0"
  var tFull = text.match(/AUJOURD.{0,3}HUI\s*\$\s*(\d+(?:[.,]\d+)?)(?:\s+|[^\d.,$]+\s*)(\d{1,5})(?=[^\d.,]|$)/i);
  if (tFull) {
    var gFull = parseFloat(String(tFull[1]).replace(',', '.'));
    var cFull = parseInt(tFull[2], 10);
    if (isFinite(gFull)) out.gain = gFull;
    if (isFinite(cFull)) out.count = cFull;
  } else {
    var tGainOnly = text.match(/AUJOURD.{0,3}HUI\s*\$\s*(\d+(?:[.,]\d+)?)/i);
    if (tGainOnly) {
      var gOnly = parseFloat(String(tGainOnly[1]).replace(',', '.'));
      if (isFinite(gOnly)) out.gain = gOnly;
    }
  }

  // 5. "DEPUIS LE DÉBUT $X.XX" (total paid/earned)
  var paid = text.match(/DEPUIS LE D[ÉE]BUT\s*\$\s*(\d+(?:[.,]\d+)?)/i)
    || text.match(/\bPay[ée]e?s?\s*[:·]?\s*\$\s*(\d+(?:[.,]\d+)?)/i);
  if (paid) {
    var pVal = parseFloat(String(paid[1]).replace(',', '.'));
    if (isFinite(pVal)) out.paid_total = pVal;
  }

  if (
    out.balance !== undefined ||
    out.verifying !== undefined ||
    out.count !== undefined ||
    out.gain !== undefined ||
    out.rejected !== undefined ||
    out.paid_total !== undefined
  ) {
    out.r = 'ok';
  }

  return JSON.stringify(out);
})()
