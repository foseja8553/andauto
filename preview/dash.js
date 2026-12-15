'use strict';
const $ = id => document.getElementById(id);
const phone = window.Pitwall;
const empty = () => ({speed:-1, gear:-1, ratio:null, rpm:-1, gas:-1, brake:-1, boost:null, pid:0});
let mode = 'waiting', paused = false, values = empty(), peak = -1, elapsed = 0;
let history = [], windowSeconds = 20, nextSample = 0, lastTime = performance.now();
let replay = null, playing = false, frame = 0, plotDirty = true, messageTimer;
const mutedMotion = matchMedia('(prefers-reduced-motion: reduce)');
const bars = {rpm:0, gas:0, brake:0};
let boostBar = 0;
const pressure = {map:null, baro:null, mapAt:0, baroAt:0};
function relativePressure(now) {
  if (!(pressure.map > 0 && pressure.baro > 0)) return null;
  if (now-pressure.mapAt > 2200 || now-pressure.baroAt > 35000) return null;
  return (pressure.map-pressure.baro)/100;
}
function boostLabel(value) {
  if (value === null) return '—';
  const rounded = Math.round(value*100)/100;
  return (rounded > 0 ? '+' : '') + rounded.toFixed(2);
}
const sizes = {speed:3, gear:1, rpm:5, gas:3, brake:3};
const digits = {};
for (const id of Object.keys(sizes)) {
  digits[id] = Array.from({length:sizes[id]}, () => {
    const span = document.createElement('span');
    span.className = 'digit';
    return span;
  });
}
for (let i=0; i<=40; i++) {
  const tick = document.createElement('span');
  if (i%5===0) {
    const number = document.createElement('b');
    number.textContent = i/5;
    tick.appendChild(number);
  }
  $('ticks').appendChild(tick);
}
function notice(message) {
  clearTimeout(messageTimer);
  $('notice').textContent = message;
  $('notice').hidden = false;
  messageTimer = setTimeout(() => $('notice').hidden = true, 3800);
}
function readout(id, value) {
  const node = $(id);
  const label = value < 0 ? (id==='brake' && mode==='live' ? '미지원' : '—') : String(Math.round(value));
  if (node.dataset.value===label) return;
  const animate = node.dataset.value && !node.classList.contains('missing') && !mutedMotion.matches;
  node.dataset.value = label;
  node.classList.toggle('missing', value < 0);
  if (value < 0) { node.textContent = label; return; }
  if (node.firstChild!==digits[id][0]) {
    node.textContent = '';
    for (const span of digits[id]) node.appendChild(span);
  }
  const padded = label.padStart(sizes[id],' ');
  digits[id].forEach((span,index) => {
    const char = padded[index].trim();
    if (span.textContent===char) return;
    span.textContent = char;
    if (animate && char && span.animate) {
      span.animate([{opacity:.76, transform:'translateY(.026em)'},{opacity:1,transform:'translateY(0)'}],
        {duration:90,easing:'ease-out'});
    }
  });
}
// A repeatable 24 s driving cycle with acceleration, shifts, coasting and braking.
const cycle = [
  [0,64,2200,28,0],[1.3,74,3200,72,0],[3,99,4820,94,0],[3.35,101,3400,34,0],
  [4.2,110,3930,77,0],[5.9,128,5050,85,0],[6.4,131,4950,0,0],[7,119,4480,0,52],
  [8.1,83,3000,0,78],[8.9,70,2700,0,0],[9.7,72,2840,20,0],[10.9,85,3650,61,0],
  [11.6,94,4140,47,0],[12.9,112,5070,89,0],[13.4,115,3400,23,0],[14.8,124,4100,76,0],
  [16,138,5120,100,0],[16.7,140,4850,0,0],[17.2,132,4500,0,32],[18.2,100,3300,0,66],
  [19,90,3180,0,0],[20.1,94,3500,53,0],[20.8,98,3700,0,0],[22,72,2450,0,58],
  [22.9,62,2110,0,0],[24,64,2200,28,0]
];
function simulation(time) {
  const t = ((time/1000)%24+24)%24;
  const end = cycle.findIndex(row => row[0]>t);
  const a = cycle[end-1], b = cycle[end];
  const u = (t-a[0])/(b[0]-a[0]);
  const at = i => a[i]+(b[i]-a[i])*u*u*(3-2*u);
  // Synthetic gauge pressure for the demo cycle only.
  const boost = -0.58 + 1.82 * at(3)/100 * Math.min(1,at(2)/3400);
  // Discrete demo shifts. No RPM-based inference on the live connection.
  const gear = t < 3.2 ? 3 : t < 8.7 ? 4 : t < 13.15 ? 3 : t < 16.6 ? 4 : t < 18.6 ? 5 : t < 21.7 ? 4 : 3;
  return {gear,ratio:null,speed:at(1),rpm:at(2),gas:at(3),brake:at(4),boost,pid:73};
}
function capture(t, data) {
  if (data.rpm>=0) peak = Math.max(peak,Math.round(data.rpm));
  history.push({...data,t,peak});
  while (history.length && history[0].t < t-30000) history.shift();
  plotDirty = true;
}
function label(id, value) {
  if ($(id).textContent!==value) $(id).textContent = value;
}
const widthSettings = [$('speedWidth'), $('gearWidth')];
function applyWidths() {
  const [speed,gear] = widthSettings.map(input=>input.valueAsNumber);
  const style = document.documentElement.style;
  style.setProperty('--speed',speed);
  style.setProperty('--gear',gear);
  const stacked=matchMedia('(max-width:560px) and (orientation:portrait)').matches;
  const share=Math.round(100*speed/(speed+gear));
  label('speedPct',(stacked ? share : speed)+'%');
  label('gearPct',(stacked ? 100-share : gear)+'%');
  label('pedalPct',(100-speed-gear)+'%');
}
function saveWidths() {
  try {
    localStorage.setItem('pitwall.widths',JSON.stringify(widthSettings.map(input=>input.valueAsNumber)));
  } catch { notice('이 기기에서는 화면 비율이 이번 실행에만 적용됩니다.'); }
}
try {
  const saved=JSON.parse(localStorage.getItem('pitwall.widths'));
  if(Array.isArray(saved) && saved.length===2 && saved.every(Number.isInteger)) {
    widthSettings.forEach((input,i)=>input.value=saved[i]);
  }
} catch { /* Local file storage may be disabled. */ }
applyWidths();
for(const input of widthSettings) {
  input.oninput=applyWidths;
  input.onchange=saveWidths;
}
$('defaults').onclick=()=>{
  for(const input of widthSettings) input.value=input.defaultValue;
  applyWidths(); saveWidths();
};
function showLayout(open) {
  $('layoutPanel').hidden=!open;
  $('layout').setAttribute('aria-expanded',String(open));
  if(open) {
    if(replay) leaveReview();
    $('controls').hidden=true;
    $('layoutPanel').scrollIntoView({block:'nearest'});
  }
}
$('layout').onclick=()=>showLayout($('layoutPanel').hidden);
$('done').onclick=()=>showLayout(false);
function controls() {
  const live = mode==='live' || mode==='connecting';
  const status = {demo:paused?'데모 정지':'데모 주행',manual:'직접 조작',waiting:'연결 대기',connecting:'연결 중',live:'OBD 연결됨'};
  document.body.dataset.mode = replay ? 'review' : mode;
  label('status',replay?'기록 재생':status[mode]);
  $('connect').lastElementChild.textContent = live?'연결 해제':'OBD 연결';
  $('play').hidden = $('manual').hidden = live;
  const running = mode==='demo' && !paused;
  $('playIcon').setAttribute('d',running?'M5 4h5v16H5zM14 4h5v16h-5z':'M7 4v16l13-8Z');
  $('play').lastElementChild.textContent = running?'일시정지':paused?'계속 재생':'데모 시작';
  $('reset').title = live?'최고 회전수와 기록 초기화':'초기화';
  $('reset').setAttribute('aria-label',$('reset').title);
  $('review').disabled = history.length<2;
  $('replay').hidden = !replay;
  document.querySelector('footer').style.visibility = replay?'hidden':'visible';
  $('detail').textContent = '';
  if (replay) $('controls').hidden = true;
}
function setMode(next) {
  showLayout(false);
  mode = next;
  if (next==='live') updated.validGas=0;
  paused = playing = false;
  replay = null;
  $('controls').hidden = true;
  $('notice').hidden = true;
  elapsed = nextSample = 0;
  peak = -1;
  history = [];
  values = empty();
  pressure.map = pressure.baro = null;
  if (mode==='demo') {
    for(let t=-30000;t<=0;t+=50) capture(t,simulation(t));
    values=simulation(0);
    nextSample=50;
  }
  lastTime = performance.now();
  plotDirty = true;
  controls();
  render(0,true);
  wake();
}
let lastGear, lastRatio, lastGearMode;
function renderGear({gear,ratio}) {
  if (gear===lastGear && ratio===lastRatio && lastGearMode===mode) return;
  lastGear=gear;
  lastRatio=ratio;
  lastGearMode=mode;
  const ratioOnly=ratio!==null && gear<0;
  label('gearLabel',ratioOnly?'기어비':'GEAR');
  $('gear').hidden=ratioOnly;
  $('steps').hidden=ratio!==null || gear<0;
  $('ratio').hidden=!$('steps').hidden;
  if (!$('steps').hidden) {
    for(const step of $('steps').children) step.classList.toggle('active',Number(step.textContent)===gear);
  } else {
    label('ratio',ratio!==null ? ratio.toFixed(3)+' : 1' : mode==='live' ? '단수 정보 없음' : '');
  }
}
function render(dt,snap=false) {
  const data = replay ? replay.points[replay.index] : values;
  const throttle = data.pid===17;
  const relative = data.pid===90;
  label('gasLabel',throttle?'스로틀 위치':relative?'가속 페달 (상대값)':'가속 페달');
  label('gasKey',throttle?'스로틀':'가속');
  $('brakeKey').hidden = mode==='live' || mode==='connecting';
  const maximum = replay ? data.peak : peak;
  label('peak','최고 '+(maximum < 0 ? '—' : maximum)+' rpm');
  for (const id of Object.keys(sizes)) readout(id,data[id]);
  renderGear(data);
  label('boost',boostLabel(data.boost));
  const targetBoost = data.boost===null ? 0 : Math.max(-1,Math.min(2,data.boost));
  const changing = !snap && !mutedMotion.matches && data.boost!==null && Math.abs(targetBoost-boostBar)>.002;
  boostBar = changing ? boostBar+(targetBoost-boostBar)*(1-Math.exp(-dt/22)) : targetBoost;
  $('boostFill').style.transform = 'scaleX('+boostBar+')';
  let moving = changing;
  for (const id of Object.keys(bars)) {
    const target = Math.max(0,Math.min(1,data[id]/(id==='rpm'?8000:100)));
    const delta = target-bars[id];
    if (snap || mutedMotion.matches || data[id]<0 || Math.abs(delta)<.0005) bars[id]=target;
    else {
      bars[id]+=delta*(1-Math.exp(-dt/22));
      moving=true;
    }
    $(id==='rpm'?'rev':id+'Fill').style.transform='scaleX('+bars[id]+')';
  }
  if(plotDirty) drawPlot();
  if(moving) wake();
}
const canvas = $('trace'), ctx = canvas.getContext('2d');
function drawPlot() {
  plotDirty=false;
  const w=canvas.clientWidth,h=canvas.clientHeight;
  if(!w || !h) return;
  const ratio = Math.min(devicePixelRatio||1,2);
  const width=Math.round(w*ratio), height=Math.round(h*ratio);
  if(canvas.width!==width || canvas.height!==height){canvas.width=width;canvas.height=height;}
  ctx.setTransform(ratio,0,0,ratio,0,0);
  ctx.clearRect(0,0,w,h);
  const left=33, right=w-6, bottom=h-19, top=7;
  const pts=replay?replay.points:history;
  const end=pts.length?pts[pts.length-1].t:0;
  const start=end-windowSeconds*1000;
  const x=t=>left+(t-start)/(end-start)*(right-left);
  const y=v=>bottom-(bottom-top)*v/100;
  ctx.font=(h<90?'10':'11')+'px system-ui';
  ctx.fillStyle='#949eaf';ctx.strokeStyle='#303642';ctx.lineWidth=1;
  for(const n of [100,50,0]) {
    ctx.textAlign='left';
    ctx.fillText(n+'%',0,y(n)+3);
    ctx.beginPath(); ctx.moveTo(left,y(n)); ctx.lineTo(right,y(n)); ctx.stroke();
  }
  const count=w<540?4:5;
  for(let i=0;i<=count;i++) {
    const px=left+i*(right-left)/count;
    ctx.textAlign=i===0?'left':i===count?'right':'center';
    ctx.fillText(i===count?(replay?'끝':'현재'):'−'+Number((windowSeconds*(1-i/count)).toFixed(1))+'s',px,h-3);
    ctx.beginPath();ctx.moveTo(px,top);ctx.lineTo(px,bottom);ctx.stroke();
  }
  $('empty').hidden = pts.length>0;
  if (!pts.length) return;
  ctx.save();
  ctx.beginPath();ctx.rect(left,0,right-left+5,bottom+2);ctx.clip();
  for(const [key,color] of [['gas','#3dd9a2'],['brake','#ff634e']]) {
    ctx.strokeStyle=color;ctx.lineWidth=2;ctx.lineJoin='round';
    const gradient=ctx.createLinearGradient(0,top,0,bottom);
    gradient.addColorStop(0,color+'50');gradient.addColorStop(1,color+'04');
    let first=null,last=null;
    function finish() {
      if(!last) return;
      ctx.stroke();ctx.lineTo(x(last.t),bottom);ctx.lineTo(x(first.t),bottom);
      ctx.closePath();ctx.fillStyle=gradient;ctx.fill();first=last=null;
    }
    for(const point of pts) {
      if(point.t<start-100) continue;
      if(point[key]<0 || (last && point.pid!==last.pid)) finish();
      if(point[key]<0) continue;
      if (!first) {first=point; ctx.beginPath();ctx.moveTo(x(point.t),y(point[key]));}
      else ctx.lineTo(x(point.t),y(point[key]));
      last=point;
    }
    finish();
    const p=pts[replay?replay.index:pts.length-1];
    if(p[key]>=0) {ctx.fillStyle=color;ctx.beginPath();ctx.arc(x(p.t),y(p[key]),3,0,Math.PI*2);ctx.fill();}
  }
  if(replay) {
    const px=x(pts[replay.index].t);
    ctx.strokeStyle='#fff';ctx.lineWidth=1;ctx.beginPath();ctx.moveTo(px,0);ctx.lineTo(px,bottom);ctx.stroke();
  }
  ctx.restore();
}
function wake() {
  if(!frame) frame=requestAnimationFrame(tick);
}
function tick(now) {
  frame=0;
  const dt=Math.max(0,now-lastTime);
  lastTime=now;
  if (mode==='live' || (!replay && ((mode==='demo' && !paused) || mode==='manual'))) {
    elapsed+=dt;
    if(mode==='demo') values=simulation(elapsed);
    if(mode==='live') {
      values.boost=relativePressure(now);
      if(now-updated.gear>2200) {
        values.gear=-1;
        values.ratio=null;
      }
      for(const id of ['gas','rpm','speed']) if(now-updated[id]>2200) values[id]=-1;
    }
    if(elapsed>=nextSample) {
      capture(elapsed,values);
      nextSample=elapsed+48;
      $('review').disabled=history.length<2;
    }
    wake();
  }
  if (playing && replay) {
    replay.time+=dt;
    const points=replay.points;
    while(replay.index<points.length-1 && points[replay.index+1].t<=replay.time) replay.index++;
    if (replay.index===points.length-1) playing=false;
    updateSeek();
    if (playing) wake();
  }
  render(dt);
}
function updateSeek() {
  const point=replay.points[replay.index];
  $('seek').value=replay.index;
  label('position',((point.t-replay.points[0].t)/1000).toFixed(1)+' 초');
  label('resume',playing?'일시정지':'재생');
  plotDirty=true;
}
$('review').onclick=()=>{
  if(history.length<2) return;
  const cutoff=history[history.length-1].t-windowSeconds*1000;
  const points=history.filter(p=>p.t>=cutoff);
  replay={points,index:0,time:points[0].t};
  $('seek').max=points.length-1;
  controls(); updateSeek(); render(0,true);
};
$('seek').oninput=()=>{
  playing=false;
  replay.index=Number($('seek').value);
  replay.time=replay.points[replay.index].t;
  updateSeek();render(0,true);
};
$('resume').onclick=()=>{
  if(replay.index===replay.points.length-1) {
    replay.index=0; replay.time=replay.points[0].t;
  }
  playing=!playing;lastTime=performance.now();updateSeek();wake();
};
function leaveReview() {
  replay=null;playing=false;plotDirty=true;lastTime=performance.now();wake();
  controls();render(0,true);
}
$('back').onclick=leaveReview;
for(const button of $('windows').children) button.onclick=()=>{
  if(replay) leaveReview();
  windowSeconds=Number(button.dataset.time);
  for(const item of $('windows').children) item.setAttribute('aria-pressed',item===button);
  drawPlot();
};
$('play').onclick=()=>{
  if(mode!=='demo') return setMode('demo');
  paused=!paused;lastTime=performance.now();controls();wake();
};
$('reset').onclick=()=>{
  if (mode==='live') {
    history=[]; peak=-1; nextSample=elapsed; controls();drawPlot();wake();
  } else if(mode==='connecting') Pitwall.disconnect();
  else setMode('waiting');
};
const sliders={};
for (const [key,name,max,unit] of [['speed','속도',255,'km/h'],['gear','기어',6,'단'],['rpm','회전수',8000,'rpm'],['gas','가속',100,'%'],['brake','제동',100,'%'],['boost','터보압',2,'bar']]) {
  const field=document.createElement('div');
  field.innerHTML='<label for="set-'+key+'">'+name+'<output></output></label><input id="set-'+key+'" type="range" min="0" max="'+max+'">';
  $('sliders').appendChild(field);
  const input=field.querySelector('input');
  if(key==='gear') input.min=1;
  if(key==='boost') {
    input.min=-1;
    input.step=0.01;
  }
  sliders[key]=n=>{
    input.value=n;
    const display = key==='boost' ? boostLabel(Number(input.value)) : input.value;
    field.querySelector('output').textContent=display+' '+unit;
  };
  input.oninput=()=>{
    values[key]=Number(input.value);
    sliders[key](values[key]);
    if ((key==='brake'||key==='gas') && values[key]>0) {
      const other=key==='gas'?'brake':'gas';
      values[other]=0;sliders[other](0);
    }
    wake();
  };
}
$('manual').onclick=()=>{
  const current=values;
  if(mode!=='manual') setMode('manual');
  for(const key of Object.keys(sliders)) {
    values[key]=key==='boost' ? Math.round((current.boost || 0)*100)/100 : Math.max(key==='gear'?1:0,Math.round(current[key]));
    sliders[key](values[key]);
  }
  values.pid=73;
  $('controls').hidden=false;
  $('controls').scrollIntoView({block:'nearest'});
  wake();
};
$('close').onclick=()=>$('controls').hidden=true;
$('full').hidden=!!phone || !document.fullscreenEnabled;
$('full').onclick=async()=>{
  try {if(document.fullscreenElement) await document.exitFullscreen();else await document.documentElement.requestFullscreen();}
  catch {notice('이 브라우저에서 전체 화면을 열 수 없습니다.');}
};
$('connect').onclick=()=>{
  if(!phone) return notice('OBD 연결은 안드로이드 앱에서 사용할 수 있습니다.');
  if(replay) leaveReview();
  if(mode==='live'||mode==='connecting') phone.disconnect();else phone.choose();
};
const updated={};
window.vehicle={
  state(next,message) {
    setMode(next);
    if(message) notice(message);
  },
  sample(pid,value,hz,ms) {
    if (mode==='connecting' && value>=0) setMode('live');
    if(mode!=='live') return;
    if(pid===0xa4) {
      updated.gear=performance.now();
      const gear=value>>16, ratio=value & 0xffff;
      values.gear=gear>=1 && gear<=6 ? gear : -1;
      values.ratio=value>0 && ratio>0 && ratio<65535 ? ratio/1000 : null;
      wake();
      return;
    }
    if(pid===0x0b || pid===0x33) {
      const field=pid===0x0b ? 'map' : 'baro';
      pressure[field]=value>0 ? value : null;
      pressure[field+'At']=performance.now();
      if(field==='baro' && value<=0) pressure.map=null;
      wake();
      return;
    }
    const key=pid===12?'rpm':pid===13?'speed':'gas';
    updated[key]=performance.now();
    values[key]=value;
    if(key==='gas') {
      values.pid=pid;
      if (value>=0) updated.validGas=updated.gas;
    }
    if(hz>=0) label('detail',hz.toFixed(1)+' Hz  ·  '+ms+' ms');
    if(values.gas<0 && (key!=='gas' || !updated.validGas)) label('detail','가속 신호 대기');
    wake();
  },
  notice
};
window.addEventListener('resize',()=>{applyWidths(); drawPlot();});
document.addEventListener('keydown',event=>{
  if(event.key==='Escape') {
    showLayout(false);
    if(replay) leaveReview();
    $('controls').hidden=true;
  }
});
setMode(phone?'waiting':'demo');
