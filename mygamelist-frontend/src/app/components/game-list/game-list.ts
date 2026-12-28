import { HttpClient } from '@angular/common/http';
import { Subscription } from 'rxjs';
import { signal } from '@angular/core';
import { environment } from '../../../environments/environment';
import { Modal } from '../../modal';
import { gameStatuses, translate as translateUi } from '../../i18n';
import { GAME_PLATFORMS } from '../../shared/game-platforms';
import { LibraryEntry, LibrarySort, selectLibrary } from '../../shared/library-view';
import { GameEntryOptions } from '../../components/game-entry-options/game-entry-options';
import { PlatformBadge } from '../../components/platform-badge/platform-badge';
import { TEXT_LIMITS, reviewLimitError } from '../../shared/text-limits';
import { Feedback, errorMessage } from '../../services/feedback';
import { ReviewDrafts } from '../../services/review-drafts';
import { Component, Input, Output, EventEmitter, inject, ChangeDetectorRef, OnChanges, OnDestroy, SimpleChanges, ChangeDetectionStrategy } from '@angular/core';
import { CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { GameService } from '../../services/game';
import { RouterModule, Router } from '@angular/router';

@Component({
  selector: 'app-game-list',
  standalone: true,
  imports: [Modal, GameEntryOptions, PlatformBadge, CommonModule, FormsModule, RouterModule],
  templateUrl: './game-list.html',
  changeDetection: ChangeDetectionStrategy.Eager,
  styleUrl: './game-list.css'
})
export class GameList implements OnChanges, OnDestroy {
  readonly tr = translateUi;

  feedback=inject(Feedback);
  drafts=inject(ReviewDrafts);
  readonly limits = TEXT_LIMITS;
  saveError='';
  draftRestored=false;
  preserveDraft(){this.drafts.save(this.editingGame);}
  discardDraft(){this.drafts.clear(this.editingGame.rawgId);this.isModalOpen=false;this.saveError='';}

  gameService = inject(GameService);
  cdr = inject(ChangeDetectorRef);
  router = inject(Router);

  @Input() profileId=0;
  private http=inject(HttpClient);
  private catalogRequest?:Subscription;
  private detailRequest?:Subscription;
  steamIds=signal(new Set<number>());
  steamGame=signal<{title:string;rawgId:number}|null>(null);
  progress=signal<{minutes:number|null;badges:{name:string;unlocked:boolean}[]|null;synced:string}|null>(null);
  unavailable=signal(false);
  hours=(n:number)=>Math.floor(n/60)+' h '+n%60+' min';
  get earned(){return this.progress()?.badges?.filter(b=>b.unlocked)??[];}
  closeSteam(){
    this.detailRequest?.unsubscribe();
    this.steamGame.set(null);
    this.progress.set(null);
  }
  openSteam(item:LibraryEntry,event?:Event){
    event?.stopPropagation();
    this.closeSteam();
    this.steamGame.set(item.game);
    this.unavailable.set(false);
    this.detailRequest=this.http.get<NonNullable<ReturnType<typeof this.progress>>>(
      environment.apiUrl+'/steam/profiles/'+this.profileId+'/'+item.game.rawgId
    ).subscribe({next:p=>this.progress.set(p),error:()=>this.unavailable.set(true)});
  }

  @Input() games: LibraryEntry[] = [];
  @Input() isOwner: boolean = false;
  @Output() listUpdated = new EventEmitter<void>();

  stats = { total: 0, completed: 0, playing: 0, platinum: 0 };
  isModalOpen = false;
  editingGame: any = {};
  isSaving = false;
  favoriteBusy=false;
  sortColumn: string = '';
  sortDirection: 'asc' | 'desc' = 'asc';
  reviewSelecionada: any = null;
  gameParaRemover: any = null;

  query = '';
  statusFilter = '';
  platformFilter = '';
  readonly platforms=GAME_PLATFORMS;
  favoritesOnly = false;
  filteredGames: LibraryEntry[] = [];
  page = 1;
  readonly pageSize = 24;
  visibleGames: LibraryEntry[] = [];
  private queryTimer?: ReturnType<typeof setTimeout>;
  scheduleSearch(){
    clearTimeout(this.queryTimer);
    this.queryTimer=setTimeout(()=>{this.updateView();this.cdr.markForCheck();},180);
  }
  ngOnDestroy(){this.catalogRequest?.unsubscribe();this.closeSteam();clearTimeout(this.queryTimer);this.drafts.flush();}
  setPage(page:number){
    this.page=Math.max(1,Math.min(page,this.pages));
    this.visibleGames=this.filteredGames.slice((this.page-1)*this.pageSize,this.page*this.pageSize);
  }
  get pages() { return Math.max(1,Math.ceil(this.filteredGames.length/this.pageSize)); }
  hasExternalPlaytime = false;

  ngOnChanges(changes: SimpleChanges) {
    if(changes['profileId']||changes['games']){
      this.catalogRequest?.unsubscribe();
      this.closeSteam();
      this.steamIds.set(new Set());
      if(this.profileId && this.games.length){
        this.catalogRequest=this.http.get<number[]>(environment.apiUrl+'/steam/profiles/'+this.profileId)
          .subscribe({next:ids=>this.steamIds.set(new Set(ids)),error:()=>this.steamIds.set(new Set())});
      }
    }
    if(changes['games']) { this.hasExternalPlaytime=this.games.some(g=>g.externalProgress?.some(p=>p.playtimeMinutes!==null)); this.updateView(false); this.calcularStats(); }
  }
  updateView(resetPage=true) {
    clearTimeout(this.queryTimer);
    this.filteredGames=selectLibrary(this.games,{
      query:this.query,status:this.statusFilter,platform:this.platformFilter,favoritesOnly:this.favoritesOnly,
      sort:(this.sortColumn || 'default') as LibrarySort,direction:this.sortDirection
    });
    this.setPage(resetPage?1:this.page);
  }
  aplicarOrdenacaoPadrao() { this.sortColumn='';this.sortDirection='asc';this.updateView(); }
  limparOrdenacao() { this.aplicarOrdenacaoPadrao(); }
  changeSort(value:string) {
    this.sortColumn=value==='default'?'':value;
    this.sortDirection=['score','updatedAt','playtime'].includes(value)?'desc':'asc';
    this.updateView();
  }
  ordenar(coluna: string) {
    if(this.sortColumn===coluna)this.sortDirection=this.sortDirection==='asc'?'desc':'asc';
    else {this.sortColumn=coluna;this.sortDirection=['score','updatedAt','playtime'].includes(coluna)?'desc':'asc';}
    this.updateView();
  }
  clearFilters(){this.query='';this.statusFilter='';this.platformFilter='';this.favoritesOnly=false;this.updateView();}

  getSortIcon(coluna: string): string {
    if (this.sortColumn !== coluna) return '↕';
    return this.sortDirection === 'asc' ? '▲' : '▼';
  }

  toggleFavorite(item: any, event: Event) {
    event.stopPropagation();
    event.preventDefault();
    if(this.favoriteBusy)return;
    this.favoriteBusy=true;
    const novoStatus=!item.favorite;
    this.gameService.addGameToList({rawgId:item.game.rawgId,isFavorite:novoStatus}).subscribe({
      next:()=>{this.favoriteBusy=false;this.listUpdated.emit();this.cdr.detectChanges();},
      error:err=>{this.favoriteBusy=false;this.feedback.error(err);this.cdr.detectChanges();}
    });
  }

  navegarParaJogo(item: any) {
    if(this.steamIds().has(item.game.rawgId))return this.openSteam(item);
    this.router.navigate(['/game', item.game.rawgId]);
  }

  statusLabel(status:string) {
    return this.tr(gameStatuses[status] ?? status);
  }

  getStatusColor(status: string): string {
    const colors: any = {
      'PLAYING': '#4caf50',
      'COMPLETED': '#2196f3',
      'PLATINUM': '#00e5ff',
      'DROPPED': '#f44336',
      'PLAN_TO_PLAY': '#9e9e9e'
    };
    return colors[status] || '#000';
  }

  abrirEdicao(item: any, event: Event) {
    event.stopPropagation();
    const temSpoiler = Boolean(item.spoiler || item.isSpoiler || item.reviewIsSpoiler);

    this.editingGame = {
      rawgId: item.game.rawgId,
      title: item.game.title,
      status: item.status,
      score: item.score,
      review: item.review,
      isSpoiler: temSpoiler,
      isHidden: !!item.hidden,
      platform: item.platform ?? null,
      updatePlatform: true
    };
    const recovered=this.drafts.restore(this.editingGame.rawgId);
    this.draftRestored=!!recovered;
    if(recovered)this.editingGame={...this.editingGame,...recovered};
    this.saveError='';
    this.isModalOpen = true;
  }

  fecharModal(saved=false) {
    if(this.isSaving)return;
    if(!saved)this.preserveDraft();
    this.isModalOpen = false;
  }

  validarScore() {
    this.editingGame.score = Math.min(10, Math.max(0, Math.floor(this.editingGame.score || 0)));
  }

  salvarAlteracoes() {
    if(this.isSaving)return;
    this.saveError=reviewLimitError(this.editingGame.review);this.preserveDraft();
    if(this.saveError)return;
    this.isSaving = true;
    this.gameService.addGameToList(this.editingGame).subscribe({
      next: () => {
        this.isSaving = false;
        this.drafts.clear(this.editingGame.rawgId);
        this.fecharModal(true);
        this.listUpdated.emit();
      },
      error: (err) => {this.isSaving=false;this.saveError=errorMessage(err);this.cdr.detectChanges();}
    });
  }

  removerJogo(item: any, event?: Event) {
    if (event) event.stopPropagation();
    this.gameParaRemover = item;
  }

  confirmarRemocao() {
    if (!this.gameParaRemover) return;

    this.gameService.deleteGame(this.gameParaRemover.id).subscribe({
      next: () => {
        this.listUpdated.emit();
        this.gameParaRemover = null;
      },
      error: () => {
        this.feedback.show('Erro ao remover jogo.');
        this.gameParaRemover = null;
      }
    });
  }

  cancelarRemocao() {
    this.gameParaRemover = null;
  }

  lerReview(item: any, event: Event) {
    event.stopPropagation();
    const temSpoiler = Boolean(item.spoiler || item.isSpoiler || item.reviewIsSpoiler);
    this.reviewSelecionada = {
      title: item.game.title,
      text: item.review,
      score: item.score,
      isSpoiler: temSpoiler,
      showSpoilerText: false
    };
  }

  toggleSpoilerReviewModal() {
    if (this.reviewSelecionada) {
      this.reviewSelecionada.showSpoilerText = !this.reviewSelecionada.showSpoilerText;
      this.cdr.detectChanges();
    }
  }

  fecharReview() {
    this.reviewSelecionada = null;
  }

  trackByGameId(index: number, item: any) {
    return item.id;
  }

  calcularStats() {
    this.stats.total = this.games.length;
    this.stats.completed = this.games.filter(g => g.status === 'COMPLETED').length;
    this.stats.playing = this.games.filter(g => g.status === 'PLAYING').length;
    this.stats.platinum = this.games.filter(g => g.status === 'PLATINUM').length;
  }
}
