import { translate as translateUi } from '../../i18n';
import { Subscription } from 'rxjs';
import { GameService } from '../../services/game';
import { ChangeDetectionStrategy, Component, Input, Output, EventEmitter, OnChanges, OnDestroy, SimpleChanges, inject, ChangeDetectorRef } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { GAME_PLATFORMS, GamePlatform } from '../../shared/game-platforms';

@Component({
  changeDetection: ChangeDetectionStrategy.OnPush,
  selector:'app-game-entry-options', standalone:true, imports:[CommonModule, FormsModule],
  template:`
    <label class="platform-field">{{ tr('Jogado / jogando em') }} <span>{{ tr('(opcional)') }}</span>
      <select [disabled]="loading || !!loadError" [ngModel]="platform" (ngModelChange)="platformChange.emit($event)">
        <option [ngValue]="null">{{loading ? tr('Carregando plataformas…') : tr('Não informar')}}</option>
        <option *ngIf="legacyPlatform" [ngValue]="platform" disabled>{{legacyPlatform}} {{ tr('(registro anterior)') }}</option>
        <option *ngFor="let choice of platforms" [ngValue]="choice.id">{{ tr(choice.label) }}</option>
      </select>
    </label>
    <small *ngIf="!loading && !loadError && !known">{{ tr('O catálogo não informa as plataformas deste jogo. Todas as opções estão disponíveis.') }}</small>
    <small *ngIf="legacyPlatform && !loading && !loadError">{{ tr('Sua plataforma anterior foi preservada, mas não consta no catálogo atual.') }}</small>
    <div *ngIf="loadError" role="status"><small>{{ tr(loadError) }}</small><button type="button" (click)="loadPlatforms()">{{ tr('Tentar novamente') }}</button></div>
    <label class="privacy-field">
      <input type="checkbox" [ngModel]="hidden" (ngModelChange)="hiddenChange.emit($event)">
      <span><strong>{{ tr('Ocultar da comunidade') }}</strong>
        <small>{{ tr('Só você verá este jogo, sua nota e review na lista. Ele não aparecerá no feed nem nas estatísticas públicas. Posts anteriores deste jogo deixam de ser públicos. Ao desocultar, um novo post será publicado com os dados atuais.') }}</small>
      </span>
    </label>`,
  styles:[`
    :host{display:block;margin:18px 0;color:#e5eaf0;font-size:.9rem;}
    .platform-field{display:grid;gap:8px;}.platform-field>span{color:#aeb8c7;font-size:.8rem;}
    select{box-sizing:border-box;width:100%;min-width:0;min-height:44px;padding:10px 12px;border:1px solid #292929;border-radius:10px;background:var(--mgl-field-bg,#050505);color:#f0f4fa;font:inherit;}
    button{margin-top:8px;padding:8px 12px;border:1px solid var(--mgl-accent);border-radius:8px;background:#050505;color:var(--mgl-accent);cursor:pointer;}
    .privacy-field{display:flex;align-items:flex-start;gap:12px;margin-top:16px;padding:14px;border:1px solid #292929;border-radius:12px;background:var(--mgl-field-bg,#050505);cursor:pointer;}
    input{flex:0 0 18px;width:18px;height:18px;margin:2px 0;accent-color:var(--mgl-accent);}
    strong{font-weight:600;}small{display:block;margin-top:6px;line-height:1.55;color:#b5bfcc;overflow-wrap:anywhere;}
    select:focus-visible,input:focus-visible{outline:2px solid var(--mgl-accent);outline-offset:3px;}
  `]
})
export class GameEntryOptions implements OnChanges, OnDestroy {
  readonly tr = translateUi;

  private games=inject(GameService);
  private cdr=inject(ChangeDetectorRef);
  private request?:Subscription;
  platforms:ReadonlyArray<(typeof GAME_PLATFORMS)[number]>=[];
  loading=false;
  known=true;
  loadError='';
  @Input() rawgId:number|null=null;
  get legacyPlatform(){return this.platform && !this.platforms.some(p=>p.id===this.platform) ? GAME_PLATFORMS.find(p=>p.id===this.platform)?.label : null;}
  ngOnChanges(changes:SimpleChanges){if(changes['rawgId'])this.loadPlatforms();}
  loadPlatforms(){
    this.request?.unsubscribe();this.platforms=[];this.known=true;this.loadError='';
    if(!this.rawgId){this.loading=false;this.loadError='Jogo não identificado.';return;}
    this.loading=true;
    this.request=this.games.getPlatformOptions(this.rawgId).subscribe({
      next:result=>{this.known=result.known;this.platforms=GAME_PLATFORMS.filter(p=>result.platforms.includes(p.id));this.loading=false;this.cdr.markForCheck();},
      error:()=>{this.loading=false;this.loadError='Não foi possível carregar as plataformas.';this.cdr.markForCheck();}
    });
  }
  ngOnDestroy(){this.request?.unsubscribe();}
  @Input() hidden=false;
  @Output() hiddenChange=new EventEmitter<boolean>();
  @Input() platform:GamePlatform|null=null;
  @Output() platformChange=new EventEmitter<GamePlatform|null>();
}
