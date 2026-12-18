// 숨김 JS 검증: node hide-test.js
const { chromium } = require('playwright');
const fs = require('fs'), path = require('path');
const assets = path.join(__dirname, '../app/src/main/assets');
const jsSelect = fs.readFileSync(path.join(assets, 'cv_select.js'), 'utf8').trim();
const jsInject = fs.readFileSync(path.join(assets, 'cv_inject.js'), 'utf8').trim();
const VIEW_W = 1080, CSS_W = 412, K = VIEW_W / CSS_W; // 폰 px <-> css
let fail = 0;
const ok = (c, m) => { console.log((c ? 'PASS ' : 'FAIL ') + m); if (!c) fail++; };

(async () => {
  const browser = await chromium.launch();
  const page = await browser.newPage({ viewport: { width: CSS_W, height: 800 } });
  const url = 'file://' + path.join(__dirname, 'page.html');
  const vis = s => page.evaluate(s => { const e = document.querySelector(s); return !!e && getComputedStyle(e).display !== 'none' && e.getClientRects().length > 0; }, s);
  // css 사각형을 폰 px로 바꿔 앱과 같은 방식으로 호출
  const drag = (l, t, r, b) => page.evaluate(`${jsSelect}(${l * K},${t * K},${r * K},${b * K},${VIEW_W})`);
  const inject = rules => page.evaluate(`${jsInject}(${JSON.stringify(rules)})`);
  let rules = [];

  await page.goto(url);

  // 1) 레이어 팝업을 넉넉히 드래그 -> 팝업만, 뒤 본문은 보존
  let s = await drag(40, 285, 372, 575);
  console.log('  layer ->', s); rules.push(...s);
  ok(!(await vis('.layer')), '레이어 팝업 숨김');
  ok(await vis('#p2') && await vis('#p3') && await vis('#content'), '팝업 뒤 본문 보존');
  ok(await page.evaluate(() => getComputedStyle(document.body).overflowY) === 'auto', '스크롤 잠금 해제');

  // 2) 화면 전체 드래그 -> 반투명 dim 막만
  s = await drag(2, 2, 410, 798);
  console.log('  dim ->', s); rules.push(...s);
  ok(!(await vis('.dim')), 'dim 배경 숨김');
  ok(await vis('#p1') && await vis('.top-banner'), 'dim 뒤 본문/배너 보존');

  // 3) 상단 배너: 이미지가 아니라 감싼 박스까지
  s = await drag(4, 4, 408, 88);
  console.log('  banner ->', s); rules.push(...s);
  ok(!(await vis('.top-banner')), '상단 배너 박스째 숨김');
  ok(s.length === 1 && s[0] === 'div.top-banner', '배너 선택자 = div.top-banner');

  // 4) iframe 광고 (랜덤 id는 선택자에 쓰지 않음). 배너가 사라져 90px 위로 올라온 위치
  const box = await page.evaluate(() => { const r = document.querySelector('.ad-wrap').getBoundingClientRect(); return [r.left, r.top, r.right, r.bottom]; });
  s = await drag(box[0] - 4, box[1] - 4, box[2] + 4, box[3] + 4);
  console.log('  iframe ->', s); rules.push(...s);
  ok(!(await vis('.ad-wrap')), 'iframe 광고 숨김');
  ok(!s.join().includes('839201'), '랜덤 id 미사용');
  ok(await vis('#p1') && await vis('#p2'), '광고 위아래 본문 보존');

  // 5) 빈 곳/어정쩡한 드래그는 아무것도 안 숨김
  s = await drag(100, 700, 110, 705);
  ok(await vis('#content'), '작은 드래그로 본문 통째 숨김 없음');

  // 6) 새로고침 후 저장된 규칙 주입 -> 유지
  await page.reload();
  await inject(rules);
  ok(!(await vis('.layer')) && !(await vis('.dim')) && !(await vis('.top-banner')) && !(await vis('.ad-wrap')), '새로고침 후 숨김 유지');
  ok(await vis('#p1') && await vis('#p4'), '새로고침 후 본문 보존');
  // 사이트가 style을 지워도 다시 붙는지
  await page.evaluate(() => document.getElementById('__cv_hide_style').remove());
  await page.evaluate(() => document.body.appendChild(document.createElement('i')));
  await page.waitForTimeout(100);
  ok(!(await vis('.layer')), 'style 삭제돼도 MutationObserver가 복구');

  // 7) 되돌리기: 마지막 규칙 제거 후 새로고침
  rules.pop();
  await page.reload();
  await inject(rules);
  ok(await vis('.ad-wrap') && !(await vis('.top-banner')), '마지막 숨김 되돌리기');

  // 7-2) 팝업만 숨긴 사이트: 남은 전체 화면 막이 터치를 막지 않게 자동 정리
  await page.reload();
  await inject(['div.layer']);
  const topEl = await page.evaluate(() => { const e = document.elementFromPoint(206, 400); return e.id || e.className || e.tagName; });
  console.log('  center ->', topEl);
  ok(!(await vis('.dim')) && topEl !== 'dim', '팝업 숨긴 뒤 남은 막이 터치를 막지 않음');
  ok(await vis('#p2') && await vis('.top-banner') && await vis('#content'), '막 정리 후 본문 보존');

  // 8) 확대(핀치줌)+스크롤된 visualViewport 좌표 변환
  await page.reload();
  await page.evaluate(() => Object.defineProperty(window, 'visualViewport', { value: { width: 340, height: 660, offsetLeft: 40, offsetTop: 280 } }));
  const K2 = VIEW_W / 340; // 화면 px -> css = offset + px / K2
  s = await page.evaluate(`${jsSelect}(${6 * K2},${10 * K2},${326 * K2},${290 * K2},${VIEW_W})`); // css 46~366, 290~570
  console.log('  zoom ->', s);
  ok(s.length === 1 && s[0] === 'div.layer' && await vis('#p2'), '확대 상태에서도 정확히 레이어 팝업 선택');

  await browser.close();
  console.log(fail ? `\n${fail}개 실패` : '\n모두 통과');
  process.exit(fail ? 1 : 0);
})();
