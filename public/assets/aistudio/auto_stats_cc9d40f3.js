(function () {
  var text = (document.body ? document.body.innerText : '').replace(/\s+/g, ' ');
  var out = { r: 'none' };

  var v = text.match(/(\d[\d\s.,]*)\s*En v[ée]rification/i);
  if (v) {
    out.verifying = parseInt(v[1].replace(/[^\d]/g, ''), 10) || 0;
  }

  var rj = text.match(/(\d[\d\s.,]*)\s*Rejet[ée]e/i);
  if (rj) {
    out.rejected = parseInt(rj[1].replace(/[^\d]/g, ''), 10) || 0;
  }

  var t = text.match(/AUJOURD.{0,3}HUI\s*\$?\s*(\d+(?:[.,]\d+)?)\s*(\d+)/i);
  if (t) {
    out.gain = parseFloat(String(t[1]).replace(',', '.')) || 0;
    out.count = parseInt(t[2], 10) || 0;
  }

  var paid = text.match(/DEPUIS LE D[ÉE]BUT\s*\$?\s*(\d+(?:[.,]\d+)?)/i);
  if (paid) {
    out.paid_total = parseFloat(String(paid[1]).replace(',', '.')) || 0;
  }

  if (out.verifying !== undefined || out.count !== undefined || out.rejected !== undefined || out.paid_total !== undefined) {
    out.r = 'ok';
  }

  return JSON.stringify(out);
})()
