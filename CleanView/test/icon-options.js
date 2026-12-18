const { chromium } = require('playwright');
const W='stroke="#fff" fill="none" stroke-linecap="round" stroke-linejoin="round"';
const spark=(x,y,r)=>`<path fill="#fff" d="M${x},${y-r}Q${x},${y} ${x+r},${y}Q${x},${y} ${x},${y+r}Q${x},${y} ${x-r},${y}Q${x},${y} ${x},${y-r}Z"/>`;
const icons={
 'A. 반짝이는 눈 (깨끗하게 보기)':`<path ${W} stroke-width="4" d="M30,56Q54,34 78,56Q54,78 30,56Z"/><circle cx="54" cy="56" r="8" fill="#fff"/>${spark(73,36,8)}`,
 'B. 반짝임 (깨끗함)':`${spark(50,58,22)}${spark(72,36,9)}`,
 'C. 가위와 점선 (배너 잘라내기)':`<rect x="32" y="34" width="44" height="40" rx="5" ${W} stroke-width="3" stroke-dasharray="5 6"/><g ${W} stroke-width="3.5"><circle cx="45" cy="64" r="5"/><circle cx="59" cy="64" r="5"/><path d="M48,60L64,40M56,60L40,40"/></g>`,
 'D. 창과 지워진 배너':`<rect x="31" y="33" width="46" height="42" rx="7" ${W} stroke-width="4"/><path ${W} stroke-width="4" d="M40,46H68"/><path ${W} stroke-width="3" opacity=".45" d="M40,56H60M40,64H54"/><path ${W} stroke-width="3.5" d="M62,58L70,66M70,58L62,66"/>`,
 'E. C 고리 + 반짝임':`<path ${W} stroke-width="6" d="M68,42A19,19 0 1,0 68,68"/>${spark(70,55,8)}`,
};
(async()=>{const b=await chromium.launch();const p=await b.newPage({viewport:{width:900,height:230},deviceScaleFactor:2});
await p.setContent(`<body style="margin:0;background:#3a3a3a;display:flex;gap:18px;padding:18px;font:13px sans-serif;color:#fff">`+
 Object.entries(icons).map(([n,g])=>`<div style="text-align:center;width:158px"><svg width=150 height=150 viewBox="18 18 72 72" style="border-radius:50%;background:#000">${g}</svg><div style="margin-top:10px">${n}</div></div>`).join('')+`</body>`);
await p.screenshot({path:require('path').join(__dirname,'icon-options.png')});await b.close()})();
