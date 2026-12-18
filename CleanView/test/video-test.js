// 영상 주소 찾기 JS 검증: node video-test.js
const { chromium } = require('playwright');
const fs = require('fs'), path = require('path');
const js = fs.readFileSync(path.join(__dirname, '../app/src/main/assets/cv_video.js'), 'utf8').trim();
const W = 1080, CSS_W = 412, K = W / CSS_W;
let fail = 0;
const ok = (c, m) => { console.log((c ? 'PASS ' : 'FAIL ') + m); if (!c) fail++; };
(async () => {
  const browser = await chromium.launch();
  const page = await browser.newPage({ viewport: { width: CSS_W, height: 800 } });
  await page.setContent(`<body style="margin:0">
    <div style="position:relative;width:412px;height:230px">
      <video id="a" src="https://example.com/v/movie.mp4" style="width:412px;height:230px"></video>
      <div style="position:absolute;inset:0"></div></div>
    <p style="height:100px">text</p>
    <video id="b" style="width:412px;height:200px"><source src="https://example.com/v/clip.webm"></video>
    <iframe style="width:412px;height:150px;border:0" srcdoc="x"></iframe></body>`);
  await page.evaluate(() => { Object.defineProperty(document.getElementById('b'), 'currentSrc', { value: '' }); });
  const at = (x, y, loose) => page.evaluate(`${js}(${x * K},${y * K},${W},${!!loose})`);
  let r = await at(200, 100);
  ok(r && r.t === 'url' && r.u.endsWith('movie.mp4'), '컨트롤 막에 덮인 영상 주소 찾기');
  r = await at(200, 280);
  ok(r === null, '영상 아닌 곳 길게 누르기는 무시');
  r = await at(200, 280, true);
  ok(r && r.t === 'url', '두 손가락은 화면에서 가장 큰 영상 선택');
  r = await at(200, 400);
  ok(r && r.t === 'url' && r.u.endsWith('clip.webm'), '<source> 태그 주소 찾기');
  await page.evaluate(() => { Object.defineProperty(document.getElementById('a'), 'currentSrc', { value: 'blob:https://example.com/123' }); });
  r = await at(200, 100);
  ok(r && r.t === 'blob', 'blob(스트리밍) 영상 구분');
  await browser.close();
  console.log(fail ? `\n${fail}개 실패` : '\n모두 통과');
  process.exit(fail ? 1 : 0);
})();
