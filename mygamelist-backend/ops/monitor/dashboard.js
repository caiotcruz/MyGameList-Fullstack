'use strict';
const el=id=>document.getElementById(id);
const names={api:'API',web:'Site',db:'PostgreSQL',redis:'Redis',rabbit:'RabbitMQ',metrics:'Métricas',backup:'Backups'};
const date=ts=>new Date(ts*1000).toLocaleString('pt-BR',{day:'2-digit',month:'2-digit',hour:'2-digit',minute:'2-digit',second:'2-digit'});
const node=(tag,txt='',cls='')=>{const n=document.createElement(tag);n.textContent=txt;n.className=cls;return n;};
let last=new Set(),busy=false;
function banner(text,cls){
  el('banner').textContent=text;el('banner').className=cls;
}
function row(id,title,value,cls,detail){
  const item=node('div','','entry'),head=node('div','','row');
  head.append(node('b',title),node('span',value,cls));item.append(head);
  if(detail)item.append(node('div',detail));
  el(id).append(item);
}
function draw(d){
  el('dashboard').hidden=false;
  el('stamp').textContent='Coleta · '+date(d.time);
  const active=d.events.filter(e=>!e.end);
  const failed=Object.keys(names).filter(k=>!['OK','Desativado'].includes(d.states[k]));
  if(d.states.api!=='OK')banner('API indisponível · '+d.states.api,'bad');
  else if(failed.length)banner('API disponível · Verifique: '+failed.map(k=>names[k]).join(', '),'warn');
  else if(active.length)banner('API disponível · Há alertas em aberto','warn');
  else banner('Serviços monitorados disponíveis','ok');
  for(const id of ['services','timeline','traffic','incidents','errors'])el(id).replaceChildren();
  for(const [key,title] of Object.entries(names)){
    const value=d.states[key],cls=value==='OK'?'ok':value==='Desativado'?'':'bad';
    const card=node('div','','card'),label=node('span',value==='OK'?(key==='api'?d.latency+' ms':key==='backup'?'Em dia':'Disponível'):value,cls);
    label.prepend(node('i','',cls));card.append(node('b',title),label);el('services').append(card);
  }
  let total=0,ok=0;
  d.history.forEach(([count,success],i)=>{
    total+=count;ok+=success;
    const part=node('div','',!count?'':success===count?'ok':success?'warn':'bad');
    part.title=date(d.time-(48-i)*1800)+' → '+date(d.time-(47-i)*1800)+' · '+(count?success+'/'+count+' OK':'Sem dados');
    el('timeline').append(part);
  });
  el('uptime').textContent=(ok*100/total).toFixed(2).replace('.',',')+'%';
  el('samples').textContent=ok+' de '+total+' verificações bem-sucedidas';
  const m=d.metrics;
  const list=[['Requisições','requests'],['Erros 5xx','errors'],['Respostas 4xx','client'],['Limites 429','limited'],['Tempo médio','duration'],['Falhas de e-mail','mail']];
  for(const [name,key] of list){
    const value=m?.[key]||0,card=node('div',name,'card');
    const display=!m?'—':key==='duration'?(m.requests?Math.round(1000*value/m.requests)+' ms':'—'):value.toLocaleString('pt-BR');
    card.append(node('strong',display,value&&['errors','mail'].includes(key)?'bad':''));el('traffic').append(card);
  }
  for(const e of d.events){
    row('incidents',e.source+' · '+e.reason,e.end?'Encerrado':'Em aberto',e.end?'ok':'bad',date(e.start)+(e.end?' → '+date(e.end):''));
  }
  if(!d.events.length)row('incidents','Nenhum incidente registrado','','ok');
  const errors=Object.entries(m||{}).filter(([k,v])=>k.startsWith('error:')&&v).sort((a,b)=>b[1]-a[1]);
  for(const [key,n] of errors)row('errors',key.slice(6),n.toString(),'bad');
  if(!errors.length)row('errors',m?'Nenhum erro 5xx observado':'Aguardando métricas','','');
  const fresh=active.filter(e=>!last.has(e.source+e.start));
  last=new Set(active.map(e=>e.source+e.start));
  if(fresh.length && localStorage.getItem('alerts')==='yes' && window.Notification?.permission==='granted'){
    try{new Notification('MyGameList · Alerta',{body:fresh.map(e=>e.source+': '+e.reason).join(' · ')});}catch{}
  }
}
async function refresh(){
  if(busy)return;
  busy=true;
  try{
    const res=await fetch('/status',{cache:'no-store',signal:AbortSignal.timeout(5000)});
    const data=await res.json();
    if(data.starting){el('dashboard').hidden=true;banner('Aguardando primeira coleta…','');return;}
    if(data.failure || !data.time || Date.now()/1000-data.time>55)throw Error();
    draw(data);
  }catch{
    el('dashboard').hidden=true;banner('Monitor sem atualização. Verifique o terminal de coleta.','warn');
  }finally{busy=false;}
}
const notify=el('notify');
function updateButton(){notify.textContent=localStorage.getItem('alerts')==='yes'?'Desativar alertas':'Ativar alertas';}
notify.onclick=async()=>{
  const enable=localStorage.getItem('alerts')!=='yes';
  if(enable && (!window.Notification || await Notification.requestPermission()!=='granted')){
    el('notice').hidden=false;el('notice').textContent='Notificações indisponíveis ou bloqueadas no navegador.';return;
  }
  localStorage.setItem('alerts',enable?'yes':'no');updateButton();last=new Set();
  el('notice').hidden=!enable;el('notice').textContent='Mantenha esta aba aberta para receber notificações.';
  await refresh();
};
el('refresh').onclick=refresh;
updateButton();refresh();setInterval(refresh,5000);
