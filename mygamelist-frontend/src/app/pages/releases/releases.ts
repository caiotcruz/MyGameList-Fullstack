import { translate as translateUi } from '../../i18n';
import { Component, OnDestroy, OnInit, computed, inject, signal, ChangeDetectionStrategy } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { environment } from '../../../environments/environment';
import { CATALOG_CONSOLES } from '../../shared/game-platforms';
import { errorMessage } from '../../services/feedback';

interface Release { id:number; title:string; date:string; cover:string|null; platforms:string[] }
interface Page { items:Release[]; more:boolean }
const pad=(n:number)=>String(n).padStart(2,'0');

@Component({
  selector:'app-releases',
  imports:[RouterLink],
  templateUrl:'./releases.html',
  changeDetection: ChangeDetectionStrategy.Eager,
  styleUrl:'./releases.css'
})
export class Releases implements OnInit,OnDestroy {
  readonly tr = translateUi;

  private readonly http=inject(HttpClient);
  private request?:Subscription;
  readonly consoles=CATALOG_CONSOLES;
  readonly weekdays=['Dom','Seg','Ter','Qua','Qui','Sex','Sáb'];
  readonly months='Janeiro Fevereiro Março Abril Maio Junho Julho Agosto Setembro Outubro Novembro Dezembro'.split(' ');
  readonly today=new Intl.DateTimeFormat('sv-SE',{timeZone:'America/Sao_Paulo',year:'numeric',month:'2-digit',day:'2-digit'}).format(new Date());
  readonly offset=signal(0);
  readonly day=signal<number|null>(null);
  readonly platform=signal('');
  readonly busy=signal(false);
  readonly failure=signal('');
  readonly more=signal(false);
  readonly items=signal<Release[]>([]);
  readonly marked=signal(new Set<number>());
  private page=0;
  readonly calendar=computed(()=>{
    const start=new Date(Date.UTC(+this.today.slice(0,4),+this.today.slice(5,7)-1+this.offset(),1));
    const year=start.getUTCFullYear(), m=start.getUTCMonth();
    const length=new Date(Date.UTC(year,m+1,0)).getUTCDate();
    return {month:year+'-'+pad(m+1),year,name:this.months[m],first:start.getUTCDay(),
      days:Array.from({length},(_,i)=>i+1)};
  });
  readonly groups=computed(()=>{
    const dates=new Map<string,Release[]>();
    for(const game of this.items()){
      if(!dates.has(game.date))dates.set(game.date,[]);
      dates.get(game.date)!.push(game);
    }
    // Keep upcoming days ahead of past dates in the current month.
    return Array.from(dates,([date,games])=>({date,games,number:date.slice(-2),
      weekday:this.weekdays[new Date(date+'T12:00:00Z').getUTCDay()]}))
      .sort((a,b)=>Number(a.date<this.today)-Number(b.date<this.today)||a.date.localeCompare(b.date));
  });

  schedule(day:number|null){
    const month = this.calendar().name;
    if(this.tr('pt-BR')==='en-US') return day ? this.tr(month)+' '+day : 'Schedule for '+this.tr(month);
    return (day ? day+' de ' : 'Agenda de ')+month.toLowerCase();
  }
  ngOnInit(){this.load();}
  ngOnDestroy(){this.request?.unsubscribe();}
  move(offset:number){
    if(Math.abs(offset)>24)return;
    this.offset.set(offset);
    this.day.set(null);
    this.marked.set(new Set());
    this.load();
  }
  select(day:number|null){
    this.day.set(day===this.day()?null:day);
    this.load();
  }
  changeConsole(value:string){
    this.platform.set(value);
    this.marked.set(new Set());
    this.load();
  }
  load(append=false){
    this.request?.unsubscribe();
    if(!append){
      this.items.set([]);
      this.more.set(false);
      this.page=0;
    }
    this.failure.set('');
    this.busy.set(true);
    const day=this.day();
    const params:Record<string,string|number>={month:this.calendar().month,page:this.page+1};
    if(day!=null)params['day']=day;
    if(this.platform())params['console']=this.platform();
    this.request=this.http.get<Page>(environment.apiUrl+'/games/releases',{params}).subscribe({
      next:result=>{
        const merged=new Map(this.items().map(g=>[g.id,g]));
        const marks=new Set(this.marked());
        for(const game of result.items){
          merged.set(game.id,game);
          marks.add(Number(game.date.slice(-2)));
        }
        this.marked.set(marks);
        this.items.set([...merged.values()]);
        this.page++;
        this.more.set(result.more);
        this.busy.set(false);
      },
      error:err=>{this.failure.set(errorMessage(err));this.busy.set(false);}
    });
  }
}
