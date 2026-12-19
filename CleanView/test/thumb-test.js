// 홈 썸네일용 og:image 읽기 스크립트 검증: node thumb-test.js
const { chromium } = require('playwright');
const fs = require('fs'), path = require('path');
const kt = fs.readFileSync(path.join(__dirname, '../app/src/main/java/com/personal/cleanview/HomeView.kt'), 'utf8');
const js = kt.split('const val THUMB_JS = """')[1].split('"""')[0];
const PNG = 'iVBORw0KGgoAAAANSUhEUgAAAAEAAAABCAYAAAAfFcSJAAAADUlEQVR42mNk+M9QDwADhgGAWjR9awAAAABJRU5ErkJggg==';
let fail = 0;
const ok = (c, m) => { console.log((c ? 'PASS ' : 'FAIL ') + m); if (!c) fail++; };
(async () => {
  const browser = await chromium.launch();
  const page = await browser.newPage();
  const run = async html => {
    await page.setContent(html);
    return JSON.parse(await page.evaluate(code => new Promise(res => { window.__cvThumb = { done: res }; eval(code); }), js));
  };
  let r = await run(`<head><title>문서 제목</title><meta property="og:title" content="글 제목"><meta property="og:image" content="data:image/png;base64,${PNG}"></head>`);
  ok(r.title === '글 제목' && r.img.startsWith('data:image/png') && r.data === PNG, '그 페이지의 og:image와 제목을 읽고 이미지까지 직접 받음');
  r = await run(`<head><title>제목만</title><meta name="twitter:image" content="https://img.invalid/a.jpg"><link rel="shortcut icon" href="/fav.ico"></head>`);
  ok(r.img === 'https://img.invalid/a.jpg' && !r.data && r.title === '제목만', '직접 못 받는 이미지는 주소만 넘김 (앱이 내려받기)');
  r = await run(`<head><title>이미지 없음</title></head><body>x</body>`);
  ok(r.img === '' && r.title === '이미지 없음', '대표 이미지가 없으면 빈 값 (화면 캡처로 대체)');
  // 나중에 채워 넣는 사이트
  await page.setContent(`<head><title>t</title></head>`);
  await page.evaluate(u => { const m = document.createElement('meta'); m.setAttribute('property', 'og:image'); m.content = u; document.head.appendChild(m); }, `data:image/png;base64,${PNG}`);
  r = JSON.parse(await page.evaluate(code => new Promise(res => { window.__cvThumb = { done: res }; eval(code); }), js));
  ok(r.data === PNG, '스크립트로 나중에 넣은 og:image도 읽음');
  await browser.close();
  console.log(fail ? `\n${fail}개 실패` : '\n모두 통과');
  process.exit(fail ? 1 : 0);
})();
