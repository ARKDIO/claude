(function (px, py, viewW, loose) {
  // 누른 위치(화면 px)에 있는 <video>의 주소 찾기
  var vv = window.visualViewport;
  var sc = (vv ? vv.width : window.innerWidth) / viewW;
  var x = (vv ? vv.offsetLeft : 0) + px * sc, y = (vv ? vv.offsetTop : 0) + py * sc;

  function area(el) { var r = el.getBoundingClientRect(); return r.width * r.height; }
  function inRect(el) {
    var r = el.getBoundingClientRect();
    return r.width > 0 && r.height > 0 && x >= r.left && x <= r.right && y >= r.top && y <= r.bottom;
  }
  function srcOf(v) {
    var u = v.currentSrc || v.src;
    if (!u) { var s = v.querySelector('source[src]'); if (s) u = s.src; }
    return u || '';
  }
  function list(doc, sel) { return Array.prototype.slice.call(doc.querySelectorAll(sel)); }

  // 영상 위에 컨트롤 막이 덮여 있어도 찾도록 좌표로 판별
  var v = list(document, 'video').filter(inRect)[0];
  var sawFrame = false;
  if (!v) {
    var frames = list(document, 'iframe').filter(inRect);
    for (var i = 0; i < frames.length && !v; i++) {
      try {
        var d = frames[i].contentDocument;
        if (d) v = list(d, 'video').sort(function (a, b) { return area(b) - area(a); })[0];
      } catch (e) { }
    }
    sawFrame = frames.length > 0;
  }
  // 두 손가락 누르기는 위치가 어긋나도 화면에서 가장 큰 영상을 고름
  if (!v && loose) {
    v = list(document, 'video').filter(function (e) {
      var r = e.getBoundingClientRect();
      return r.width > 0 && r.height > 0 && r.bottom > 0 && r.top < window.innerHeight;
    }).sort(function (a, b) { return area(b) - area(a); })[0];
  }
  if (!v) return sawFrame ? { t: 'iframe' } : null;
  var u = srcOf(v);
  if (!u) return { t: 'none' };
  if (/^blob:/i.test(u)) return { t: 'blob' };
  return { t: 'url', u: u };
})
