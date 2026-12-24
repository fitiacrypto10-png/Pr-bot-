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

    function label(e) {
      if (!e) return '';
      var t = (e.innerText || e.textContent || '') + ' ' + (e.getAttribute && e.getAttribute('aria-label') || '');
      return t.replace(/\s+/g, ' ').trim();
    }

    function find(re) {
      var list = document.querySelectorAll('button, a, [role="button"], input[type="button"], input[type="submit"]');
      for (var i = 0; i < list.length; i++) {
        if (vis(list[i]) && re.test(label(list[i]))) {
          return list[i];
        }
      }
      return null;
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

    var alertEl = document.querySelector('[role="alert"]');
    var alertText = alertEl && vis(alertEl) ? (alertEl.innerText || '').replace(/\s+/g, ' ').trim() : '';
    var inProgressRe = /Impossible de commencer la t[âa]che|Vous avez d[ée]j[àa] une t[âa]che en cours|already have a task in progress|cannot start task|task already in progress/i;
    if (inProgressRe.test(alertText)) {
      var nextTask = find(/T[âa]che suivante|Next task/i);
      if (nextTask) {
        safeClick(nextTask);
        return JSON.stringify({ r: 'next_task' });
      }
    }

    var start = find(/(?:^|\s)(?:Commencer|D[ée]marrer|Start task|Begin task)\b|^Start$/i);
    if (start) {
      safeClick(start);
      return JSON.stringify({ r: 'started' });
    }

    var close = find(/^(?:Fermer|Close)$/i);
    return JSON.stringify({ r: close ? 'waiting' : 'none' });
  } catch (err) {
    return JSON.stringify({ r: 'error', msg: String(err) });
  }
})()
