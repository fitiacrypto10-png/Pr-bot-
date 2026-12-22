(function () {
  try {
    function clean(t) {
      return String(t == null ? '' : t).replace(/[\s\u00a0]+/g, ' ').trim();
    }

    function uniq(list, max) {
      var out = [];
      var seen = {};
      for (var i = 0; i < list.length && out.length < max; i++) {
        var v = clean(list[i]);
        if (!v || v.length < 2 || seen[v]) {
          continue;
        }
        seen[v] = true;
        out.push(v.slice(0, 140));
      }
      return out;
    }

    function isIg(u) {
      var l = String(u || '').toLowerCase();
      return l.indexOf('instagram.com') >= 0 || l.indexOf('instagr.am') >= 0;
    }

    var anchors = document.querySelectorAll('a[href]');
    var ig = [];
    var links = [];
    for (var i = 0; i < anchors.length; i++) {
      var a = anchors[i];
      var label = clean(a.getAttribute('aria-label') || a.getAttribute('title') || a.textContent);
      var line = (label ? label + ' -> ' : '') + String(a.href || '');
      if (isIg(a.href)) {
        ig.push(line);
      } else {
        links.push(line);
      }
    }

    var btnNodes = document.querySelectorAll('button, [role=button], input[type=submit], input[type=button]');
    var buttons = [];
    for (var b = 0; b < btnNodes.length; b++) {
      var n = btnNodes[b];
      buttons.push(clean(n.textContent || n.value || n.getAttribute('aria-label') || ''));
    }

    var hs = document.querySelectorAll('h1, h2, h3, h4');
    var headings = [];
    for (var h = 0; h < hs.length; h++) {
      headings.push(clean(hs[h].textContent));
    }

    var blocks = [];
    var all = document.querySelectorAll('*');
    var guard = 0;
    for (var k = 0; k < all.length && guard < 14; k++) {
      var el = all[k];
      var cls = clean(String(el.className || '') + ' ' + String(el.id || ''));
      if (!cls || !/task|mission|offer|campaign|job|gig|card/i.test(cls)) {
        continue;
      }
      var txt = clean(el.textContent);
      if (txt.length < 8 || txt.length > 400) {
        continue;
      }
      guard++;
      blocks.push(cls.slice(0, 60) + ' : ' + txt.slice(0, 160));
    }

    var ins = document.querySelectorAll('input, textarea, select');
    var inputs = [];
    for (var f = 0; f < ins.length && inputs.length < 12; f++) {
      var it = ins[f];
      inputs.push(String(it.tagName).toLowerCase() + '[' + String(it.type || '') + '] name='
        + String(it.name || '') + ' id=' + String(it.id || ''));
    }

    var bodyText = document.body && document.body.innerText ? document.body.innerText : '';

    return JSON.stringify({
      title: clean(document.title).slice(0, 120),
      url: String(location.href),
      hasPassword: !!document.querySelector('input[type=password]'),
      linkCount: anchors.length,
      buttonCount: btnNodes.length,
      instagram: uniq(ig, 15),
      links: uniq(links, 20),
      buttons: uniq(buttons, 20),
      headings: uniq(headings, 10),
      blocks: uniq(blocks, 12),
      inputs: uniq(inputs, 12),
      text: clean(bodyText).slice(0, 1200)
    });
  } catch (err) {
    return JSON.stringify({ title: '', url: '', error: String(err) });
  }
})()
