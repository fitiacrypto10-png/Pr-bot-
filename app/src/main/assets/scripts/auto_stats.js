(function () {
  try {
    var href = location.href || '';
    var isMyTasks = href.indexOf('/my-tasks') >= 0;
    var isDashboard = href.indexOf('/dashboard') >= 0;
    var source = isMyTasks ? 'my-tasks' : isDashboard ? 'dashboard' : 'tasks';

    function isVisible(el) {
      if (!el || !el.getBoundingClientRect) return false;
      var r = el.getBoundingClientRect();
      if (r.width < 2 || r.height < 2) return false;
      var cs = getComputedStyle(el);
      return cs.visibility !== 'hidden' && cs.display !== 'none' && cs.opacity !== '0';
    }

    function findPaginationNextButton() {
      var buttons = document.querySelectorAll('button, a, [role="button"]');
      var best = null;
      for (var i = 0; i < buttons.length; i++) {
        var btn = buttons[i];
        if (!isVisible(btn)) continue;
        var aria = (btn.getAttribute && (btn.getAttribute('aria-label') || btn.getAttribute('title') || '')) || '';
        var txt = (btn.innerText || btn.textContent || '').replace(/\s+/g, ' ').trim();
        var isNextLabel = /^(?:suivant|next|page suivante|next page|>|›|»)$/i.test(txt)
          || /(?:suivant|next|page suivante)/i.test(aria);
        if (!isNextLabel) continue;
        var rect = btn.getBoundingClientRect();
        if (rect.top < 150) continue;
        // Prefer buttons near the right side of the pagination footer
        if (!best || rect.top > best.rect.top || (Math.abs(rect.top - best.rect.top) < 40 && rect.left > best.rect.left)) {
          best = { el: btn, rect: rect };
        }
      }
      if (!best) return null;
      var target = best.el;
      var disabled = !!target.disabled
        || target.getAttribute('aria-disabled') === 'true'
        || target.hasAttribute('disabled')
        || /\bdisabled\b/i.test(target.className || '');
      return { el: target, disabled: disabled };
    }

    // Optional action: click the enabled ">" pagination button on /my-tasks
    if (window.__pbMyTasksAction === 'next_page') {
      window.__pbMyTasksAction = '';
      var pgNext = findPaginationNextButton();
      if (!pgNext || pgNext.disabled) {
        return JSON.stringify({ r: 'no_next', source: source });
      }
      try {
        pgNext.el.scrollIntoView({ behavior: 'auto', block: 'center' });
      } catch (e) {}
      if (typeof pgNext.el.click === 'function') {
        pgNext.el.click();
      } else {
        pgNext.el.dispatchEvent(new MouseEvent('click', { bubbles: true, cancelable: true }));
      }
      return JSON.stringify({ r: 'next_clicked', source: source });
    }

    var text = (document.body ? document.body.innerText : '').replace(/\s+/g, ' ').trim();
    var out = { r: 'none', source: source };

    // 0. Structured <script id="cab-data"> JSON parser (exact status, balance, pagination & timestamps)
    try {
      var cabNode = document.getElementById('cab-data');
      if (cabNode && cabNode.textContent) {
        var cab = JSON.parse(cabNode.textContent);
        var balRaw = cab && (cab.balance !== undefined ? cab.balance : (cab.user && cab.user.balance));
        if (balRaw !== undefined && balRaw !== null && isFinite(Number(balRaw))) {
          out.balance = Number(balRaw);
        }
        var summaryObj = (cab && (cab.counts || cab.summary || cab.stats)) || null;
        if (summaryObj) {
          var sVer = summaryObj.pending_review !== undefined ? summaryObj.pending_review
            : (summaryObj.on_review !== undefined ? summaryObj.on_review
              : (summaryObj.verifying !== undefined ? summaryObj.verifying : summaryObj.pending));
          var sApp = summaryObj.approved !== undefined ? summaryObj.approved
            : (summaryObj.paid !== undefined ? summaryObj.paid : summaryObj.validated);
          var sRej = summaryObj.rejected !== undefined ? summaryObj.rejected : summaryObj.declined;
          var sIp = summaryObj.in_progress !== undefined ? summaryObj.in_progress : summaryObj.active;
          if (isFinite(Number(sVer))) out.verifying = Number(sVer);
          if (isFinite(Number(sApp))) out.validated = Number(sApp);
          if (isFinite(Number(sRej))) out.rejected = Number(sRej);
          if (isFinite(Number(sIp))) out.in_progress = Number(sIp);
        }
        var listObj = (cab && cab.page && cab.page.list) || (cab && cab.list) || null;
        var rows = (listObj && Array.isArray(listObj.rows)) ? listObj.rows : (cab && Array.isArray(cab.rows) ? cab.rows : null);
        if (rows && rows.length > 0 && isMyTasks) {
          var cabAges = [];
          var rowVerif = 0;
          var rowApp = 0;
          var rowRej = 0;
          var nowMs = Date.now();
          for (var ri = 0; ri < rows.length; ri++) {
            var row = rows[ri];
            if (!row) continue;
            var st = String(row.status || '').toLowerCase();
            if (/^(?:pending_review|pending|checking|in_review|review|on_review|verifying)$/.test(st)) rowVerif++;
            else if (/^(?:approved|paid|completed|done|validated)$/.test(st)) rowApp++;
            else if (/^(?:rejected|declined|failed|canceled|cancelled|expired)$/.test(st)) rowRej++;
            var tsRaw = row.updated_at || row.created_at || row.ts || row.date;
            if (tsRaw !== undefined && tsRaw !== null) {
              var tsMs = NaN;
              if (typeof tsRaw === 'number' || /^\d+$/.test(String(tsRaw))) {
                var numTs = Number(tsRaw);
                tsMs = numTs < 1e12 ? numTs * 1000 : numTs;
              } else {
                tsMs = Date.parse(String(tsRaw));
              }
              if (isFinite(tsMs) && tsMs > 0) {
                var diffMin = Math.max(0, Math.floor((nowMs - tsMs) / 60000));
                cabAges.push(diffMin);
              }
            }
          }
          if (cabAges.length > 0) out.task_ages_min = cabAges;
          if (out.verifying === undefined && rowVerif > 0) out.verifying = rowVerif;
          if (out.validated === undefined && rowApp > 0) out.validated = rowApp;
          if (out.rejected === undefined && rowRej > 0) out.rejected = rowRej;
          if (listObj && isFinite(Number(listObj.total))) {
            var total = Number(listObj.total);
            var perPage = Number(listObj.per_page || listObj.limit || rows.length || 10);
            var pg = Number(listObj.page || listObj.current_page || 1);
            var fromIdx = (pg - 1) * perPage + 1;
            var toIdx = Math.min(total, fromIdx + rows.length - 1);
            out.page_from = fromIdx;
            out.page_to = toIdx;
            out.page_total = total;
            out.page_sig = fromIdx + '-' + toIdx + '/' + total;
            out.has_next = toIdx < total;
          }
          out.cab_data = true;
        }
      }
    } catch (cabErr) {}

    // 1. Live header balance pill / Dashboard SOLDE card
    var dashBal = isDashboard ? text.match(/\b(?:SOLDE|BALANCE)\b[^\d$]{0,60}\$\s*(\d+(?:[.,]\d{1,4}))/i) : null;
    if (dashBal) {
      var dbVal = parseFloat(String(dashBal[1]).replace(',', '.'));
      if (isFinite(dbVal)) out.balance = dbVal;
    }
    if (out.balance === undefined) {
      var balMatch = text.match(/(?:T[âa]ches|Tasks|Solde|Balance)\s*\$\s*(\d+(?:[.,]\d{1,4}))(?![\d])/i);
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
    }

    // 2. "En cours" / "In progress" (top card on /my-tasks)
    var ip = text.match(/(?:^|[^\d.,])(\d{1,6})\s*(?:t[âa]ches?\s*|tasks?\s*)?(?:En cours|In progress)\b/i)
      || text.match(/\b(?:En cours|In progress)\s*[:·•\-()]?\s*(\d{1,6})(?=[^\d.,$]|$)/i);
    if (ip) {
      var ipNum = parseInt(ip[1], 10);
      if (isFinite(ipNum)) out.in_progress = ipNum;
    }

    // 3. "En vérification" / "On review" / "In review" / "Pending" (both /dashboard and /my-tasks)
    var v = text.match(/\b(?:En v[ée]rification|On review|In review|Pending)\s*[:·•\-()]?\s*(\d{1,6})\s*(?:t[âa]ches?|tasks?)?(?=[^\d.,$]|$)/i)
      || text.match(/(?:^|[^\d.,])(\d{1,6})\s*(?:t[âa]ches?\s*|tasks?\s*)?(?:En v[ée]rification|On review|In review|Pending)\b/i);
    if (v) {
      var vNum = parseInt(v[1], 10);
      if (isFinite(vNum)) out.verifying = vNum;
    }

    // 4. "Rejetée(s)" / "Rejected"
    var rj = text.match(/(?:^|[^\d.,])(\d{1,6})\s*(?:t[âa]ches?\s*|tasks?\s*)?(?:Rejet[ée]e?s?|Rejected)\b/i)
      || text.match(/\b(?:Rejet[ée]e?s?|Rejected)\s*[:·•\-()]?\s*(\d{1,6})(?=[^\d.,$]|$)/i);
    if (rj) {
      var rjNum = parseInt(rj[1], 10);
      if (isFinite(rjNum)) out.rejected = rjNum;
    }

    // 5. "Validée(s)" / "Payée(s)" / "Approuvée(s)" / "Approved" / "Paid" (NEVER substitute todayCount!)
    var valM = text.match(/(?:^|[^\d.,$])(\d{1,6})\s*(?:t[âa]ches?\s*|tasks?\s*)?(?:Valid[ée]e?s?|Pay[ée]e?s?|Approuv[ée]e?s?|Approved|Paid)\b/i)
      || text.match(/\b(?:Valid[ée]e?s?|Pay[ée]e?s?|Approuv[ée]e?s?|Approved|Paid)\s*[:·•\-()]?\s*(\d{1,6})(?=[^\d.,$]|$)/i);
    if (valM) {
      var valNum = parseInt(valM[1], 10);
      if (isFinite(valNum)) out.validated = valNum;
    }

    // 6. On /my-tasks: extract pagination ("1–10 sur 727"), next button state, and task row ages ("il y a 6 min")
    if (isMyTasks) {
      var pgMatch = text.match(/(\d{1,6})\s*[–\-—]\s*(\d{1,6})\s*(?:sur|of|\/)\s*(\d{1,6})/i);
      if (pgMatch) {
        out.page_from = parseInt(pgMatch[1], 10);
        out.page_to = parseInt(pgMatch[2], 10);
        out.page_total = parseInt(pgMatch[3], 10);
        out.page_sig = pgMatch[1] + '-' + pgMatch[2] + '/' + pgMatch[3];
      }

      var nextInfo = findPaginationNextButton();
      out.has_next = !!(nextInfo && !nextInfo.disabled);

      var ages = [];
      var ageNodes = document.querySelectorAll('span, div, p, small, time');
      var seenRowEls = [];
      for (var ai = 0; ai < ageNodes.length; ai++) {
        var anode = ageNodes[ai];
        if (!isVisible(anode)) continue;
        // Skip wrapper nodes that contain child blocks with the same relative time text
        if (anode.children && anode.children.length > 2) continue;
        var atxt = (anode.innerText || anode.textContent || '').replace(/\s+/g, ' ').trim();
        if (!atxt || atxt.length > 100) continue;

        var mins = null;
        if (/(?:à|a)\s*l['’]instant|\bjust now\b/i.test(atxt)) {
          mins = 0;
        } else {
          var mSec = atxt.match(/(?:il y a\s*(\d+)\s*s(?:ec(?:ondes?)?)?\b|\b(\d+)\s*s(?:ec(?:onds?)?)?\s*ago\b)/i);
          var mMin = atxt.match(/(?:il y a\s*(\d+)\s*min(?:utes?)?\b|\b(\d+)\s*min(?:utes?)?\s*ago\b)/i);
          var mHour = atxt.match(/(?:il y a\s*(\d+)\s*h(?:eures?)?\b|\b(\d+)\s*h(?:ours?|rs?)?\s*ago\b)/i);
          var mDay = atxt.match(/(?:il y a\s*(\d+)\s*j(?:ours?)?\b|\b(\d+)\s*d(?:ays?)?\s*ago\b)/i);
          if (mSec) mins = 0;
          else if (mMin) mins = parseInt(mMin[1] || mMin[2], 10);
          else if (mHour) mins = parseInt(mHour[1] || mHour[2], 10) * 60;
          else if (mDay) mins = parseInt(mDay[1] || mDay[2], 10) * 1440;
          else if (/\bhier\b|\byesterday\b/i.test(atxt)) mins = 1440;
        }
        if (mins === null || !isFinite(mins)) continue;

        // Deduplicate nested elements within the same row element
        var isDup = false;
        for (var si = 0; si < seenRowEls.length; si++) {
          if (seenRowEls[si].contains(anode) || anode.contains(seenRowEls[si])) {
            isDup = true;
            break;
          }
        }
        if (!isDup) {
          seenRowEls.push(anode);
          ages.push(mins);
        }
      }
      if (!out.task_ages_min && ages.length > 0) {
        out.task_ages_min = ages;
      }

      // Fallback row badge counting if summary cards were absent
      var badgeNodes = document.querySelectorAll('span, div, p, small, strong, b');
      var cVerif = 0;
      var cRej = 0;
      var cVal = 0;
      for (var b = 0; b < badgeNodes.length; b++) {
        var node = badgeNodes[b];
        if (node.children && node.children.length > 0) continue;
        var bt = (node.innerText || node.textContent || '').replace(/\s+/g, ' ').trim();
        if (!bt || bt.length > 26) continue;
        if (/^(?:En v[ée]rification|On review|In review|Pending)$/i.test(bt)) cVerif++;
        else if (/^(?:Rejet[ée]e?s?|Rejected)$/i.test(bt)) cRej++;
        else if (/^(?:Pay[ée]e?s?|Valid[ée]e?s?|Approuv[ée]e?s?|Approved|Paid)$/i.test(bt)) cVal++;
      }
      if (out.verifying === undefined && cVerif > 0) out.verifying = cVerif;
      if (out.rejected === undefined && cRej > 0) out.rejected = cRej;
      if (out.validated === undefined && cVal > 0) out.validated = cVal;
    }

    // 7. "Aujourd'hui · 478 tâches · $0.93" (primarily on /dashboard)
    var tFull = text.match(/(?:AUJOURD.{0,3}HUI|TODAY)\s*\$\s*(\d+(?:[.,]\d+)?)(?:\s+|[^\d.,$]+\s*)(\d{1,6})(?=[^\d.,]|$)/i);
    if (tFull) {
      var gFull = parseFloat(String(tFull[1]).replace(',', '.'));
      var cFull = parseInt(tFull[2], 10);
      if (isFinite(gFull)) out.gain = gFull;
      if (isFinite(cFull)) out.count = cFull;
    } else {
      var tRev = text.match(/(?:AUJOURD.{0,3}HUI|TODAY)\s*[:·•\-]?\s*(\d{1,6})\s*(?:t[âa]ches?|tasks?)?\s*\$\s*(\d+(?:[.,]\d+)?)/i);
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
        if (nt.length > 0 && nt.length <= 80 && /^(?:AUJOURD.{0,3}HUI|TODAY)\b/i.test(nt)) {
          var stripped = nt.replace(/\$\s*\d+(?:[.,]\d+)?/g, ' ');
          var cm = stripped.match(/(?:^|[^\d.,])(\d{1,5})\s*(?:t[âa]ches?|tasks?)?(?=[^\d.,]|$)/i);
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

    // 8. "Versé ... $1.00" / "DEPUIS LE DÉBUT $X.XX"
    var paid = text.match(/(?:DEPUIS LE D[ÉE]BUT|ALL TIME)\s*\$\s*(\d+(?:[.,]\d+)?)/i)
      || text.match(/\b(?:Vers[ée]e?s?|Pay[ée]e?s?|Paid)\b[^\d$]{0,30}\$\s*(\d+(?:[.,]\d+)?)/i);
    if (paid) {
      var pVal = parseFloat(String(paid[1]).replace(',', '.'));
      if (isFinite(pVal)) out.paid_total = pVal;
    }

    if (
      out.balance !== undefined ||
      out.in_progress !== undefined ||
      out.verifying !== undefined ||
      out.count !== undefined ||
      out.validated !== undefined ||
      out.gain !== undefined ||
      out.rejected !== undefined ||
      out.paid_total !== undefined ||
      out.task_ages_min !== undefined
    ) {
      out.r = 'ok';
    }

    return JSON.stringify(out);
  } catch (err) {
    return JSON.stringify({ r: 'none', err: String(err) });
  }
})()
