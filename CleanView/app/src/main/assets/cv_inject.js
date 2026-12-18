(function (sels) {
  var ID = '__cv_hide_style';
  window.__cvCss = sels.map(function (s) { return s + '{display:none!important}'; }).join('\n');

  function apply() {
    var root = document.documentElement;
    if (!root) return;
    var st = document.getElementById(ID);
    if (!st) {
      st = document.createElement('style');
      st.id = ID;
      (document.head || root).appendChild(st);
    }
    if (st.textContent !== window.__cvCss) st.textContent = window.__cvCss;
  }
  function unlock() {
    if (!sels.length) return;
    [document.documentElement, document.body].forEach(function (e) {
      if (!e) return;
      var cs = getComputedStyle(e);
      if (cs.overflowY === 'hidden' || cs.overflow === 'hidden') e.style.setProperty('overflow', 'auto', 'important');
    });
  }

  // 팝업을 숨긴 뒤 화면 전체를 덮은 채 남아 터치를 막는 빈 막(투명/반투명 배경) 치우기
  function hasVisibleContent(el) {
    if ((el.innerText || '').trim()) return true;
    var media = el.querySelectorAll('img,video,canvas,iframe,svg,input,button,select,textarea');
    for (var i = 0; i < media.length; i++) {
      var r = media[i].getBoundingClientRect();
      if (r.width > 1 && r.height > 1 && media[i].getClientRects().length) return true;
    }
    return false;
  }
  function unblock() {
    if (!sels.length || !document.body) return;
    var W = window.innerWidth, H = window.innerHeight;
    var pts = [[.5, .5], [.25, .3], [.75, .7], [.5, .85], [.5, .15]];
    for (var round = 0; round < 3; round++) {
      var removed = false;
      pts.forEach(function (p) {
        var el = document.elementFromPoint(W * p[0], H * p[1]);
        while (el && el !== document.body && el !== document.documentElement) {
          var cs = getComputedStyle(el), r = el.getBoundingClientRect();
          if ((cs.position === 'fixed' || cs.position === 'absolute') &&
              r.width >= W * 0.9 && r.height >= H * 0.9 && !hasVisibleContent(el)) {
            el.style.setProperty('display', 'none', 'important');
            removed = true;
            break;
          }
          el = el.parentElement;
        }
      });
      if (!removed) break;
    }
  }

  apply();
  unlock();
  unblock();

  // 사이트가 스타일을 지우면 다시 붙이기
  if (!window.__cvObs && document.documentElement) {
    window.__cvObs = new MutationObserver(function () {
      if (!document.getElementById(ID)) apply();
    });
    window.__cvObs.observe(document.documentElement, { childList: true, subtree: true });
  }
  if (!window.__cvTimers) {
    window.__cvTimers = true;
    [1000, 3000].forEach(function (ms) { setTimeout(function () { unlock(); unblock(); }, ms); });
  }
})
