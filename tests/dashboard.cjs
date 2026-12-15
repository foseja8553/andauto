const {chromium}=require('playwright');
const assert=require('node:assert/strict');
const path=require('path');
(async()=>{
 const browser=await chromium.launch({executablePath:process.env.CHROMIUM,args:['--no-sandbox']});
 try{
 const page=await browser.newPage({viewport:{width:1400,height:840}});
 const errors=[];
 page.on('pageerror',error=>{errors.push(error.message);console.error(error.message)});
 await page.route('http://packed.test/**',route=>{
   const file=new URL(route.request().url()).pathname.slice(1);
   return route.fulfill({path:path.resolve('build/verified/assets',file||'index.html')});
 });
 page.setDefaultTimeout(8000);
 await page.goto('http://packed.test/');
 const click=id=>page.locator('#'+id).click();
 const val=id=>page.locator('#'+id).getAttribute('data-value');
 await page.waitForFunction(()=>document.querySelector('#speed').dataset.value>115);
 await click('play');
 const speed=await val('speed');
 await page.waitForTimeout(180);
 assert.equal(await val('speed'),speed);
 assert.equal(await val('gear'),'4');
 const checkSpeed=()=>page.evaluate(()=>{
   const rect=selector=>document.querySelector(selector).getBoundingClientRect();
   return rect('.speed small').right<rect('.transmission').left+1 &&
     rect('#speed').left>=rect('.speed').left-1 &&
     rect('#speed .digit:first-child').top===rect('#speed .digit:last-child').top &&
     document.body.scrollWidth<=innerWidth;
 });
 assert(await checkSpeed());
 if(process.env.SCREENSHOTS) await page.screenshot({path:'preview/screenshot.png'});
 await click('layout');
 await page.locator('#speedWidth').fill('46');
 await page.locator('#gearWidth').fill('24');
 assert.equal(await page.locator('#pedalPct').innerText(),'30%');
 await page.reload();
 assert.equal(await page.locator('#speedWidth').inputValue(),'46');
 assert.equal(await page.locator('#gearWidth').inputValue(),'24');
 await click('layout');await click('defaults');await click('done');
 assert.equal(await page.locator('#pedalPct').textContent(),'42%');
 for(const [width,height] of [[812,375],[390,844],[640,340]]) {
   await page.setViewportSize({width,height});
   await page.locator('[data-time="10"]').click();
   await click('review');
   await click('resume'); await page.waitForTimeout(175);
   assert(await page.evaluate(()=>document.getElementById('seek').value>0));
   await page.locator('#seek').fill('10');
   await click('back');
   await click('manual');
   await page.locator('#set-speed').fill('255');await page.locator('#set-rpm').fill('8000');
   await page.locator('#set-gear').fill('6');
   await page.locator('#set-brake').fill('88');
   await page.locator('#set-boost').fill('-0.65');
   await page.waitForTimeout(180);
   assert.equal(await page.locator('#boost').innerText(),'-0.65');
   assert.equal(await val('gas'),'0');assert.equal(await val('brake'),'88');
   assert.equal(await val('speed'),'255');assert.equal(await val('rpm'),'8000');
   assert(await page.evaluate(()=>document.body.scrollWidth<=innerWidth));
   assert.equal(await val('gear'),'6');
   if(process.env.SCREENSHOTS)await page.screenshot({path:'build/manual-'+width+'.png'});
   await click('close');await click('review');
   await page.locator('#seek').press('End');await page.waitForTimeout(100);
   assert.equal(await page.locator('#boost').innerText(),'-0.65');
   assert.equal(await val('gear'),'6');await click('back');
   await click('layout');
   for(const [sw,gw] of [[30,14],[46,24],[30,24]]) {
     await page.locator('#speedWidth').fill(String(sw));
     await page.locator('#gearWidth').fill(String(gw));
     assert(await checkSpeed(),width+'px '+sw+'/'+gw);
   }
   if(process.env.SCREENSHOTS)await page.screenshot({path:'build/widths-'+width+'.png'});
   await click('defaults');await click('done');await click('reset');assert.equal(await val('speed'),'—');
   await click('play');
 }
 await click('connect');assert(await page.locator('#notice').isVisible());
 await page.addInitScript(()=>window.Pitwall={choose(){vehicle.state('connecting')},disconnect(){vehicle.state('waiting')}});
 await page.reload();
 assert.equal(await val('speed'),'—');await click('connect');
 await page.evaluate(()=>vehicle.sample(73,-1,-1,15));
 assert.equal(await page.locator('#status').innerText(),'연결 중');
 await page.evaluate(()=>{vehicle.sample(17,48,8.5,82);vehicle.sample(12,3870,-1,25);vehicle.sample(13,99,-1,55)});
 await page.waitForTimeout(200);
 assert.equal(await val('speed'),'99');assert.equal(await val('gas'),'48');
 assert.equal(await page.locator('#gasLabel').innerText(),'스로틀 위치');
 assert.equal(await val('brake'),'미지원');
 for(const [packed,gear,ratio] of [[(4<<16)+1000,'4','1.000 : 1'],[1241,'—','1.241 : 1'],[-1,'—','단수 정보 없음'],[3<<16,'3',null]]) {
   await page.evaluate(n=>vehicle.sample(164,n,-1,40),packed);await page.waitForTimeout(90);
   assert.equal(await val('gear'),gear);
   if(ratio) assert.equal(await page.locator('#ratio').innerText(),ratio);
   else assert.equal(await page.locator('#steps .active').innerText(),gear);
   assert.equal(await page.locator('#gear').isVisible(),packed!==1241);
   assert.equal(await val('gas'),'48');
 }
 const boost=async()=>page.locator('#boost').innerText();
 await page.evaluate(()=>vehicle.sample(51,101,-1,30));await page.waitForTimeout(80);
 assert.equal(await boost(),'—');
 for(const [map,expected] of [[175,'+0.74'],[101,'0.00'],[60,'-0.41'],[-1,'—'],[175,'+0.74']]){
   await page.evaluate(n=>vehicle.sample(11,n,-1,40),map);await page.waitForTimeout(65);
   assert.equal(await boost(),expected);assert.equal(await val('gas'),'48');
 }
 await page.evaluate(()=>vehicle.sample(51,-1,-1,30));await page.waitForTimeout(80);assert.equal(await boost(),'—');
 await page.evaluate(()=>{vehicle.sample(51,101,-1,30);vehicle.sample(11,175,-1,30)});
 await page.waitForTimeout(2300);assert.equal(await boost(),'—');
 assert.equal(await val('gear'),'—');assert.equal(await val('gas'),'—');assert.equal(await val('speed'),'—');
 await click('connect');
 assert.equal(await page.locator('#status').innerText(),'연결 대기');
 assert.deepEqual(errors,[]);
 console.log('PASS: packaged dashboard, demo, pause, gear/ratio, layout storage and extremes, 3 viewports, replay/seek, manual extremes, reset, mock live/fallback/stale/disconnect');
 }finally{await browser.close()}
})().catch(e=>{console.error(e);process.exit(1)});
