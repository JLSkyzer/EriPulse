'use strict';
const EriMainThread=(()=>{
 const T={fr:{title:'Thread principal · échantillonnage ciblé',none:'Aucune mesure ciblée dans ce rapport.',scope:'Observations murales, y compris les attentes. Ce ne sont pas des durées CPU. Les coûts couvrent la récupération et l’encodage des piles, pas tout le diagnostic.',hz:'Cadence effective',rows:'Observations retenues',attempts:'Tentatives',lost:'Observations absentes',stackLost:'Piles omises',depth:'Profondeur potentiellement limitée',names:'Noms de frame omis',cpu:'CPU de sonde',wall:'Temps mural de sonde',alloc:'Allocations de sonde',start:'Début (s)',end:'Fin (s)',state:'État',stack:'Pile (feuille en premier)',older:'Précédent',newer:'Suivant',inflight:'Sonde en cours à l’arrêt',empty:'Pile indisponible',page:'Page'},en:{title:'Main thread · targeted sampling',none:'No targeted measurement in this report.',scope:'Wall-clock observations, including waiting. These are not CPU durations. Probe costs cover stack retrieval and encoding, not full diagnostic overhead.',hz:'Effective cadence',rows:'Retained observations',attempts:'Attempts',lost:'Missing observations',stackLost:'Omitted stacks',depth:'Potentially limited depth',names:'Omitted frame names',cpu:'Probe CPU',wall:'Probe wall time',alloc:'Probe allocations',start:'Start (s)',end:'End (s)',state:'State',stack:'Stack (leaf first)',older:'Previous',newer:'Next',inflight:'Probe in flight at stop',empty:'Stack unavailable',page:'Page'}};
 const int=v=>Number.isSafeInteger(v)&&v>=0;
 const num=v=>Number.isFinite(v)&&v>=0;
 const $=id=>document.getElementById(id);
 const states=new Set(['NEW','RUNNABLE','BLOCKED','WAITING','TIMED_WAITING','TERMINATED']);
 const countKeys=['attempts','retained','missingThread','failed','rowsOmitted','stackBudgetOmitted','possiblyDepthLimited','frameNamesOmitted','probeCpuMeasuredRows','probeAllocationMeasuredRows'];
 let report,language='fr',page=0;const limit=50;
 function validate(d){
  const m=d.mainThreadSampling;if(m==null)return;
  if(typeof m!=='object'||Array.isArray(m)||!['NO_TARGET_REGISTERED','NO_OBSERVATIONS','PARTIAL_TARGETED_WALL_STACKS','CAPTURED_TARGETED_WALL_STACKS'].includes(m.status)||m.role!==(d.side==='SERVER'?'SERVER_MAIN':'RENDER_MAIN')||m.requestedPeriodMs!==100||m.depthLimit!==128||typeof m.inFlightAtStop!=='boolean'||countKeys.some(k=>!int(m[k]))||m.attempts!==m.retained+m.missingThread+m.failed+m.rowsOmitted||m.stackBudgetOmitted>m.retained||m.retained>6000||m.probeCpuMeasuredRows>m.attempts||m.probeAllocationMeasuredRows>m.attempts||!int(m.probeWallNsTotal)||!int(m.maxProbeNs)||m.maxProbeNs>m.probeWallNsTotal||['effectiveHz','firstAtMs','lastAtMs','probeCpuNsTotal','probeAllocatedBytesTotal'].some(k=>m[k]!==null&&!num(m[k])))throw Error('main-thread evidence');
  if(!Array.isArray(m.stacksLeafFirst)||m.stacksLeafFirst.length>2048||!Array.isArray(m.rows)||m.rows.length!==m.retained)throw Error('main-thread bounds');
  let chars=0;for(const stack of m.stacksLeafFirst){if(!Array.isArray(stack)||stack.length>128||stack.some(f=>typeof f!=='string'||f.length>1024))throw Error('main-thread stack');chars+=stack.reduce((n,f)=>n+f.length,0);if(chars>2000000)throw Error('main-thread stack budget')}
  let prev=-1,omitted=0;for(const row of m.rows){if(!Array.isArray(row)||row.length!==5||!num(row[0])||!num(row[1])||row[0]<prev||row[1]<row[0]||!int(row[2])||row[2]===0||!states.has(row[3])||!Number.isInteger(row[4])||row[4]<-1||row[4]>=m.stacksLeafFirst.length)throw Error('main-thread row');prev=row[0];if(row[4]===-1)omitted++}
  if(omitted!==m.stackBudgetOmitted)throw Error('main-thread omissions');
 }
 const f=(v,d=2)=>Number.isFinite(v)?v.toFixed(d):'—';
 function tile(name,value){const el=document.createElement('div');el.className='card';const l=document.createElement('span'),v=document.createElement('strong');l.textContent=name;v.textContent=value;el.append(l,v);return el}
 function show(){
  const m=report?.mainThreadSampling,l=T[language];$('mainThreadTitle').textContent=l.title;$('mainThreadHint').textContent=l.scope;$('mainThreadStatus').textContent=m?m.role+' · '+m.status+(m.inFlightAtStop?' · '+l.inflight:''):l.none;
  const cards=$('mainThreadCards'),body=$('mainThreadRows'),head=$('mainThreadHead');cards.replaceChildren();body.replaceChildren();head.replaceChildren();
  $('mainThreadContent').hidden=!m;if(!m)return;
  for(const [name,v] of [[l.hz,f(m.effectiveHz)+' Hz'],[l.rows,m.retained],[l.attempts,m.attempts],[l.lost,m.attempts-m.retained],[l.stackLost,m.stackBudgetOmitted],[l.depth,m.possiblyDepthLimited],[l.names,m.frameNamesOmitted],[l.cpu,f(m.probeCpuNsTotal===null?null:m.probeCpuNsTotal/1e6)+' ms'],[l.wall,f(m.probeWallNsTotal/1e6)+' ms'],[l.alloc,f(m.probeAllocatedBytesTotal===null?null:m.probeAllocatedBytesTotal/1048576)+' MiB']])cards.append(tile(name,String(v)));
  for(const name of [l.start,l.end,l.state,l.stack]){const th=document.createElement('th');th.textContent=name;head.append(th)}
  const pages=Math.max(1,Math.ceil(m.rows.length/limit));page=Math.max(0,Math.min(page,pages-1));
  for(const r of m.rows.slice(page*limit,(page+1)*limit)){const tr=document.createElement('tr');for(const v of [f(r[0]/1000,3),f(r[1]/1000,3),r[3]]){let td=document.createElement('td');td.textContent=v;tr.append(td)}let td=document.createElement('td');const stack=m.stacksLeafFirst[r[4]];if(!stack)td.textContent=l.empty;else{let details=document.createElement('details'),summary=document.createElement('summary'),pre=document.createElement('pre');summary.textContent=stack[0]||l.empty;pre.textContent=stack.join('\n');details.append(summary,pre);td.append(details)}tr.append(td);body.append(tr)}
  $('mainThreadPrev').textContent=l.older;$('mainThreadNext').textContent=l.newer;$('mainThreadPrev').disabled=page===0;$('mainThreadNext').disabled=page+1>=pages;$('mainThreadPage').textContent=l.page+' '+(page+1)+' / '+pages;
 }
 function init(){$('mainThreadPrev').addEventListener('click',()=>{page--;show()});$('mainThreadNext').addEventListener('click',()=>{page++;show()})}
 function render(d,lang){if(report!==d)page=0;report=d;language=lang;show()}
 function summary(d){const m=d.mainThreadSampling;return m?['## Targeted main thread',m.role+' '+m.status,'effective_hz: '+(m.effectiveHz??'UNAVAILABLE'),'retained: '+m.retained+'/'+m.attempts,'stack_omitted: '+m.stackBudgetOmitted,'possibly_depth_limited: '+m.possiblyDepthLimited,'frame_names_omitted: '+m.frameNamesOmitted,'probe_cpu_ns: '+(m.probeCpuNsTotal??'UNAVAILABLE'),'Wall-clock observations, not CPU duration.']:[]}
 return {validate,init,render,summary};
})();
