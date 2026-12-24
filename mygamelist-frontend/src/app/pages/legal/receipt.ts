import { translate as translateUi } from '../../i18n';
import {Component, inject, signal, OnInit, ChangeDetectionStrategy} from '@angular/core';
import {DatePipe} from '@angular/common';
import {HttpClient} from '@angular/common/http';
import {environment} from '../../../environments/environment';
import {Acceptance} from './acceptance';
import {LEGAL_VERSION} from './edition';

interface Receipt {version:string|null; acceptedAt:string|null}

@Component({
  selector:'app-legal-receipt', standalone:true, imports:[Acceptance,DatePipe],
  styles:[`:host{--legal-text:#dce6ea;--legal-link:var(--mgl-accent)}
    a{color:var(--mgl-accent);text-underline-offset:3px}p{line-height:1.6}
    button{padding:12px 16px;border-radius:10px;border:1px solid var(--mgl-accent);background:transparent;color:var(--mgl-accent);cursor:pointer;font-weight:600}
    button:disabled{opacity:.55;cursor:default}`],
  changeDetection: ChangeDetectionStrategy.Eager,
  template:`
    @if(current() && current()?.version!==version){
      <p>{{ tr('Não há aceite registrado para a versão atual. Você pode conferir os documentos e registrar sua escolha aqui.') }}</p>
      <app-acceptance [(checked)]="checked" [disabled]="busy()" />
      <button type="button" [disabled]="busy()||!checked" (click)="save()">{{ tr('Registrar aceite') }}</button>
    }@else{
      <a href="/termos" target="_blank" rel="noopener">{{ tr('Termos de Uso') }}</a> ·
      <a href="/politica-de-privacidade" target="_blank" rel="noopener">{{ tr('Política de Privacidade') }}</a>
      @if(current(); as receipt){
        <p role="status">{{ tr('Versão') }} {{receipt.version}} {{ tr('· Aceite registrado em') }} {{receipt.acceptedAt | date:tr('dd/MM/yyyy HH:mm'):undefined:tr('pt-BR')}}.</p>
      }
    }
    @if(error()){<p role="alert">{{ tr(error()) }}</p><button type="button" (click)="load()">{{ tr('Atualizar') }}</button>}
  `
})
export class LegalReceipt implements OnInit {
  readonly tr = translateUi;

  private http=inject(HttpClient);
  private url=environment.apiUrl+'/account/legal';
  version=LEGAL_VERSION;
  current=signal<Receipt|null>(null);
  checked=false;
  error=signal('');
  busy=signal(false);
  ngOnInit(){this.load();}
  load(){this.run(false);}
  save(){if(this.checked)this.run(true);}
  private run(write:boolean){
    if(this.busy())return;
    this.busy.set(true);this.error.set('');
    const action=write?this.http.post<Receipt>(this.url,{acceptedVersion:this.version}):this.http.get<Receipt>(this.url);
    action.subscribe({
      next:r=>{this.current.set(r);this.busy.set(false);},
      error:()=>{this.error.set('Não foi possível confirmar o registro. Atualize e tente novamente.');this.busy.set(false);}
    });
  }
}
