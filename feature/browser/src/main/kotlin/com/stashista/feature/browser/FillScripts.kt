package com.stashista.feature.browser

/**
 * The two scripts of the two-step Fill (SECURITY_PLAN 8). Plain ES5, top frame only: neither script looks into frames.
 *
 * - [SCAN] carries **no personal data**. It lists the fields that look fillable and returns them as an object.
 * - [fill] carries only the values the user ticked, as escaped string literals (no `JSON.parse`, which a page can
 *   replace). It first checks that `location.origin` and `location.href` are still the ones shown, then for each field
 *   that the element at that position has the same tag, type, name and id, and is still visible and empty.
 *
 * They run in a world of their own where the WebView can do that ([WebViewFillPage]), else in the page's own, where a hostile page
 * can change what they see. The page can also change its fields at any time. That is why the answer of [SCAN] is read as untrusted
 * data and checked again in Kotlin, and why only ticked values ever reach the page.
 */
internal object FillScripts {

    /** Shared by both scripts, so the field at position `i` is the same element in both. */
    private val COMMON = """
  var MAX_ELEMENTS = 5000, MAX_SHADOW_SCAN = 20000, MAX_TEXT = 200;
  var SKIP = ['hidden', 'password', 'file', 'submit', 'button', 'reset', 'image', 'checkbox', 'radio',
    'range', 'color', 'date', 'datetime-local', 'month', 'week', 'time', 'search'];
  function cut(s) {
    s = (s === null || s === undefined) ? '' : String(s);
    return s.length > MAX_TEXT ? s.slice(0, MAX_TEXT) : s;
  }
  function typeOf(el) {
    var t = el.getAttribute('type');
    return String(t || (el.tagName === 'INPUT' ? 'text' : el.tagName.toLowerCase())).toLowerCase();
  }
  function signature(el) {
    return cut(el.tagName.toLowerCase()) + '|' + cut(typeOf(el)) + '|' + cut(el.getAttribute('name')) + '|' + cut(el.getAttribute('id'));
  }
  function stashFields() {
    var list = [], seen = 0;
    function walk(root, depth) {
      var els = root.querySelectorAll('input, textarea, select');
      for (var i = 0; i < els.length && list.length < MAX_ELEMENTS; i++) list.push(els[i]);
      if (depth >= 3) return;
      var all = root.querySelectorAll('*');
      for (var j = 0; j < all.length && seen < MAX_SHADOW_SCAN; j++, seen++) {
        var sr = all[j].shadowRoot;
        if (sr) walk(sr, depth + 1);
      }
    }
    walk(document, 0);
    return list;
  }
  function opacityOf(el) {
    var o = 1, n = el, k = 0;
    while (n && n.nodeType === 1 && k < 40) {
      var v = parseFloat(window.getComputedStyle(n).opacity);
      if (!isNaN(v)) o = o * v;
      n = n.parentElement; k++;
    }
    return o;
  }
  function box(el) {
    var r = el.getBoundingClientRect();
    return { x: r.left + window.pageXOffset, y: r.top + window.pageYOffset, w: r.width, h: r.height };
  }
  function docSize() {
    var de = document.documentElement;
    return { w: Math.max(de.scrollWidth, de.clientWidth), h: Math.max(de.scrollHeight, de.clientHeight) };
  }
  function shown(st) {
    return !(st.display === 'none' || st.visibility === 'hidden' || st.visibility === 'collapse');
  }
  function hasValue(el) {
    if (el.tagName === 'SELECT') return el.selectedIndex > 0;
    return !!(el.value && String(el.value).trim() !== '');
  }
  function looksFillable(el, doc) {
    if (el.tagName === 'INPUT' && SKIP.indexOf(typeOf(el)) >= 0) return false;
    if (el.disabled || el.readOnly || hasValue(el)) return false;
    if (!shown(window.getComputedStyle(el))) return false;
    if (opacityOf(el) < 0.1) return false;
    var b = box(el);
    if (b.w < 8 || b.h < 8) return false;
    if (b.x + b.w <= 0 || b.y + b.h <= 0 || b.x >= doc.w || b.y >= doc.h) return false;
    var ac = String(el.getAttribute('autocomplete') || '').toLowerCase();
    if (/cc-number|cc-csc|cc-exp|cc-type|one-time-code|password|webauthn/.test(ac)) return false;
    return true;
  }
"""

    /** Step 2: list the fields. No personal data. Returns `{o, h, dw, dh, f: [...]}`. */
    val SCAN: String = """
(function () {
  'use strict';
$COMMON
  var MAX_FIELDS = 100;
  function textOf(node) {
    var t = (node && node.textContent) || '';
    return t.length > 80 ? t.slice(0, 80) : t;
  }
  function labelText(el) {
    var parts = [];
    try { if (el.labels) { for (var i = 0; i < el.labels.length && i < 3; i++) parts.push(textOf(el.labels[i])); } } catch (e) {}
    if (!parts.length && el.closest) { var wrap = el.closest('label'); if (wrap) parts.push(textOf(wrap)); }
    var by = el.getAttribute('aria-labelledby');
    if (by) {
      var root = el.getRootNode ? el.getRootNode() : document;
      by.split(/\s+/).slice(0, 3).forEach(function (id) {
        var n = null;
        try { n = (root.getElementById ? root.getElementById(id) : null) || document.getElementById(id); } catch (e) {}
        if (n) parts.push(textOf(n));
      });
    }
    if (!parts.length) {
      var prev = el.previousElementSibling;
      if (prev && ['INPUT', 'SELECT', 'TEXTAREA', 'BUTTON'].indexOf(prev.tagName) < 0) {
        var pt = prev.textContent || '';
        if (pt.length > 0 && pt.length <= 60) parts.push(pt);
      }
    }
    return parts.join(' ');
  }
  function describe(el, i) {
    var b = box(el), st = window.getComputedStyle(el);
    var d = {
      i: i, tag: cut(el.tagName.toLowerCase()), type: cut(typeOf(el)),
      name: cut(el.getAttribute('name')), id: cut(el.getAttribute('id')),
      ph: cut(el.getAttribute('placeholder')), aria: cut(el.getAttribute('aria-label')), title: cut(el.getAttribute('title')),
      dn: cut(el.getAttribute('data-name')), fcn: cut(el.getAttribute('formcontrolname')), label: cut(labelText(el)),
      ac: cut(el.getAttribute('autocomplete')), max: (el.maxLength > 0 ? el.maxLength : 0),
      x: b.x, y: b.y, w: b.w, h: b.h, op: opacityOf(el), vis: shown(st),
      dis: !!el.disabled, ro: !!el.readOnly, val: hasValue(el), fr: false, opt: []
    };
    if (el.tagName === 'SELECT') {
      for (var k = 0; k < el.options.length && d.opt.length < 50; k++) {
        var o = el.options[k];
        if (!o.disabled) d.opt.push([cut(o.text), cut(o.value)]);
      }
    }
    return d;
  }
  var out = { o: '', h: '', dw: 0, dh: 0, f: [] };
  try {
    out.o = String(window.location.origin);
    out.h = String(window.location.href);
    var doc = docSize();
    out.dw = doc.w; out.dh = doc.h;
    var els = stashFields();
    for (var i = 0; i < els.length && out.f.length < MAX_FIELDS; i++) {
      try { if (looksFillable(els[i], doc)) out.f.push(describe(els[i], i)); } catch (e) {}
    }
  } catch (e) {}
  return out;
})();
"""

    /**
     * Step 5: fill only [items]. Returns the number filled, or -1 when the page is not [origin] at [href] any more.
     * Every page-supplied text that goes back into the script ([FillItem.signature], [href]) is escaped by [jsString].
     */
    fun fill(origin: String, href: String, items: List<FillItem>): String {
        val want = items.joinToString(",\n    ") { "[${it.index}, ${jsString(it.signature)}, ${jsString(it.value)}]" }
        return """
(function (expectedOrigin, expectedHref, want) {
  'use strict';
$COMMON
  function fire(el, name) {
    var ev;
    try { ev = new window.Event(name, { bubbles: true, cancelable: true }); }
    catch (e) { ev = document.createEvent('Event'); ev.initEvent(name, true, true); }
    el.dispatchEvent(ev);
  }
  function setValue(el, v) {
    var proto = el.tagName === 'TEXTAREA' ? window.HTMLTextAreaElement.prototype
      : (el.tagName === 'SELECT' ? window.HTMLSelectElement.prototype : window.HTMLInputElement.prototype);
    var desc = Object.getOwnPropertyDescriptor(proto, 'value');
    try { el.focus({ preventScroll: true }); } catch (e) {}
    if (desc && desc.set) { desc.set.call(el, v); } else { el.value = v; }
    fire(el, 'input');
    fire(el, 'change');
    try { el.blur(); } catch (e) {}
  }
  if (window.top !== window.self) return -1;
  if (window.location.origin !== expectedOrigin || window.location.href !== expectedHref) return -1;
  var els = stashFields(), doc = docSize(), filled = 0;
  for (var i = 0; i < want.length; i++) {
    try {
      var w = want[i], el = els[w[0]];
      if (!el || signature(el) !== w[1] || !looksFillable(el, doc)) continue;
      setValue(el, w[2]);
      filled++;
    } catch (e) {}
  }
  return filled;
})(${jsString(origin)}, ${jsString(href)}, [
    $want
]);
"""
    }

    /**
     * A JavaScript string literal that holds [s] exactly. Only ASCII letters, digits and spaces stay as they are;
     * everything else becomes `\uXXXX`, so quotes, backslashes, line breaks, U+2028, `</script>` and template text
     * cannot end the literal or start code.
     */
    fun jsString(s: String): String = buildString(s.length + 2) {
        append('\'')
        for (c in s) {
            if (c in 'a'..'z' || c in 'A'..'Z' || c in '0'..'9' || c == ' ') append(c)
            else append("\\u").append(String.format("%04x", c.code))
        }
        append('\'')
    }
}
