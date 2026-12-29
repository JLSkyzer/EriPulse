'use strict';
const EriWork=(()=>{
 const T={fr:{title:'Temps par type de travail',none:'Mesure détaillée non disponible dans ce rapport.',scope:'Durées murales des appels terminés, imbriquées : elles ne s’additionnent pas comme du CPU exclusif. Les fonctions de datapack mesurées sont les racines (appels imbriqués inclus), pas toutes leurs fonctions internes. Les chunks utilisent leur origine en coordonnées de blocs. Les écouteurs mesurés concernent seulement les dispatchs Forge de tick/rendu sélectionnés ; une identité non résolue est explicitement indiquée. Les callbacks mixin ne sont pas instrumentés par cette sonde.',started:'Appels commencés',completed:'Terminés',abandoned:'Abandonnés',inflight:'En cours à l’arrêt',types:'Par type',positions:'Par position',spikes:'Appels individuels les plus longs',count:'Nombre',total:'Total (ms)',max:'Max (ms)',omitted:'Type hors budget',positionOmitted:'Position hors budget',noPosition:'Sans position',kind:{ENTITY_TICK:'Entités',BLOCK_ENTITY_TICK:'Bloc-entités',CHUNK_TICK:'Chunks',DATAPACK_FUNCTION:'Fonctions de datapack',EVENT_LISTENER:'Écouteurs',MIXIN_CALLBACK:'Mixins'},name:'Identifiant',position:'Position',time:'Instant (s)',duration:'Durée (ms)',prev:'Précédent',next:'Suivant',page:'Page'},en:{title:'Work timings by type',none:'Detailed timings not available in this report.',scope:'Completed invocation wall times can overlap: not additive exclusive CPU time. Datapack function timings cover root calls including nested work, not individual nested functions. Chunk positions use block-coordinate origins. Listener timings cover only selected Forge tick/render dispatches; unresolved identity is explicit. Mixin callbacks are not instrumented by this probe.',started:'Started calls',completed:'Completed',abandoned:'Abandoned',inflight:'In flight at stop',types:'By type',positions:'By position',spikes:'Longest individual calls',count:'Count',total:'Total (ms)',max:'Max (ms)',omitted:'Type over budget',positionOmitted:'Position over budget',noPosition:'No position',kind:{ENTITY_TICK:'Entities', BLOCK_ENTITY_TICK:'Block entities',CHUNK_TICK:'Chunks',DATAPACK_FUNCTION:'Datapack functions',EVENT_LISTENER:'Listeners',MIXIN_CALLBACK:'Mixins'},name:'Identifier',position:'Position',time:'Time (s)',duration:'Duration (ms)',prev:'Previous',next:'Next',page:'Page'}};
 const int=n=>Number.isSafeInteger(n)&&n>=0,coord=n=>Number.isSafeInteger(n)&&Math.abs(n)<=34000000,str=(s,n)=>typeof s==='string'&&s.length<=n,arr=(x,n)=>Array.isArray(x)&&x.length<=n,keys=['ENTITY_TICK','BLOCK_ENTITY_TICK','CHUNK_TICK','DATAPACK_FUNCTION','EVENT_LISTENER','MIXIN_CALLBACK'];
 function counter(x){return x&&int(x.count)&&int(x.wallNs)&&int(x.maxNs)&&x.maxNs<=x.wallNs&&(x.count!==0||x.wallNs===0&&x.maxNs===0)}
 function position(x){return x&&str(x.dimension,256)&&coord(x.x)&&coord(x.y)&&coord(x.z)}
 function validate(d){
  let w=d.workTiming;if(w==null)return;
  if(!['started','completed','abandoned','inFlightAtStop'].every(k=>int(w[k]))||w.started!==w.completed+w.abandoned+w.inFlightAtStop)throw Error('work invocation conservation');
  let t=w.timing;if(!t||t.typeLimitPerKind!==2048||t.positionLimitPerKind!==4096||t.spikeLimitPerKind!==100||!int(t.invalid)||!int(t.unmatched)||!arr(t.kinds,6))throw Error('work limits');
  let seen=new Set(),calls=0;
  for(const k of t.kinds){if(!keys.includes(k.kind)||seen.has(k.kind)||!counter(k.total)||!counter(k.omittedType)||!counter(k.omittedPosition)||!counter(k.noPosition)||!arr(k.types,2048)||!arr(k.positions,4096)||!arr(k.topIndividualCalls,100))throw Error('work kind');seen.add(k.kind);
   let count=k.omittedType.count,wall=k.omittedType.wallNs,pc=k.omittedPosition.count+k.noPosition.count,pw=k.omittedPosition.wallNs+k.noPosition.wallNs;
   for(const v of k.types){if(!str(v.id,1024)||!counter(v.timing))throw Error('work type');count+=v.timing.count;wall+=v.timing.wallNs;}
   for(const v of k.positions){if(!position(v.position)||!counter(v.timing))throw Error('work position');pc+=v.timing.count;pw+=v.timing.wallNs;}
   if(count!==k.total.count||pc!==count||wall!==k.total.wallNs||pw!==wall)throw Error('work totals');
   for(const v of k.topIndividualCalls){if(!str(v.id,1024)||!(v.position===null||position(v.position))||!int(v.atMs)||!int(v.wallNs)||v.wallNs>k.total.maxNs)throw Error('work spike');}
   calls+=count;
  }
  if(calls+t.invalid!==w.completed||t.unmatched!==w.abandoned)throw Error('work capture totals');
 }
 const $=id=>document.getElementById(id),fmt=n=>Number.isFinite(n)?(n/1e6).toFixed(3):'—',pos=x=>x?x.dimension+' · '+x.x+' '+x.y+' '+x.z:'—';
 function text(tag,v){let a=document.createElement(tag);a.textContent=String(v??'—');return a}
 function row(dest,vals){let tr=document.createElement('tr');for(const v of vals)tr.append(text('td',v));dest.append(tr)}
 let report,language='fr',kindIndex=0,pt=0,pp=0;const limit=50;
 function show(){let l=T[language],w=report?.workTiming;$('workTitle').textContent=l.title;$('workHint').textContent=l.scope;$('workStatus').textContent=w?w.timing.scope:l.none;$('workContent').hidden=!w;if(!w)return;
  for(const id of ['workCards','workTypeRows','workPosRows','workSpikeRows'])$(id).replaceChildren();
  $('workTypesTitle').textContent=l.types;$('workPositionsTitle').textContent=l.positions;$('workSpikesTitle').textContent=l.spikes;
  for(const [name,v] of [[l.started,w.started],[l.completed,w.completed],[l.abandoned,w.abandoned],[l.inflight,w.inFlightAtStop]]){let card=document.createElement('div');card.className='card';card.append(text('span',name),text('strong',v));$('workCards').append(card);}
  const kinds=w.timing.kinds,sel=$('workKind');sel.replaceChildren(...kinds.map((k,i)=>{let o=text('option',l.kind[k.kind]);o.value=i;return o}));kindIndex=Math.max(0,Math.min(kindIndex,kinds.length-1));sel.value=kindIndex;
  $('workTypeHeader').replaceChildren(...[l.name,l.count,l.total,l.max].map(x=>text('th',x)));
  $('workPosHeader').replaceChildren(...[l.position,l.count,l.total,l.max].map(x=>text('th',x)));
  $('workSpikeHeader').replaceChildren(...[l.name,l.position,l.time,l.duration].map(x=>text('th',x)));
  let k=kinds[kindIndex];if(!k){$('workTotals').textContent='—';return;}
  $('workTotals').textContent=l.count+' '+k.total.count+' · '+l.total+' '+fmt(k.total.wallNs)+' · '+l.omitted+' '+k.omittedType.count+' · '+l.positionOmitted+' '+k.omittedPosition.count+' · '+l.noPosition+' '+k.noPosition.count;
  let tp=Math.max(1,Math.ceil(k.types.length/limit)),ppages=Math.max(1,Math.ceil(k.positions.length/limit));pt=Math.min(pt,tp-1);pp=Math.min(pp,ppages-1);
  for(const v of k.types.slice(pt*limit,(pt+1)*limit))row($('workTypeRows'),[v.id,v.timing.count,fmt(v.timing.wallNs),fmt(v.timing.maxNs)]);
  for(const v of k.positions.slice(pp*limit,(pp+1)*limit))row($('workPosRows'),[pos(v.position),v.timing.count,fmt(v.timing.wallNs),fmt(v.timing.maxNs)]);
  for(const v of k.topIndividualCalls)row($('workSpikeRows'),[v.id,pos(v.position),(v.atMs/1000).toFixed(3),fmt(v.wallNs)]);
  for(const [prefix,index,pages] of [['workType',pt,tp],['workPos',pp,ppages]]){$(prefix+'Prev').textContent=l.prev;$(prefix+'Next').textContent=l.next;$(prefix+'Prev').disabled=index===0;$(prefix+'Next').disabled=index+1>=pages;$(prefix+'Page').textContent=l.page+' '+(index+1)+' / '+pages;}
 }
 function render(d,l){if(d!==report){kindIndex=pt=pp=0;}report=d;language=l;show()}
 function init(){$('workKind').addEventListener('change',()=>{kindIndex=Number($('workKind').value);pt=pp=0;show()});$('workTypePrev').addEventListener('click',()=>{pt--;show()});$('workTypeNext').addEventListener('click',()=>{pt++;show()});$('workPosPrev').addEventListener('click',()=>{pp--;show()});$('workPosNext').addEventListener('click',()=>{pp++;show()})}
 return {validate,init,render};
})();
