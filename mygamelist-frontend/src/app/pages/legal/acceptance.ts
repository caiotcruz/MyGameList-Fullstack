import { translate as translateUi } from '../../i18n';
import {Component, model, input, ChangeDetectionStrategy} from '@angular/core';

@Component({
  standalone:true, selector:'app-acceptance',
  template:`
    <div>
      <input type="checkbox" aria-label="{{ tr('Aceito os Termos de Uso e estou ciente da Política de Privacidade') }}" [id]="field()" [checked]="checked()" [disabled]="disabled()"
        (change)="checked.set(box.checked)" #box>
      <span><label [for]="field()">{{ tr('Aceito os') }} </label><a href="/termos" target="_blank" rel="noopener">{{ tr('Termos de Uso') }}</a>
      {{ tr('e estou ciente da') }} <a href="/politica-de-privacidade" target="_blank" rel="noopener">{{ tr('Política de Privacidade') }}</a>.</span>
    </div>`,
  changeDetection: ChangeDetectionStrategy.Eager,
  styles:[`
    :host{display:block;text-align:left;color:var(--legal-text,#364549);font:400 .9rem/1.5 Inter,system-ui,sans-serif}
    div{display:flex;gap:10px;align-items:flex-start;margin:16px 0}
    input{box-sizing:border-box;flex:0 0 19px;width:19px;height:19px;margin:2px 0;accent-color:#126e64}
    input,label{cursor:pointer}a{color:var(--legal-link,#076459);font-weight:600;text-underline-offset:3px}
  `]
})
export class Acceptance {
  readonly tr = translateUi;

  field=input('legal-acceptance');
  checked=model(false);
  disabled=input(false);
}
