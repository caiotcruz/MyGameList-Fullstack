import { ChangeDetectionStrategy, Component, Input, Output, EventEmitter } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { GAME_PLATFORMS, GamePlatform } from '../../shared/game-platforms';

@Component({
  changeDetection: ChangeDetectionStrategy.OnPush,
  selector:'app-game-entry-options', standalone:true, imports:[CommonModule, FormsModule],
  template:`
    <label class="platform-field">Jogado / jogando em <span>(opcional)</span>
      <select [ngModel]="platform" (ngModelChange)="platformChange.emit($event)">
        <option [ngValue]="null">Não informar</option>
        <option *ngFor="let choice of platforms" [ngValue]="choice.id">{{choice.label}}</option>
      </select>
    </label>
    <label class="privacy-field">
      <input type="checkbox" [ngModel]="hidden" (ngModelChange)="hiddenChange.emit($event)">
      <span><strong>Ocultar da comunidade</strong>
        <small>Só você verá este jogo, sua nota e review na lista. Ele não aparecerá no feed nem nas estatísticas públicas. Posts anteriores deste jogo deixam de ser públicos. Ao desocultar, um novo post será publicado com os dados atuais.</small>
      </span>
    </label>`,
  styles:[`
    :host{display:block;margin:18px 0;color:#e5eaf0;font-size:.9rem;}
    .platform-field{display:grid;gap:8px;}.platform-field>span{color:#aeb8c7;font-size:.8rem;}
    select{box-sizing:border-box;width:100%;min-width:0;min-height:44px;padding:10px 12px;border:1px solid #292929;border-radius:10px;background:var(--mgl-field-bg,#050505);color:#f0f4fa;font:inherit;}
    .privacy-field{display:flex;align-items:flex-start;gap:12px;margin-top:16px;padding:14px;border:1px solid #292929;border-radius:12px;background:var(--mgl-field-bg,#050505);cursor:pointer;}
    input{flex:0 0 18px;width:18px;height:18px;margin:2px 0;accent-color:var(--mgl-accent);}
    strong{font-weight:600;}small{display:block;margin-top:6px;line-height:1.55;color:#b5bfcc;overflow-wrap:anywhere;}
    select:focus-visible,input:focus-visible{outline:2px solid var(--mgl-accent);outline-offset:3px;}
  `]
})
export class GameEntryOptions {
  readonly platforms=GAME_PLATFORMS;
  @Input() hidden=false;
  @Output() hiddenChange=new EventEmitter<boolean>();
  @Input() platform:GamePlatform|null=null;
  @Output() platformChange=new EventEmitter<GamePlatform|null>();
}
