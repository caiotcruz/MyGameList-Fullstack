import { translate as translateUi } from '../../i18n';
import { Observable, finalize } from 'rxjs';
import { ChangeDetectorRef, Component, Input, Output, EventEmitter, inject, ViewChild, ElementRef, ChangeDetectionStrategy } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { SafetyService, ReportTarget } from '../../services/safety';
import { Feedback, errorMessage } from '../../services/feedback';
@Component({selector:'app-safety-actions',standalone:true,imports:[FormsModule],changeDetection: ChangeDetectionStrategy.Eager,
template:`
@if(ownerId !== myId){
 <details #actions class="safety-actions" (click)="$event.stopPropagation()">
  <summary class="safety-more" aria-label="{{ tr('Mais opções deste conteúdo') }}" title="{{ tr('Mais opções') }}">···</summary>
  <span class="safety-actions-menu">
  <button type="button" class="safety-link" (click)="actions.open=false; open('report')" aria-label="{{ tr('Denunciar este conteúdo') }}">{{ tr('Denunciar') }}</button>
  @if(allowBlock){<button type="button" class="safety-link" (click)="actions.open=false; open('block')">{{ tr('Bloquear') }}</button>}
  </span>
 </details>
}
<dialog #dialog class="safety-dialog" aria-label="{{ tr('Proteção da comunidade') }}" (cancel)="onCancel($event)">
 <form (ngSubmit)="submit()">
  <h2>{{mode==='block'?tr('Bloquear usuário'):tr('Denunciar conteúdo')}}</h2>
  @if(mode==='block'){
   <p>{{ tr('Vocês deixarão de se seguir e não poderão interagir ou ver os perfis e conversas um do outro. O histórico será preservado. Você pode desbloquear em Privacidade.') }}</p>
  }@else{
   <p>{{ tr('Sua denúncia será enviada à moderação. Ela não é exibida ao usuário denunciado.') }}</p>
   <label>{{ tr('Motivo') }}<select name="reason" [(ngModel)]="reason" required><option value="SPAM">Spam</option>@if(targetType==='ACTIVITY'||targetType==='MESSAGE'){<option value="UNTAGGED_SPOILER">{{tr('Spoiler sem aviso')}}</option>}<option value="HARASSMENT">{{ tr('Assédio') }}</option><option value="HATE">{{ tr('Discurso de ódio') }}</option><option value="INAPPROPRIATE">{{ tr('Conteúdo inadequado') }}</option><option value="OTHER">{{ tr('Outro motivo') }}</option></select></label>
   <label>{{ tr('Detalhes (opcional)') }}<textarea name="details" [(ngModel)]="details" maxlength="2000" rows="4"></textarea></label>
  }
  @if(error){<p class="form-error" role="alert">{{ tr(error) }}</p>}
  <div class="safety-dialog-actions"><button type="button" [disabled]="busy" (click)="dialog.close()">{{ tr('Cancelar') }}</button><button type="submit" [disabled]="busy">{{busy?tr('Enviando…'):mode==='block'?tr('Confirmar bloqueio'):tr('Enviar denúncia')}}</button></div>
 </form>
</dialog>`})
export class SafetyActions {
  readonly tr = translateUi;

 @Input({required:true}) targetType!:ReportTarget;
 @Input({required:true}) targetId!:number;
 @Input({required:true}) ownerId!:number;
 @Input() allowBlock=false;
 @Output() blocked=new EventEmitter<void>();
 @ViewChild('dialog') dialog!:ElementRef<HTMLDialogElement>;
 cdr=inject(ChangeDetectorRef);
 safety=inject(SafetyService);feedback=inject(Feedback);
 get myId(){return Number(localStorage.getItem('userId'));}
 mode:'report'|'block'='report';reason='SPAM';details='';error='';busy=false;
 open(mode:'report'|'block'){this.mode=mode;this.error='';this.dialog.nativeElement.showModal();}
 onCancel(event:Event){if(this.busy)event.preventDefault();}
 submit(){if(this.busy)return;this.busy=true;this.error='';
 const request:Observable<void|{id:number}>=this.mode==='block'?this.safety.block(this.ownerId):this.safety.report(this.targetType,this.targetId,this.reason,this.details);
 request.pipe(finalize(()=>this.cdr.markForCheck())).subscribe({next:receipt=>{this.busy=false;this.dialog.nativeElement.close();this.feedback.show(receipt?'Denúncia registrada · #'+receipt.id:'Usuário bloqueado.');if(this.mode==='block')this.blocked.emit();this.details='';},error:(e)=>{this.busy=false;this.error=errorMessage(e);}});
 }
}
