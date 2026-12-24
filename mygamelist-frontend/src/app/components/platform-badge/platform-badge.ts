import { translate as translateUi } from '../../i18n';
import { ChangeDetectionStrategy, Component, Input } from '@angular/core';
import { CommonModule } from '@angular/common';
import { GAME_PLATFORMS } from '../../shared/game-platforms';
@Component({
  changeDetection: ChangeDetectionStrategy.OnPush,
  selector:'app-platform-badge',standalone:true,imports:[CommonModule],
  template:`<span *ngIf="choice as item" class="platform-badge" [attr.aria-label]="contextLabel + item.label"><i [class]="item.icon" aria-hidden="true"></i>{{ tr(item.label) }}</span>`,
  styles:[`:host{display:contents;}.platform-badge{display:inline-flex;align-items:center;gap:6px;padding:5px 9px;border-radius:8px;border:1px solid rgba(180,198,220,.2);background:rgba(180,198,220,.06);color:#c7d2e0;font-size:.75rem;line-height:1.3;max-width:100%;overflow-wrap:anywhere;}`]
})
export class PlatformBadge {
  readonly tr = translateUi;

  @Input() contextLabel='Jogado / jogando em ';
  @Input() platform:string|null|undefined=null;
  get choice(){return GAME_PLATFORMS.find(item=>item.id===this.platform);}
}
