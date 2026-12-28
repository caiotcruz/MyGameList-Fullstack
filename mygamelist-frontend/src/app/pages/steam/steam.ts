import { Component, DestroyRef, inject, signal, viewChild, ElementRef } from '@angular/core';
import { HttpClient, HttpErrorResponse } from '@angular/common/http';
import { RouterLink } from '@angular/router';
import { firstValueFrom } from 'rxjs';
import { locale } from '../../i18n';
import { environment } from '../../../environments/environment';

type Status = {
  shareProgress:boolean; reused:number; enabled:boolean; steamId:string|null; state:string; total:number; processed:number;
  added:number; unmatched:number; unavailable:number; lastSync:string|null;
};
type Entry = {
  title:string; rawg:number|null; app:number; minutes:number|null; synced:string;
  badges:{name:string;unlocked:boolean}[]|null;
};

@Component({imports:[RouterLink], templateUrl:'./steam.html',styleUrl:'./steam.css'})
export class Steam {
  private http=inject(HttpClient);
  private base=environment.apiUrl+'/steam';
  private ref=inject(DestroyRef);
  private poll?:number;
  private request=0;
  private revision=0;
  reconnecting=signal(false);
  private dialog=viewChild.required<ElementRef<HTMLDialogElement>>('details');
  profile=['/profile',localStorage.getItem('userId')];
  info=signal<Status|null>(null);
  rows=signal<Entry[]>([]);
  selected=signal<Entry|null>(null);
  busy=signal(false);
  error=signal('');
  confirm=signal(false);
  full=false;
  async share(shared:boolean){
    if(this.busy())return;
    this.busy.set(true);
    this.error.set('');
    try{
      await firstValueFrom(this.http.put(this.base+'/visibility',{}, {params:{shared}}));
      this.info.update(s=>s?{...s,shareProgress:shared}:null);
    }catch{
      this.error.set(this.t('Não foi possível mudar a visibilidade.','Could not update visibility.'));
    }finally{
      this.busy.set(false);
      if(!this.ref.destroyed)await this.refresh();
    }
  }
  page=0;
  query='';
  t=(pt:string,en:string)=>locale()==='en-US'?en:pt;
  date=(value:string)=>new Date(value).toLocaleString(locale());
  unlocked=(game:Entry)=>game.badges?.filter(b=>b.unlocked).length ?? 0;
  duration=(minutes:number)=>Math.floor(minutes/60)+' h '+minutes%60+' min';

  constructor(){
    this.ref.onDestroy(()=>window.clearTimeout(this.poll));
    const params=new URLSearchParams(location.search);
    if(params.has('state')){
      history.replaceState(history.state,'',location.pathname);
      void this.action('confirm',Object.fromEntries(params));
    }else{
      void this.refresh(true,Number(params.get('game')));
    }
  }

  async refresh(list=true,rawg=0,delay=5000){
    const revision=++this.revision;
    window.clearTimeout(this.poll);
    try{
      const state=await firstValueFrom(this.http.get<Status>(this.base));
      if(this.ref.destroyed || revision!==this.revision)return;
      this.reconnecting.set(false);
      this.info.set(state);
      if(state.state==='RUNNING'){
        this.poll=window.setTimeout(()=>void this.refresh(false),5000);
      }
      if(state.steamId && (list || state.state!=='RUNNING')){
        await this.load(0,this.query);
        if(rawg>0)await this.inspect({rawg});
      }
    }catch(e){
      if(this.ref.destroyed || revision!==this.revision)return;
      if(e instanceof HttpErrorResponse && (e.status===0 || e.status===429 || e.status>=500)){
        this.reconnecting.set(true);
        this.poll=window.setTimeout(()=>void this.refresh(list,rawg,Math.min(30000,delay*2)),delay);
        return;
      }
      this.reconnecting.set(false);
      this.error.set(this.t('Não foi possível consultar a integração. Recarregue a página.','Cannot load the integration. Reload the page.'));
    }
  }

  async action(kind:'link'|'confirm'|'sync'|'unlink',body:object={}){
    if(this.busy())return;
    this.busy.set(true);this.error.set('');this.confirm.set(false);
    try{
      this.revision++;
      window.clearTimeout(this.poll);
      if(kind==='unlink'){
        await firstValueFrom(this.http.delete(this.base));
        this.request++;this.rows.set([]);this.selected.set(null);this.query='';
      }else{
        const result=await firstValueFrom(this.http.post<{url:string}>(this.base+'/'+kind,body,{params:kind==='sync' && this.full?{full:true}:{}}));
        if(kind==='sync')this.full=false;
        if(kind==='link'){
          const url=new URL(result.url);
          if(url.origin!=='https://steamcommunity.com'||url.pathname!=='/openid/login')throw Error();
          location.assign(url.href);return;
        }
      }
    }catch(e){
      const conflict=e instanceof HttpErrorResponse && e.status===409;
      this.error.set(kind==='confirm' ?
        (conflict?this.t('Esta Steam já está vinculada.','This Steam account is already linked.'):
          this.t('Vínculo cancelado ou expirado. Tente novamente.','Link cancelled or expired. Try again.')):
        conflict?this.t('Aguarde um minuto entre sincronizações.','Wait one minute between syncs.'):
          this.t('Operação indisponível. Tente novamente em instantes.','Unavailable. Try again shortly.'));
    }finally{
      if(!this.ref.destroyed)await this.refresh();
      this.busy.set(false);
    }
  }

  async load(page:number,q:string){
    const id=++this.request;
    try{
      const rows=await firstValueFrom(this.http.get<Entry[]>(this.base+'/games',{params:{page,q}}));
      if(id===this.request){
        this.query=q;this.page=page;this.rows.set(rows);
      }
    }catch{this.error.set(this.t('Erro ao consultar biblioteca.','Cannot load library.'));}
  }

  async inspect(params:{app:number}|{rawg:number}){
    this.error.set('');
    try{
      const [entry]=await firstValueFrom(this.http.get<Entry[]>(this.base+'/games',{params}));
      if(!entry || this.ref.destroyed || !this.info()?.steamId)throw Error();
      this.selected.set(entry);
      this.dialog().nativeElement.showModal();
    }catch{this.error.set(this.t('Sem dados Steam para este jogo.','No Steam data for this game.'));}
  }

  message(state:string){
    switch(state){
      case 'IDLE':case 'RUNNING':case 'DONE':return '';
      case 'PARTIAL':return this.t('Alguns jogos ficaram pendentes. Retome para tentar de novo.','Some games are pending. Resume to try again.');
      case 'STEAM_DOWN':return this.t('A Steam não respondeu como esperado. Retome mais tarde.','Steam did not respond as expected. Resume later.');
      case 'INCOMPLETE':return this.t('A Steam retornou uma biblioteca incompleta. Tente mais tarde.','Steam returned an incomplete library. Try later.');
      case 'CATALOG':return this.t('Falha ao consultar o catálogo RAWG. Retome mais tarde.','RAWG catalog lookup failed. Resume later.');
      case 'STORAGE':return this.t('Falha ao salvar jogos. Verifique o log do servidor.','Could not save games. Check the server log.');
      case 'BUSY':return this.t('Servidor ocupado. Tente mais tarde.','Server busy. Try later.');
      case 'PRIVATE':return this.t('Confira a chave da API e a visibilidade de “Detalhes de jogos” na Steam.','Check the API key and Steam Game details privacy.');
      case 'KEY':return this.t('Confira a chave da API no servidor.','Check the server API key.');
      case 'LIMIT':return this.t('Limite da Steam atingido. Tente mais tarde.','Steam rate limit reached. Try later.');
      default:return this.t('Sincronização interrompida. O progresso salvo foi mantido. Tente novamente.','Sync stopped. Saved progress was kept. Retry later.');
    }
  }
}
