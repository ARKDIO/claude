(function (px1, py1, px2, py2, viewW) {
  // 화면 px -> CSS 좌표 (visualViewport 기준, 확대 상태 대응)
  var vv = window.visualViewport;
  var sc = (vv ? vv.width : window.innerWidth) / viewW;
  var ox = vv ? vv.offsetLeft : 0, oy = vv ? vv.offsetTop : 0;
  var S = { l: ox + px1 * sc, t: oy + py1 * sc, r: ox + px2 * sc, b: oy + py2 * sc };
  var SA = (S.r - S.l) * (S.b - S.t);
  if (!(SA > 0)) return [];
  var body = document.body, root = document.documentElement;

  function info(el) {
    var r = el.getBoundingClientRect();
    var a = r.width * r.height;
    var iw = Math.min(r.right, S.r) - Math.max(r.left, S.l);
    var ih = Math.min(r.bottom, S.b) - Math.max(r.top, S.t);
    var inter = (iw > 0 && ih > 0) ? iw * ih : 0;
    return { a: a, inter: inter, cover: a > 0 ? inter / a : 0, iou: a > 0 ? inter / (SA + a - inter) : 0 };
  }

  // 1) 9x9 격자: 맨 위에 보이는 요소와 그 조상만 후보로, 요소별 hits 집계
  var N = 9, hits = new Map();
  for (var i = 0; i < N; i++) {
    for (var j = 0; j < N; j++) {
      var x = S.l + (i + 0.5) * (S.r - S.l) / N;
      var y = S.t + (j + 0.5) * (S.b - S.t) / N;
      var el = document.elementFromPoint(x, y);
      while (el && el !== body && el !== root) {
        hits.set(el, (hits.get(el) || 0) + 1);
        el = el.parentElement;
      }
    }
  }

  // 2) 가림 체크: 보여야 할 만큼 안 맞은 요소(뒤에 깔린 본문)는 제외
  var cands = [];
  hits.forEach(function (h, el) {
    var f = info(el);
    if (f.a <= 0 || f.inter <= 0) return;
    var expected = N * N * f.inter / SA;
    if (h / expected < 0.5) return;
    cands.push({ el: el, f: f });
  });

  function dedupe(list) {
    var out = [];
    list.forEach(function (e) { if (out.indexOf(e) < 0) out.push(e); });
    return out.filter(function (e) {
      return !out.some(function (o) { return o !== e && o.contains(e); });
    });
  }

  // 3) 면적 70% 이상이 선택 안에 있으면 채택, 없으면 IoU 최고(>=0.3)
  var picked = dedupe(cands.filter(function (c) { return c.f.cover >= 0.7; })
    .map(function (c) { return c.el; }));
  if (!picked.length) {
    var best = null;
    cands.forEach(function (c) { if (!best || c.f.iou > best.f.iou) best = c; });
    if (best && best.f.iou >= 0.3) picked = [best.el];
  }

  // 4) 부모 IoU가 자식 이상이면 부모로 (빈 박스 남는 문제 방지)
  //    단, 선택 영역보다 훨씬 큰 컨테이너로 번지지 않게 부모도 선택과 충분히 겹쳐야 함
  picked = dedupe(picked.map(function (el) {
    var cur = el, ci = info(cur).iou;
    for (;;) {
      var p = cur.parentElement;
      if (!p || p === body || p === root) break;
      var pf = info(p);
      if (pf.iou >= ci && (pf.cover >= 0.5 || pf.iou >= 0.3)) { cur = p; ci = pf.iou; } else break;
    }
    return cur;
  }));

  // CSS 선택자 만들기
  function esc(s) { return (window.CSS && CSS.escape) ? CSS.escape(s) : s.replace(/([^\w-])/g, '\\$1'); }
  function randomish(s) { return (s.match(/\d/g) || []).length >= 3; }
  function uniq(sel, el) {
    try { var q = document.querySelectorAll(sel); return q.length === 1 && q[0] === el; }
    catch (e) { return false; }
  }
  function goodId(el) { return !!el.id && !randomish(el.id) && uniq('#' + esc(el.id), el); }
  function selectorOf(el) {
    if (goodId(el)) return '#' + esc(el.id);
    var tag = el.tagName.toLowerCase();
    var cls = Array.prototype.filter.call(el.classList || [], function (c) { return c && !randomish(c); });
    if (cls.length) {
      var full = tag + cls.map(function (c) { return '.' + esc(c); }).join('');
      if (uniq(full, el)) return full;
      for (var k = 0; k < cls.length; k++) {
        var s = tag + '.' + esc(cls[k]);
        if (uniq(s, el)) return s;
      }
    }
    var parts = [], cur = el;
    while (cur && cur !== body && cur !== root) {
      if (cur !== el && goodId(cur)) { parts.unshift('#' + esc(cur.id)); return parts.join(' > '); }
      var n = 1, sib = cur;
      while ((sib = sib.previousElementSibling)) { if (sib.tagName === cur.tagName) n++; }
      parts.unshift(cur.tagName.toLowerCase() + ':nth-of-type(' + n + ')');
      cur = cur.parentElement;
    }
    parts.unshift('body');
    return parts.join(' > ');
  }

  var sels = picked.map(selectorOf);
  picked.forEach(function (el) { el.style.setProperty('display', 'none', 'important'); });

  // 팝업 때문에 잠긴 스크롤 풀기
  if (picked.length) {
    [root, body].forEach(function (e) {
      if (!e) return;
      var cs = getComputedStyle(e);
      if (cs.overflowY === 'hidden' || cs.overflow === 'hidden') e.style.setProperty('overflow', 'auto', 'important');
    });
  }
  return sels;
})
