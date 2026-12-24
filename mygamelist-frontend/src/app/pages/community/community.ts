import { translate as translateUi } from '../../i18n';
import { Avatar } from '../../shared/avatar';
import { Component, OnDestroy, OnInit, inject, signal, ChangeDetectionStrategy } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { RouterLink } from '@angular/router';
import { Subscription, switchMap, timer } from 'rxjs';
import { environment } from '../../../environments/environment';
import { FollowService } from '../../services/follow';
import { Feedback, errorMessage } from '../../services/feedback';
import { ProfileComparison } from '../../components/profile-comparison/profile-comparison';

interface Person {
  id:number; name:string; level:number; avatar:string|null; rotating:boolean; following:boolean;
  common:number; together:number; similar:number; title:string|null; rawgId:number|null;
  connections:number; via:{id:number;name:string}[];
}
interface Page { items:Person[]; next:string|null }

@Component({
  selector:'app-community',
  imports: [Avatar, RouterLink,ProfileComparison],
  templateUrl:'./community.html',
  changeDetection: ChangeDetectionStrategy.Eager,
  styleUrl:'./community.css'
})
export class Community implements OnInit, OnDestroy {
  readonly tr = translateUi;

  private http=inject(HttpClient);
  private follows=inject(FollowService);
  private feedback=inject(Feedback);
  private request?: Subscription;
  readonly filters=[
    {id:'FOR_YOU',name:'Para você',hint:'Jogos, notas e conexões aproximam os perfis. Sem coincidências, mostramos outros jogadores.'},
    {id:'PLAYING',name:'Jogando o mesmo',hint:'Pessoas que marcaram como “Jogando” um título que você também está jogando.'},
    {id:'COMMON',name:'Jogos em comum',hint:'Quem já jogou mais títulos da sua biblioteca. Jogos planejados e ocultos ficam de fora.'},
    {id:'NETWORK',name:'Conexões',hint:'Perfis seguidos por pessoas que você segue.'}
  ];
  active=this.filters[0];
  query='';
  readonly people=signal<Person[]>([]);
  readonly busy=signal(false);
  readonly failure=signal('');
  readonly pending=signal(new Set<number>());
  next:string|null=null;

  ngOnInit(){ this.load(); }
  ngOnDestroy(){ this.request?.unsubscribe(); }

  search(value:string){
    this.query=value;
    this.load(false,280);
  }

  choose(option:typeof this.active){
    if(this.active===option) return;
    this.active=option;
    this.load();
  }

  load(more=false,delay=0){
    this.request?.unsubscribe();
    if(!more){this.next=null;this.people.set([]);}
    this.busy.set(true);
    this.failure.set('');
    const params={filter:this.active.id,q:this.query.trim(),cursor:this.next??''};
    this.request=timer(delay).pipe(switchMap(()=>this.http.get<Page>(
      environment.apiUrl+'/community/discover',{params}))).subscribe({
      next:page=>{
        const seen=new Set(this.people().map(p=>p.id));
        this.people.update(list=>list.concat(page.items.filter(p=>!seen.has(p.id))));
        this.next=page.next;
        this.busy.set(false);
      },
      error:e=>{this.failure.set(errorMessage(e));this.busy.set(false);}
    });
  }

  toggle(person:Person){
    const id=person.id;
    if(this.pending().has(id))return;
    this.pending.update(ids=>new Set(ids).add(id));
    const release=()=>this.pending.update(ids=>{const copy=new Set(ids);copy.delete(id);return copy;});
    const action=person.following?this.follows.unfollow(id):this.follows.follow(id);
    action.subscribe({
      next:()=>{
        release();
        this.people.update(list=>list.map(p=>p.id===id?{...p,following:!person.following}:p));
      },
      error:e=>{release();this.feedback.error(e);}
    });
  }
}
