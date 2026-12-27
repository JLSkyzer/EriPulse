const EriFrameQuality=(()=>{
 const text={fr:{title:'Fluidité sur toute la capture',hint:'Intervalles entre débuts de rendu Forge, pas FPS affichés. 1 % low : inverse de la moyenne des 1 % d’intervalles les plus longs. 0,1 % nécessite au moins 1 000 mesures.',absent:'Indisponible dans ce rapport',frames:'Intervalles observés',mean:'FPS moyen équivalent',p99:'P99 intervalle (ms)',low:'1 % low (FPS)',point:'0,1 % low (FPS)',over33:'Au-delà de 33,33 ms',over50:'Au-delà de 50 ms',over100:'Au-delà de 100 ms',tail:'Intervalles retenus'},en:{title:'Capture-wide frame quality',hint:'Forge render-start intervals, not display FPS. 1% low is the reciprocal of the mean of the slowest 1% intervals. 0.1% requires at least 1,000 observations.',absent:'Unavailable in this report',frames:'Observed intervals',mean:'Equivalent mean FPS',p99:'P99 interval (ms)',low:'1% low (FPS)',point:'0.1% low (FPS)',over33:'Over 33.33 ms',over50:'Over 50 ms',over100:'Over 100 ms',tail:'Retained intervals'}};
 const int=v=>Number.isSafeInteger(v)&&v>=0;
 const num=v=>v===null||(Number.isFinite(v)&&v>=0);
 function validate(x,side){
  if(x==null)return;
  if(side!=='CLIENT'||typeof x!=='object'||Array.isArray(x))throw Error('frame quality side');
  if(!['NO_FRAME_INTERVALS','INSUFFICIENT_FOR_ONE_PERCENT','TAIL_CAP_EXCEEDED','CAPTURED_EXACT_TAIL'].includes(x.status))throw Error('frame quality status');
  for(const k of ['observedFrames','tailRetained','slowOver33ms','slowOver50ms','slowOver100ms'])if(!int(x[k]))throw Error('frame count');
  if(x.tailRetained>Math.min(x.observedFrames,50001)||x.slowOver33ms>x.observedFrames||x.slowOver50ms>x.slowOver33ms||x.slowOver100ms>x.slowOver50ms)throw Error('frame count bound');
  for(const k of ['meanIntervalMs','equivalentMeanFps','p99IntervalMs','worstOnePercentMeanMs','onePercentLowFps','pointOnePercentLowFps'])if(!num(x[k]))throw Error('frame time');
  for(const [k,min,den] of [['worstOnePercentCount',100,100],['worstPointOnePercentCount',1000,1000]])if(x[k]!==null&&(!int(x[k])||x.observedFrames<min||x[k]!==Math.ceil(x.observedFrames/den)||x[k]>x.tailRetained))throw Error('tail count');
  for(const [ms,fps] of [['meanIntervalMs','equivalentMeanFps'],['worstOnePercentMeanMs','onePercentLowFps']])if(x[ms]>0?(x[fps]===null||Math.abs(x[fps]-1000/x[ms])>1e-6*Math.max(1,x[fps])):x[fps]!==null)throw Error('fps reciprocal');
  if(x.worstOnePercentCount===null&&x.onePercentLowFps!==null||x.worstPointOnePercentCount===null&&x.pointOnePercentLowFps!==null)throw Error('unavailable tail');
 }
 function render(d,lang){
  const l=text[lang]||text.fr,p=document.getElementById('frameQualityPanel');p.hidden=d.side!=='CLIENT';
  document.getElementById('frameQualityTitle').textContent=l.title;document.getElementById('frameQualityHint').textContent=l.hint;
  const x=d.frameQuality,box=document.getElementById('frameQualityCards');box.replaceChildren();document.getElementById('frameQualityStatus').textContent=x?.status||l.absent;if(!x)return;
  for(const [k,v] of [['frames',x.observedFrames],['mean',x.equivalentMeanFps],['p99',x.p99IntervalMs],['low',x.onePercentLowFps],['point',x.pointOnePercentLowFps],['over33',x.slowOver33ms],['over50',x.slowOver50ms],['over100',x.slowOver100ms],['tail',x.tailRetained]]){
   const el=document.createElement('div'),label=document.createElement('span'),n=document.createElement('strong');el.className='card';label.textContent=l[k];n.textContent=v===null?'—':Number.isInteger(v)?String(v):v.toFixed(2);el.append(label,n);box.append(el);
  }
 }
 function summary(d){return d.side==='CLIENT'?['## Capture-wide frame intervals (not display FPS)',d.frameQuality?JSON.stringify(d.frameQuality,null,2):'UNAVAILABLE in this report']:[];}
 return {validate,render,summary};
})();