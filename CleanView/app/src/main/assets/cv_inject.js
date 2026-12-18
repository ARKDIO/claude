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

  apply();
  unlock();

  // 사이트가 스타일을 지우면 다시 붙이기
  if (!window.__cvObs && document.documentElement) {
    window.__cvObs = new MutationObserver(function () {
      if (!document.getElementById(ID)) apply();
    });
    window.__cvObs.observe(document.documentElement, { childList: true, subtree: true });
  }
  if (!window.__cvTimers) {
    window.__cvTimers = true;
    setTimeout(unlock, 1000);
    setTimeout(unlock, 3000);
  }
})
