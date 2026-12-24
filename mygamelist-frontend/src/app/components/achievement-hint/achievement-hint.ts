import { translate as translateUi } from '../../i18n';
import { Component, Input, ViewChild, ElementRef, OnDestroy, HostListener, ChangeDetectionStrategy } from '@angular/core';
import { CommonModule } from '@angular/common';
let nextHintId=0;
@Component({
  selector:'app-achievement-hint',standalone:true,imports:[CommonModule],
  template:`
    <button #trigger type="button" [attr.data-tier]="tier" [attr.aria-describedby]="hintId"
      (mouseenter)="show()" (mouseleave)="scheduleHide()" (focus)="show()" (blur)="scheduleHide()" (click)="show()">
      <span class="symbol" aria-hidden="true"><span class="fa-solid" [ngClass]="icon"></span></span>
      <span>{{ tr(title) }}</span>
    </button>
    <div #hint popover="auto" role="tooltip" [id]="hintId" class="hint" (mouseenter)="cancelHide()" (mouseleave)="scheduleHide()">
      <strong>{{ tr(title) }}</strong><span>{{ tr(description) }}</span>
    </div>`,
  changeDetection: ChangeDetectionStrategy.Eager,
  styles:[`
    :host{display:block;min-width:0;width:100%;}button{display:flex;align-items:center;gap:10px;width:100%;padding:0;border:0;background:none;color:#e5eaf2;font:inherit;text-align:left;cursor:help;min-height:32px;}button>span:last-child{overflow-wrap:anywhere;}
    .symbol{display:grid;place-items:center;flex:0 0 30px;height:30px;border-radius:9px;background:rgba(var(--mgl-accent-rgb),.12);color:var(--mgl-accent);}
    [data-tier="gold"] .symbol{color:#f4d082;background:#45351d;}[data-tier="silver"] .symbol{color:#d9e5f6;background:#293341;}
    button:focus-visible{outline:2px solid var(--mgl-accent);outline-offset:4px;border-radius:7px;}
    .hint{position:fixed;box-sizing:border-box;inset:auto;margin:0;width:min(280px,calc(100vw - 24px));padding:13px 15px;border:1px solid rgba(var(--mgl-accent-rgb),.5);border-radius:12px;background:#111;color:#edf3fa;box-shadow:0 12px 36px #0008;font-size:.85rem;line-height:1.5;overflow-wrap:anywhere;}
    .hint strong,.hint span{display:block;}.hint span{color:#c0ccda;margin-top:5px;}
  `]
})
export class AchievementHint implements OnDestroy {
  readonly tr = translateUi;

  @Input() title=''; @Input() description=''; @Input() icon=''; @Input() tier='';
  readonly hintId='achievement-hint-'+(++nextHintId);
  @ViewChild('trigger',{static:true}) trigger!:ElementRef<HTMLButtonElement>;
  @ViewChild('hint',{static:true}) hint!:ElementRef<HTMLElement>;
  private timer?:ReturnType<typeof setTimeout>;
  show(){
    this.cancelHide();const tip=this.hint.nativeElement;const rect=this.trigger.nativeElement.getBoundingClientRect();
    tip.showPopover();
    tip.style.left=Math.max(12,Math.min(rect.left,window.innerWidth-tip.offsetWidth-12))+'px';
    tip.style.top=Math.max(12,rect.bottom+tip.offsetHeight+12<=window.innerHeight ? rect.bottom+8 : rect.top-tip.offsetHeight-8)+'px';
  }
  cancelHide(){clearTimeout(this.timer);}
  scheduleHide(){this.cancelHide();this.timer=setTimeout(()=>this.hide(),150);}
  @HostListener('window:resize')
  hide(){this.cancelHide();this.hint.nativeElement.hidePopover();}
  ngOnDestroy(){this.cancelHide();}
}
