import { translate as translateUi } from '../../i18n';
import { Component, ElementRef, OnDestroy, OnInit, inject, signal, viewChild, ChangeDetectionStrategy } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Subscription } from 'rxjs';
import { environment } from '../../../environments/environment';
import { errorMessage } from '../../services/feedback';
import { GAME_PLATFORMS } from '../../shared/game-platforms';
import { savePoster } from './poster';

interface Access { current:number; released:boolean; preview:boolean; years:number[] }
interface Stat { label:string; count:number }
export interface Story {
  year:number; preview:boolean; through:string; name:string; games:number; completed:number;
  platinum:number; reviewed:number; posts:number; days:number; months:number[];
  top:{rawgId:number;title:string;cover:string|null;score:number}[];
  rated:number; average:number|null; genres:Stat[]; platforms:Stat[];
}

@Component({
  selector:'app-recap',
  templateUrl:'./recap.html',
  changeDetection: ChangeDetectionStrategy.Eager,
  styleUrl:'./recap.css'
})
export class Recap implements OnInit, OnDestroy {
  readonly tr = translateUi;

  private readonly http=inject(HttpClient);
  private readonly url=environment.apiUrl+'/recap';
  readonly panel=viewChild.required<ElementRef<HTMLDialogElement>>('panel');
  readonly access=signal<Access|null>(null);
  readonly data=signal<Story|null>(null);
  readonly failed=signal('');
  readonly index=signal(0);
  readonly chapters=['Abertura','Ritmo','Pódio','Estilo','Resumo'];
  readonly months='Janeiro Fevereiro Março Abril Maio Junho Julho Agosto Setembro Outubro Novembro Dezembro'.split(' ');
  private readonly genres:Record<string,string>={
    action:'Ação', indie:'Indie', adventure:'Aventura','role-playing-games-rpg':'RPG',
    strategy:'Estratégia', shooter:'Tiro', casual:'Casual', simulation:'Simulação',
    puzzle:'Puzzle', arcade:'Arcade', platformer:'Plataforma', racing:'Corrida',
    sports:'Esportes', fighting:'Luta', family:'Família','board-games':'Tabuleiro',
    educational:'Educacional', card:'Cartas','massively-multiplayer':'MMO'
  };
  private catalog?:Subscription;
  private request?:Subscription;
  private touch?:{x:number;y:number};
  selected=0;
  requested=0;
  preview=false;
  maximum=0;
  peak='';

  ngOnInit(){this.refresh();}
  refresh(){
    this.failed.set('');
    this.catalog=this.http.get<Access>(this.url).subscribe({
      next:a=>{this.selected=a.years[0]??a.current;this.access.set(a);},
      error:()=>this.failed.set('Não foi possível consultar a retrospectiva.')
    });
  }

  open(year:number,preview=false){
    this.request?.unsubscribe();
    this.requested=year;
    this.preview=preview;
    this.index.set(0);
    this.data.set(null);
    this.failed.set('');
    const dialog=this.panel().nativeElement;
    if(!dialog.open) dialog.showModal();
    this.request=this.http.get<Story>(this.url+'/'+year,{params:{preview}}).subscribe({
      next:d=>{
        this.maximum=Math.max(...d.months);
        this.peak=this.months[d.months.indexOf(this.maximum)];
        this.data.set(d);
      },
      error:e=>this.failed.set(errorMessage(e))
    });
  }

  clear(){this.request?.unsubscribe();this.failed.set('');this.data.set(null);}
  ngOnDestroy(){this.catalog?.unsubscribe();this.request?.unsubscribe();}
  go(i:number){
    if(!this.data() || i<0 || i>=this.chapters.length) return;
    this.index.set(i);
    this.panel().nativeElement.scrollTop=0;
  }
  start(e:TouchEvent){
    const t=e.touches[0];
    this.touch=e.touches.length===1?{x:t.clientX,y:t.clientY}:undefined;
  }
  end(e:TouchEvent){
    const t=e.changedTouches[0], p=this.touch;
    this.touch=undefined;
    if(!p || !t)return;
    const dx=p.x-t.clientX;
    if(Math.abs(dx)>55 && Math.abs(dx)>Math.abs(p.y-t.clientY)*1.5)
      this.go(this.index()+(dx>0?1:-1));
  }
  label(stat:Stat){
    return this.genres[stat.label]??GAME_PLATFORMS.find(p=>p.id===stat.label)?.label??stat.label;
  }
  date(d:Story){return new Date(d.through+'T00:00:00Z').toLocaleDateString(this.tr('pt-BR'),{timeZone:'UTC',day:'2-digit',month:'2-digit',year:'numeric'});}
  download(d:Story){
    const color=getComputedStyle(this.panel().nativeElement).getPropertyValue('--mgl-accent').trim();
    savePoster(d,color||'#79ddcc');
  }
}
