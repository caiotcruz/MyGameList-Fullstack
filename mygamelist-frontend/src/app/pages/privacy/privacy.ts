import { LegalReceipt } from '../legal/receipt';
import { DeleteAccount } from './delete-account';
import { finalize } from 'rxjs';
import { ChangeDetectorRef, Component, inject, OnInit } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { RouterModule } from '@angular/router';
import { SafetyService, MessagePolicy, BlockedUser } from '../../services/safety';
import { Feedback, errorMessage } from '../../services/feedback';
@Component({selector:'app-privacy',standalone:true,imports:[LegalReceipt,DeleteAccount,FormsModule,RouterModule],styleUrl:'./privacy.css',template:`
<main class="privacy-page">
 <a [routerLink]="['/profile',myId]">← Voltar ao perfil</a>
 <h1>Privacidade e segurança</h1><p>Escolha como você quer participar da comunidade.</p>
 @if(error){<p class="form-error" role="alert">{{error}}</p>}
 <section class="privacy-card"><h2>Quem pode me enviar mensagens?</h2>
 <p>Essa escolha vale para novos envios, inclusive em conversas existentes. Seu histórico continua disponível.</p>
 <label for="message-policy">Permitir mensagens de</label><select id="message-policy" [(ngModel)]="policy" [disabled]="!loaded||saving"><option value="PEOPLE_I_FOLLOW">Somente pessoas que eu sigo</option><option value="EVERYONE">Qualquer pessoa</option><option value="NOBODY">Ninguém</option></select>
 <button type="button" (click)="save()" [disabled]="!loaded||saving">{{saving?'Salvando…':'Salvar preferência'}}</button></section>
 <section class="privacy-card content-card" aria-labelledby="content-heading">
   <h2 id="content-heading">Conteúdo adulto</h2>
   <p>Jogos de terror, violência e temas maduros continuam visíveis. Por padrão, ocultamos jogos com conteúdo sexual explícito e publicações marcadas como +18.</p>
   <label class="content-option">
     <input type="checkbox" [(ngModel)]="showExplicit" [disabled]="!loaded || savingContent">
     <span>Tenho 18 anos ou mais e quero ver conteúdo sexual explícito</span>
   </label>
   <p>Vale para sua conta, da busca ao feed. Desativar a opção mantém os jogos e as avaliações salvos na sua biblioteca, mas fora de vista. A classificação automática pode falhar.</p>
   <button type="button" (click)="saveContent()" [disabled]="!loaded || savingContent || savedExplicit===showExplicit">{{savingContent?'Salvando…':'Salvar exibição'}}</button>
 </section>
 <section class="privacy-card"><h2>Pessoas bloqueadas</h2>
 @for(user of blocks;track user.id){<div class="blocked-row"><span>{{user.name}}</span><button type="button" [disabled]="unblocking!==null" (click)="unblock(user.id)">Desbloquear</button></div>}@empty{<p>Nenhuma pessoa bloqueada.</p>}
 <p>Desbloquear não restaura os follows anteriores.</p></section>
 @if(moderator){<section class="privacy-card"><h2>Administração</h2>
 <a routerLink="/admin">Abrir painel de administração →</a></section>}
 @if(loaded){
 <section class="privacy-card"><h2>Termos e privacidade</h2><app-legal-receipt/></section>
 <section class="privacy-card"><h2>Excluir minha conta</h2>
 @if(owner){<p>Você é proprietário do site. Transfira a propriedade no servidor antes de excluir sua conta.</p>}
 @else{<app-delete-account/>}
 </section>}
</main>`})
export class Privacy implements OnInit {
 cdr=inject(ChangeDetectorRef);
 safety=inject(SafetyService);feedback=inject(Feedback);myId=Number(localStorage.getItem('userId'));
 policy:MessagePolicy='PEOPLE_I_FOLLOW';blocks:BlockedUser[]=[];moderator=false;owner=false;saving=false;loaded=false;error='';unblocking:number|null=null;
 showExplicit=false; savedExplicit=false; savingContent=false;

 saveContent(){
   const choice=this.showExplicit;
   this.savingContent=true;
   this.safety.content(choice).pipe(finalize(()=>{this.savingContent=false;this.cdr.markForCheck();})).subscribe({
     next:()=>{this.savedExplicit=choice;this.feedback.show('Preferência de conteúdo salva.');},
     error:e=>{this.showExplicit=this.savedExplicit;this.feedback.error(e);}
   });
 }
 ngOnInit(){this.safety.me().pipe(finalize(()=>this.cdr.markForCheck())).subscribe({next:r=>{this.savedExplicit=this.showExplicit=!!r.showExplicit;this.policy=r.messagePolicy;this.moderator=r.moderator;this.owner=r.role==='OWNER';this.loaded=true;},error:e=>this.error=errorMessage(e)});this.loadBlocks();}
 loadBlocks(){this.safety.blocks().pipe(finalize(()=>this.cdr.markForCheck())).subscribe({next:r=>this.blocks=r,error:e=>this.error=errorMessage(e)});}
 save(){this.saving=true;this.error='';this.safety.preferences(this.policy).pipe(finalize(()=>this.cdr.markForCheck())).subscribe({next:()=>{this.saving=false;this.feedback.show('Preferência salva.');},error:e=>{this.saving=false;this.error=errorMessage(e);}});}
 unblock(id:number){this.unblocking=id;this.safety.unblock(id).pipe(finalize(()=>this.cdr.markForCheck())).subscribe({next:()=>{this.unblocking=null;this.blocks=this.blocks.filter(u=>u.id!==id);this.feedback.show('Usuário desbloqueado.');},error:e=>{this.unblocking=null;this.feedback.error(e);}});}
}
