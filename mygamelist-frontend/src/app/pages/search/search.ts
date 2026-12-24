import { translate as translateUi } from '../../i18n';
import { CATALOG_CONSOLES } from '../../shared/game-platforms';
import { GameEntryOptions } from '../../components/game-entry-options/game-entry-options';
import { TEXT_LIMITS, reviewLimitError } from '../../shared/text-limits';
import { Feedback, errorMessage } from '../../services/feedback';
import { ReviewDrafts } from '../../services/review-drafts';
import { Component, inject, OnInit, ChangeDetectorRef, DestroyRef, ChangeDetectionStrategy } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { CommonModule } from '@angular/common';
import { GameService, RecommendationResponse } from '../../services/game';
import { CommunityService } from '../../services/community';
import { UserService } from '../../services/user';
import { catchError, of, Subject, timer } from 'rxjs';
import { map, switchMap } from 'rxjs/operators';
import { RouterModule, Router } from '@angular/router';

@Component({
  selector: 'app-search',
  standalone: true,
  imports: [GameEntryOptions, FormsModule, CommonModule, RouterModule],
  templateUrl: './search.html',
  changeDetection: ChangeDetectionStrategy.Eager,
  styleUrl: './search.css'
})
export class Search implements OnInit {
  readonly tr = translateUi;

  feedback=inject(Feedback);
  drafts=inject(ReviewDrafts);
  readonly limits = TEXT_LIMITS;
  saveError='';
  draftRestored=false;
  preserveDraft(){this.drafts.save(this.editingGame);}
  discardDraft(){this.drafts.clear(this.editingGame.rawgId);this.isModalOpen=false;this.saveError='';}

  gameService = inject(GameService);
  communityService = inject(CommunityService);
  userService = inject(UserService);
  cdr = inject(ChangeDetectorRef);
  router = inject(Router);

  private destroyRef = inject(DestroyRef);
  recommendations: RecommendationResponse | null = null;
  recommendationsLoading = false;
  recommendationsError = '';
  private recommendationRequest = 0;
  readonly genreNames: Record<string,string> = {
    action:'Ação', indie:'Indie', adventure:'Aventura', 'role-playing-games-rpg':'RPG', strategy:'Estratégia', shooter:'Tiro', casual:'Casual', simulation:'Simulação', puzzle:'Puzzle', arcade:'Arcade', platformer:'Plataforma', racing:'Corrida', sports:'Esportes', fighting:'Luta', family:'Família', 'board-games':'Tabuleiro', educational:'Educacional', card:'Cartas', 'massively-multiplayer':'Multijogador massivo'
  };

  query = '';
  genre = '';
  minMetacritic: number | null = null;
  ordering = '';
  console = '';
  readonly consoles=CATALOG_CONSOLES;
  draftFilters: {genre:string;minMetacritic:number|null;ordering:string;console:string} = {genre:'',minMetacritic:null,ordering:'',console:''};
  get activeFilterCount(){return Number(!!this.genre)+Number(this.minMetacritic!==null)+Number(!!this.ordering)+Number(!!this.console);}
  openFilters(dialog:HTMLDialogElement){this.draftFilters={genre:this.genre,minMetacritic:this.minMetacritic,ordering:this.ordering,console:this.console};dialog.showModal();}
  applyFilters(dialog:HTMLDialogElement){Object.assign(this,this.draftFilters);dialog.close();this.queueSearch(1);}
  resetDraftFilters(){this.draftFilters={genre:'',minMetacritic:null,ordering:'',console:''};}
  searchError = '';
  hasMore = false;
  get hasSearch(): boolean { return !!(this.query.trim() || this.genre || this.minMetacritic != null || this.ordering || this.console); }
  filtersChanged() { this.queueSearch(1); }
  clearFilters() { this.genre='';this.minMetacritic=null;this.ordering='';this.console='';this.queueSearch(1); }
  private queueSearch(page: number) {
    this.searchError='';
    if(page===1){this.games=[];this.currentPage=1;this.hasMore=false;}
    this.isLoading=this.hasSearch;
    this.searchSubject.next({query:this.query.trim(),page,genre:this.genre,minMetacritic:this.minMetacritic,ordering:this.ordering,console:this.console,active:this.hasSearch});
    this.cdr.markForCheck();
  }

  games: any[] = [];
  trendingGames: any[] = [];
  displayTrendingGames: any[] = [];
  currentPage = 1;
  isLoading = false;
  isSaving = false;

  userGameIds: Set<number> = new Set();
  private searchSubject = new Subject<{query:string;page:number;genre:string;minMetacritic:number|null;ordering:string;console:string;active:boolean}>();

  isModalOpen = false;
  editingGame: any = {};

  ngOnInit() {
    this.carregarColecaoUsuario();
    this.carregarTrending();
    this.carregarRecomendacoes();

    this.searchSubject.pipe(
      switchMap(params => {
        if (!params.active) return of({params,results:[] as any[],more:false,error:''});
        return timer(300).pipe(switchMap(() => this.gameService.searchPage(params.query,params.page,params)),
          // Carry the request snapshot so pagination never mixes different filters.
          map(page => ({params,results:page.items,more:page.more,error:''})),
          catchError(error => of({params,results:[] as any[],more:false,error:errorMessage(error)})));
      }),
      takeUntilDestroyed(this.destroyRef)
    ).subscribe(({params,results,more,error}) => {
      this.searchError=error;this.isLoading=false;
      if(!error){
        this.games=params.page===1?results:[...new Map([...this.games,...results].map(game=>[game.id,game])).values()];
        this.currentPage=params.page;this.hasMore=more;
      }
      this.cdr.detectChanges();
    });
  }

  get selectedGenreSlugs(): string[] { return this.recommendations?.genres.map(g=>g.genre) || []; }
  genreLabel(slug: string): string { return this.genreNames[slug] || slug; }
  recommendationReason(genres: string[]): string { return genres.map(g=>this.tr(this.genreLabel(g))).join(' + '); }
  carregarRecomendacoes() {
    if (!localStorage.getItem('token')) return;
    const request=++this.recommendationRequest;
    this.recommendationsLoading=true;this.recommendationsError='';
    this.gameService.getRecommendations().pipe(takeUntilDestroyed(this.destroyRef)).subscribe({
      next: response=>{
        if(request!==this.recommendationRequest)return;
        this.recommendations={...response,games:response.games.filter(g=>!this.userGameIds.has(g.rawgId))};
        this.recommendationsLoading=false;this.cdr.detectChanges();
      },
      error: ()=>{
        if(request!==this.recommendationRequest)return;
        this.recommendationsLoading=false;
        this.recommendationsError='Não foi possível carregar suas recomendações agora.';
        this.cdr.detectChanges();
      }
    });
  }

  carregarTrending() {
    this.gameService.getTrendingGames(10).subscribe({
      next: (res: any[]) => {
        this.trendingGames = res || [];
        this.displayTrendingGames = [...this.trendingGames, ...this.trendingGames];
        this.cdr.detectChanges();
      },
      error: (err) => console.error('Erro ao carregar trending:', err)
    });
  }

  carregarColecaoUsuario() {
    const userId = localStorage.getItem('userId');
    if (userId) {
      this.communityService.getUserList(Number(userId)).subscribe({
        next: (dados: any[]) => {
          this.userGameIds = new Set(dados.map(item => item.game.rawgId));
          if(this.recommendations)this.recommendations.games=this.recommendations.games.filter(g=>!this.userGameIds.has(g.rawgId));
          this.cdr.detectChanges();
        },
        error: (err) => console.error('Erro ao carregar coleção:', err)
      });
    }
  }

  onSearchInput(event: Event) {
    this.query=(event.target as HTMLInputElement).value;
    this.queueSearch(1);
  }

  carregarMais() {
    if(this.isLoading || !this.hasMore)return;
    this.queueSearch(this.currentPage+1);
  }

  estaNaLista(gameId: number): boolean {
    return this.userGameIds.has(gameId);
  }

  adicionar(game: any) {
    const id = game.rawgId || game.id;
    if (this.estaNaLista(id)) return;

    this.editingGame = {
      rawgId: id,
      title: game.title || game.name,
      status: 'PLAN_TO_PLAY',
      score: 0,
      review: '',
      isSpoiler: false,
      isHidden: false,
      platform: null,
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

  verificarStatus() {
    if (this.editingGame.status === 'PLAN_TO_PLAY') {
      this.editingGame.score = 0;
      // Keep the review draft when changing status.
      this.editingGame.isSpoiler = false;
    }
  }

  validarScore() {
    this.editingGame.score = Math.min(10, Math.max(0, Math.floor(this.editingGame.score || 0)));
  }

  salvar() {
    if (this.isSaving) return;
    this.validarScore();
    if(this.isSaving)return;
    this.saveError=reviewLimitError(this.editingGame.review);this.preserveDraft();
    if(this.saveError)return;
    this.isSaving = true;

    this.gameService.addGameToList(this.editingGame).subscribe({
      next: () => {
        this.userGameIds.add(this.editingGame.rawgId);
        if(this.recommendations)this.recommendations.games=this.recommendations.games.filter(g=>!this.userGameIds.has(g.rawgId));
        this.carregarRecomendacoes();
        this.isSaving=false;
        this.drafts.clear(this.editingGame.rawgId);
        this.fecharModal(true);
        this.isSaving = false;
        this.cdr.detectChanges();
      },
      error: (err) => {
        this.saveError=errorMessage(err);
        this.isSaving = false;
        this.cdr.detectChanges();
      }
    });
  }
}
