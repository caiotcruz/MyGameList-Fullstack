import { translate as translateUi } from '../../i18n';
import { Component, inject, signal, OnInit, ElementRef, viewChild, ChangeDetectionStrategy } from '@angular/core';
import { DatePipe, NgTemplateOutlet } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { forkJoin, Observable } from 'rxjs';
import { SafetyService, RestrictedAccount, Sanction, SanctionPage, CaseDetail, QueuePage, Status, Role, Member, RoleEvent } from '../../services/safety';
import { Feedback, errorMessage } from '../../services/feedback';

@Component({
  standalone:true, imports:[FormsModule,DatePipe,RouterLink,NgTemplateOutlet],
  host:{'(window:focus)':'onFocus()'},
  templateUrl:'./admin.html',changeDetection: ChangeDetectionStrategy.Eager,
styleUrl:'./admin.css'
})
export class Admin implements OnInit {
  readonly tr = translateUi;

  private api=inject(SafetyService);
  private router=inject(Router);
  private feedback=inject(Feedback);
  readonly dialog=viewChild.required<ElementRef<HTMLDialogElement>>('dialog');
  readonly roles={OWNER:'Proprietário',ADMIN:'Administrador',MODERATOR:'Moderador',USER:'Usuário'};
  readonly labels={OPEN:'Abertas',REVIEWING:'Em análise',RESOLVED:'Resolvidas',DISMISSED:'Descartadas'};
  roleName(role:Role){return this.roles[role];}
  readonly singular={OPEN:'Aberta',REVIEWING:'Em análise',RESOLVED:'Resolvida',DISMISSED:'Descartada'};
  readonly states=Object.keys(this.labels) as Status[];
  readonly reasons:Record<string,string>={SPAM:'Spam',UNTAGGED_SPOILER:'Spoiler sem aviso',HARASSMENT:'Assédio',HATE:'Discurso de ódio',INAPPROPRIATE:'Conteúdo impróprio',OTHER:'Outro'};
  readonly types:Record<string,string>={USER:'Perfil',ACTIVITY:'Publicação',COMMENT:'Comentário',REVIEW:'Avaliação',MESSAGE:'Mensagem',CUSTOM_LIST:'Lista',LIST_COMMENT:'Comentário em lista'};
  readonly icons:Record<string,string>={USER:'user',ACTIVITY:'newspaper',COMMENT:'comment',REVIEW:'star',MESSAGE:'envelope',CUSTOM_LIST:'list',LIST_COMMENT:'comments'};
  readonly reasonsList=Object.keys(this.reasons);
  readonly typesList=Object.keys(this.types);
  readonly self=Number(localStorage.getItem('userId'));
  role=signal<Role>('USER');
  tab='reports';
  readonly sanctionLabels:Record<string,string>={ACTIVE:'Restrições ativas',ALL:'Todo o histórico',BANNED:'Banimentos',SUSPENDED:'Suspensões',REVOKED:'Revogadas',EXPIRED:'Expiradas'};
  readonly sanctionStates=Object.keys(this.sanctionLabels);
  sanctionFilter='ACTIVE';
  sanctionId:number|null=null;
  selectedId?:number;
  sanctionPage=0;
  records=signal<SanctionPage|null>(null);
  account=signal<RestrictedAccount|null>(null);
  target=signal<RestrictedAccount|null>(null);
  lifting=signal<Sanction|null>(null);
  kind:'BAN'|'SUSPEND'='SUSPEND';
  days=7;
  publicReason='';
  internal='';
  confirmed=false;
  banWord='';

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
  private reloadOnClose=false;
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
  private save(stream:Observable<void>,message:string,after?:()=>void){
    if(this.saving())return;
    this.saving.set(true);this.error.set('');
    stream.subscribe({
      next:()=>{
        this.saving.set(false);
        after?.();
        const dialog=this.dialog().nativeElement;
        if(dialog.open){this.reloadOnClose=true;dialog.close();}
        else this.refresh();
        this.feedback.show(message);
      },
      error:e=>{
        this.saving.set(false);
        if(e.status===403){this.leave();return;}
        this.conflict.set(e.status===409);
        this.error.set(e.status===409?'O registro mudou. Feche e confira os dados atualizados.':errorMessage(e));
      }
    });
  }
  onFocus(){
    if(this.role()!=='USER' && this.tab==='reports' && !this.busy() && !this.saving() && !this.dialog().nativeElement.open)
      this.filter(this.page);
  }
  switchTab(tab:string){
    this.tab=tab;this.lookup=null;this.candidate.set(null);this.refresh();
  }
  refresh(){
    if(this.role()==='USER'){this.ngOnInit();return;}
    if(this.tab==='reports')this.filter(this.page);
    else if(this.tab==='sanctions')this.history(this.sanctionPage);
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
    this.save(this.api.review(item,next,note),'Decisão registrada.',()=>{this.status=next;this.mine=next==='REVIEWING';this.page=0;});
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
  history(page=0){
    this.sanctionPage=page;
    const id=this.selectedId;
    this.records.set(null);this.account.set(null);
    const records=this.api.sanctions(this.sanctionFilter,page,id);
    if(id){
      this.load(forkJoin({account:this.api.account(id),records}),r=>{this.account.set(r.account);this.records.set(r.records);});
    }else this.load(records,r=>this.records.set(r));
  }
  searchHistory(){
    if(this.sanctionId!==null && (!Number.isSafeInteger(this.sanctionId)||this.sanctionId<=0))return;
    this.selectedId=this.sanctionId??undefined;
    this.sanctionFilter=this.selectedId?'ALL':'ACTIVE';
    this.history();
  }
  fromReport(d:CaseDetail){
    this.load(this.api.account(d.reported_user_id),a=>{
      if(a.protectedAccount)this.error.set('Conta protegida. Não é possível aplicar uma restrição.');
      else if(a.activeId)this.error.set('Já há uma restrição ativa. Consulte a aba Sanções.');
      else this.startAction(a,null);
    });
  }
  startAction(a:RestrictedAccount|null,lift:Sanction|null){
    this.target.set(a);this.lifting.set(lift);
    this.confirmed=false;this.publicReason='';this.banWord='';this.internal=this.detail()?this.note:'';
    this.kind='SUSPEND';this.days=7;this.conflict.set(false);this.error.set('');
    const dialog=this.dialog().nativeElement;
    if(!dialog.open)dialog.showModal();
    dialog.scrollTop=0;
  }
  perform(){
    if(!this.confirmed||!this.internal.trim()||this.saving()||this.conflict())return;
    const lift=this.lifting(),user=this.target();
    if(lift)this.save(this.api.revoke(lift,this.internal.trim()),'Restrição revogada. A conta pode entrar novamente.');
    else if(user && this.publicReason.trim() && (this.kind!=='BAN'||this.banWord==='BANIR')){
      this.save(this.api.restrict(user,this.kind,this.days,this.publicReason.trim(),this.internal.trim(),this.detail()),
        this.kind==='BAN'?'Banimento registrado.':'Suspensão registrada.');
    }
  }
  cancel(event:Event){if(this.saving())event.preventDefault();}
  closed(){
    this.request++;this.busy.set(false);this.target.set(null);this.lifting.set(null);
    this.pending.set(null);this.detail.set(null);this.error.set('');this.note='';
    if(this.conflict() || this.reloadOnClose)this.refresh();
    this.reloadOnClose=false;
    this.conflict.set(false);
  }
}
