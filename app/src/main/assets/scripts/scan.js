(function () {
  try {
    var out = [];
    var seen = {};

    function clean(t) {
      return String(t == null ? '' : t).replace(/[\s\u00a0]+/g, ' ').trim();
    }

    function isIg(u) {
      var l = String(u || '').toLowerCase();
      return l.indexOf('instagram.com') >= 0 || l.indexOf('instagr.am') >= 0;
    }

    function isGeneric(u) {
      try {
        var path = (u.replace(/^https?:\/\/[^\/]+/i, '').split(/[?#]/)[0] || '/').toLowerCase();
        return path === '/' || /^\/(?:accounts|legal|about|privacy|explore|terms|help|direct|developer)(?:\/|$)/.test(path);
      } catch (e) {
        return false;
      }
    }

    function norm(u) {
      u = clean(u);
      if (!u) return '';
      if (u.indexOf('//') === 0) u = 'https:' + u;
      if (u.charAt(0) === '/') return '';
      var lRedir = u.match(/l\.instagram\.com\/\?[^#\s]*?u=([^&\s]+)/i);
      if (lRedir && lRedir[1]) {
        try { u = decodeURIComponent(lRedir[1]); } catch (e0) { u = lRedir[1]; }
      }
      u = u.replace(/(?:https?:\/\/)?(?:www\.)?instagr\.am\//i, 'https://www.instagram.com/');
      if (!isIg(u) || isGeneric(u)) return '';
      return u;
    }

    function add(url, label, ctx) {
      var u = norm(url);
      if (!u) return;
      var key = u.replace(/\/+$/, '').toLowerCase();
      if (seen[key]) return;
      seen[key] = true;
      out.push({
        url: u,
        label: clean(label).slice(0, 110),
        context: clean(ctx).slice(0, 200)
      });
    }

    var anchors = document.querySelectorAll('a[href]');
    for (var i = 0; i < anchors.length; i++) {
      var a = anchors[i];
      var href = a.getAttribute('href') || '';
      var label = a.getAttribute('aria-label') || a.getAttribute('title') || a.textContent;
      var box = a;
      for (var k = 0; k < 4 && box.parentElement; k++) {
        box = box.parentElement;
      }
      add(a.href || href, label, box.textContent);
    }

    var attrs = ['data-href', 'data-url', 'data-link', 'data-clipboard-text', 'data-copy'];
    var nodes = document.querySelectorAll('[data-href],[data-url],[data-link],[data-clipboard-text],[data-copy]');
    for (var n = 0; n < nodes.length; n++) {
      for (var j = 0; j < attrs.length; j++) {
        var v = nodes[n].getAttribute(attrs[j]);
        if (v && isIg(v)) {
          add(v, nodes[n].textContent, '');
        }
      }
    }

    var html = document.body ? document.body.innerHTML : '';
    if (html.length > 300000) {
      html = html.slice(0, 300000);
    }
    var re = /(?:https?:\/\/)?(?:www\.)?(?:instagram\.com|instagr\.am)\/[A-Za-z0-9_.\-\/?=&%#]+/g;
    var m;
    var guard = 0;
    while ((m = re.exec(html)) !== null && guard < 40) {
      guard++;
      add(m[0], '', '');
    }

    var bodyText = document.body && document.body.innerText ? document.body.innerText : '';
    return JSON.stringify({
      title: clean(document.title).slice(0, 120),
      url: String(location.href),
      hasPassword: !!document.querySelector('input[type=password]'),
      text: clean(bodyText).slice(0, 300),
      items: out.slice(0, 40)
    });
  } catch (err) {
    return JSON.stringify({ title: '', url: '', hasPassword: false, text: String(err), items: [] });
  }
})()
