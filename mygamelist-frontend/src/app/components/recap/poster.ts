import {translate as tr} from '../../i18n';
import type { Story } from './recap';

// Draw locally without remote covers: the export also works offline after loading the story.
export function savePoster(d:Story, color:string){
  const canvas=document.createElement('canvas');
  canvas.width=1080;
  canvas.height=1350;
  const ctx=canvas.getContext('2d')!;
  ctx.fillStyle='#090d10';
  ctx.fillRect(0,0,1080,1350);
  const white='#f7faf9';
  const ink=(text:string,x:number,y:number,size:number,fill=white,width=920)=>{
    ctx.font='bold '+size+'px system-ui, sans-serif';
    ctx.fillStyle=fill;
    const chars=Array.from(text);
    while(chars.length && ctx.measureText(chars.join('')).width>width-40)chars.pop();
    ctx.fillText(chars.join('')+(chars.length<Array.from(text).length?'…':''),x,y,width);
  };
  ctx.strokeStyle=color;
  ctx.lineWidth=4;
  ctx.globalAlpha=.36;
  for(let i=0;i<7;i++){
    ctx.beginPath();
    ctx.ellipse(890,255,346,90+i*34,-.6,0,2*Math.PI);
    ctx.stroke();
  }
  ctx.globalAlpha=1;
  ink(tr('MyGameList  /  RETROSPECTIVA'),76,104,34,color);
  ink(d.name,76,225,74);
  ink(String(d.year),60,467,272,color);
  const cards:[number,string][]=[[d.games,'Jogos atualizados'],[d.completed,'Zerados'],[d.platinum,'Platinados'],
    [d.reviewed,'Jogos com review'],[d.posts,'Publicações'],[d.days,'Dias ativos']];
  cards.forEach(([n,label],i)=>{
    const x=76+(i%2)*472,y=530+Math.floor(i/2)*190;
    ctx.fillStyle='#151b20';
    ctx.beginPath();ctx.roundRect(x,y,452,169,24);ctx.fill();
    ink(String(n),x+26,y+86,76,color,395);
    ink(tr(label),x+26,y+137,33);
  });
  if(d.top.length){
    ink(tr('MAIOR NOTA  /  ')+d.top[0].score+tr(' DE 10'),76,1152,27,'#ffcd79');
    ink(d.top[0].title,76,1214,45);
  }
  ink((d.preview?tr('PRÉVIA · DEBUG    /    '):'')+tr('Registros até ')+new Date(d.through+'T00:00:00Z').toLocaleDateString(tr('pt-BR'),{timeZone:'UTC',day:'2-digit',month:'2-digit',year:'numeric'}),76,1292,28);
  const link=document.createElement('a');
  link.download='MyGameList-'+d.year+(d.preview?'-previa':'')+'.png';
  link.href=canvas.toDataURL('image/png');
  link.click();
}
