import { Component, inject, signal, OnInit, ElementRef, viewChild } from '@angular/core';
import { DatePipe, NgTemplateOutlet } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { forkJoin, Observable } from 'rxjs';
import { SafetyService, CaseDetail, QueuePage, Status, Role, Member, RoleEvent } from '../../services/safety';
import { Feedback, errorMessage } from '../../services/feedback';

@Component({
  standalone:true, imports:[FormsModule,DatePipe,RouterLink,NgTemplateOutlet],
  templateUrl:'./admin.html',styleUrl:'./admin.css'
})
export class Admin implements OnInit {
  private api=inject(SafetyService);
  private router=inject(Router);
  private feedback=inject(Feedback);
  readonly dialog=viewChild.required<ElementRef<HTMLDialogElement>>('dialog');
  readonly roles={OWNER:'Proprietário',ADMIN:'Administrador',MODERATOR:'Moderador',USER:'Usuário'};
  readonly labels={OPEN:'Abertas',REVIEWING:'Em análise',RESOLVED:'Resolvidas',DISMISSED:'Descartadas'};
  roleName(role:Role){return this.roles[role];}
  readonly singular={OPEN:'Aberta',REVIEWING:'Em análise',RESOLVED:'Resolvida',DISMISSED:'Descartada'};
  readonly states=Object.keys(this.labels) as Status[];
  readonly reasons:Record<string,string>={SPAM:'Spam',HARASSMENT:'Assédio',HATE:'Discurso de ódio',INAPPROPRIATE:'Conteúdo impróprio',OTHER:'Outro'};
  readonly types:Record<string,string>={USER:'Perfil',ACTIVITY:'Publicação',COMMENT:'Comentário',REVIEW:'Avaliação',MESSAGE:'Mensagem',CUSTOM_LIST:'Lista',LIST_COMMENT:'Comentário em lista'};
  readonly icons:Record<string,string>={USER:'user',ACTIVITY:'newspaper',COMMENT:'comment',REVIEW:'star',MESSAGE:'envelope',CUSTOM_LIST:'list',LIST_COMMENT:'comments'};
  readonly reasonsList=Object.keys(this.reasons);
  readonly typesList=Object.keys(this.types);
  readonly self=Number(localStorage.getItem('userId'));
  role=signal<Role>('USER');
  tab='reports';
  busy=signal(false);
  saving=signal(false);
  error=signal('');
  queue=signal<QueuePage|null>(null);
  detail=signal<CaseDetail|null>(null);
  members=signal<Member[]>([]);
  log=signal<RoleEvent[]>([]);
  candidate=signal<Member|null>(null);
  pending=signal<{member:Member;role:Role}|null>(null);
  lookup:number|null=null;
  rawgId:number|null=null;
  rating='AUTO';
  type=''; reason=''; status:Status|''='OPEN'; mine=false; number:number|null=null; page=0;
  note=''; conflict=signal(false);
  private request=0;
  get manager(){return this.role()==='OWNER'||this.role()==='ADMIN';}

  ngOnInit(){
    this.load(this.api.me(),me=>{
      if(!me.moderator){this.leave();return;}
      this.role.set(me.role);
      this.refresh();
    });
  }
  private leave(){
    this.dialog()?.nativeElement.close();
    this.detail.set(null);this.queue.set(null);this.members.set([]);this.log.set([]);
    this.router.navigateByUrl('/home');
  }
  private load<T>(stream:Observable<T>,apply:(data:T)=>void){
    const seq=++this.request;
    this.busy.set(true);this.error.set('');
    stream.subscribe({
      next:data=>{if(seq===this.request){this.busy.set(false);apply(data);}},
      error:e=>{if(seq===this.request){this.busy.set(false);if(e.status===403)this.leave();else this.error.set(errorMessage(e));}}
    });
  }
  private save(stream:Observable<void>,message:string){
    if(this.saving())return;
    this.saving.set(true);this.error.set('');
    stream.subscribe({
      next:()=>{
        this.saving.set(false);this.dialog().nativeElement.close();
        this.feedback.show(message);this.refresh();
      },
      error:e=>{
        this.saving.set(false);
        if(e.status===403){this.leave();return;}
        this.conflict.set(e.status===409);
        this.error.set(e.status===409?'O registro mudou ou outro revisor assumiu o caso. Feche e atualize a página.':errorMessage(e));
      }
    });
  }
  switchTab(tab:string){
    this.tab=tab;this.lookup=null;this.candidate.set(null);this.refresh();
  }
  refresh(){
    if(this.role()==='USER'){this.ngOnInit();return;}
    if(this.tab==='reports')this.filter(this.page);
    else if(this.tab==='team'){
      this.candidate.set(null);
      this.load(forkJoin({members:this.api.team(),log:this.api.log()}),r=>{this.members.set(r.members);this.log.set(r.log);});
    } else {this.request++;this.error.set('');this.busy.set(false);}
  }
  filter(page=0){
    this.page=page;
    const params:Record<string,string|number|boolean>={page,mine:this.mine};
    if(this.status)params['status']=this.status;
    if(this.type)params['type']=this.type;
    if(this.reason)params['reason']=this.reason;
    if(this.number)params['number']=this.number;
    this.load(this.api.reports(params),q=>{
      if(!q.items.length && page>0 && q.total<=page*15){this.filter(Math.max(0,Math.ceil(q.total/15)-1));return;}
      this.queue.set(q);
    });
  }
  reset(){this.number=null;this.type=this.reason='';this.mine=false;this.status='';this.filter();}
  open(id:number){
    this.load(this.api.detail(id),d=>{
      this.detail.set(d);this.note='';this.conflict.set(false);this.dialog().nativeElement.showModal();
    });
  }
  decide(item:CaseDetail,next:Status){
    const note=this.note.trim();
    if(!note || this.conflict()) return;
    this.save(this.api.review(item,next,note),'Decisão registrada.');
  }
  find(){
    if(!this.lookup || !Number.isSafeInteger(this.lookup) || this.lookup<1)return;
    this.candidate.set(null);
    this.load(this.api.team(this.lookup),list=>{
      this.candidate.set(list[0]??null);
      if(!list.length)this.error.set('Nenhum perfil ativo com esse ID.');
    });
  }
  canChange(m:Member){return !m.fixed && m.id!==this.self && (this.role()==='OWNER'||m.role!=='ADMIN');}
  confirmRole(member:Member,role:Role){
    this.pending.set({member,role});this.conflict.set(false);this.dialog().nativeElement.showModal();
  }
  change(m:Member,role:Role){this.save(this.api.change(m,role),'Permissões atualizadas.');}
  classify(){
    if(this.rawgId && this.rawgId>0 && Number.isSafeInteger(this.rawgId))
      this.save(this.api.classify(this.rawgId,this.rating),'Classificação atualizada.');
  }
  cancel(event:Event){if(this.saving())event.preventDefault();}
  closed(){
    this.pending.set(null);this.detail.set(null);this.error.set('');this.note='';
    if(this.conflict())this.refresh();
    this.conflict.set(false);
  }
}
