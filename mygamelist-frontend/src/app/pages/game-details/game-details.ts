import { Modal } from '../../modal';
import { translate as translateUi } from '../../i18n';
import { Avatar } from '../../shared/avatar';
import { PlatformCommunity } from '../../components/platform-community/platform-community';
import { GameFriends } from '../../components/game-friends/game-friends';
import { GameEntryOptions } from '../../components/game-entry-options/game-entry-options';
import { PlatformBadge } from '../../components/platform-badge/platform-badge';
import { TEXT_LIMITS, reviewLimitError } from '../../shared/text-limits';
import { ReviewDrafts } from '../../services/review-drafts';
import { SafetyActions } from '../../components/safety-actions/safety-actions';
import { Feedback, errorMessage } from '../../services/feedback';
import { Component, inject, OnInit, ChangeDetectorRef, ChangeDetectionStrategy } from '@angular/core';
import { CommonModule } from '@angular/common';
import { ActivatedRoute, RouterModule } from '@angular/router';
import { FormsModule } from '@angular/forms';
import { forkJoin } from 'rxjs';
import {
  GameService, GameHubData, RelatedGame, GameStore,
  GameAchievement, GameScreenshot, GameTrailer
} from '../../services/game';

interface ChartBar {
  score: number;
  count: number;
  heightPc: number;
}

import { ListShelf } from '../../components/custom-lists/list-shelf';

@Component({
  selector: 'app-game-details',
  standalone: true,
  imports: [Modal, Avatar, ListShelf, GameFriends, PlatformCommunity, GameEntryOptions, PlatformBadge, SafetyActions, CommonModule, RouterModule, FormsModule],
  templateUrl: './game-details.html',
  changeDetection: ChangeDetectionStrategy.Eager,
  styleUrl: './game-details.css'
})
export class GameDetails implements OnInit {
  readonly tr = translateUi;

  drafts=inject(ReviewDrafts);
  readonly limits = TEXT_LIMITS;
  saveError='';
  draftRestored=false;
  preserveDraft(){this.drafts.save(this.editingGame);}
  discardDraft(){this.drafts.clear(this.editingGame.rawgId);this.isModalOpen=false;this.saveError='';}

  feedback=inject(Feedback);

  route = inject(ActivatedRoute);
  gameService = inject(GameService);
  cdr = inject(ChangeDetectorRef);

  data: GameHubData | null = null;
  isLoading = true;
  chartData: ChartBar[] = [];

  isModalOpen = false;
  isSaving = false;
  editingGame: any = {};

  additions: RelatedGame[] = [];
  series: RelatedGame[] = [];
  stores: GameStore[] = [];
  achievements: GameAchievement[] = [];
  screenshots: GameScreenshot[] = [];
  trailers: GameTrailer[] = [];

  showAllAchievements = false;
  lightboxIndex: number | null = null;
  activeTrailer: GameTrailer | null = null;

  ngOnInit() {
    this.route.paramMap.subscribe(params => {
      const id = params.get('id');
      if (id) this.carregarHub(id);
    });
  }

  restricted=false;
  hubFailed=false;
  private hubRequest=0;
  carregarHub(id: string) {
    const request=++this.hubRequest;
    this.restricted=this.hubFailed=false;
    if(String(this.data?.externalId)!==id) this.data=null;
    this.isLoading = true;
    this.resetExtras();

    this.gameService.getGameHub(id).subscribe({
      next: (res) => {
        if(request!==this.hubRequest) return;
        if (res.latestReviews) {
          res.latestReviews = res.latestReviews.map((r: any) => ({
            ...r,
            showSpoilerText: false
          }));
        }
        this.data = res;
        this.processarGraficoDeNotas(res.scoreDistribution);
        this.isLoading = false;
        this.cdr.detectChanges();
        this.carregarExtras(id);
      },
      error: (err) => {
        if(request!==this.hubRequest) return;
        this.data=null;
        this.restricted=err.status===403;
        this.hubFailed=true;
        this.isLoading = false;
        this.cdr.markForCheck();
      }
    });
  }

  private resetExtras() {
    this.additions = [];
    this.series = [];
    this.stores = [];
    this.achievements = [];
    this.screenshots = [];
    this.trailers = [];
    this.showAllAchievements = false;
    this.lightboxIndex = null;
    this.activeTrailer = null;
  }

  private carregarExtras(rawgId: string) {
    forkJoin({
      additions: this.gameService.getAdditions(rawgId),
      series: this.gameService.getGameSeries(rawgId),
      stores: this.gameService.getStores(rawgId),
      achievements: this.gameService.getAchievements(rawgId)
    }).subscribe({
      next: ({ additions, series, stores, achievements }) => {
        this.additions = additions;
        this.series = series;
        this.stores = stores;
        this.achievements = [...achievements].sort((a, b) => a.percent - b.percent);
        this.cdr.detectChanges();
      },
      error: (err) => console.error('Erro ao carregar dados extras da RAWG:', err)
    });

    this.gameService.getScreenshots(rawgId).subscribe({
      next: (res) => {
        this.screenshots = res;
        this.cdr.detectChanges();
      },
      error: (err) => console.error('Erro ao carregar screenshots:', err)
    });

    this.gameService.getTrailers(rawgId).subscribe({
      next: (res) => {
        this.trailers = res;
        this.cdr.detectChanges();
      },
      error: (err) => console.error('Erro ao carregar trailers:', err)
    });
  }

  get visibleAchievements(): GameAchievement[] {
    return this.showAllAchievements ? this.achievements : this.achievements.slice(0, 6);
  }

  toggleShowAchievements() {
    this.showAllAchievements = !this.showAllAchievements;
  }

  rarityClass(percent: number): string {
    if (percent < 10) return 'rarity-legendary';
    if (percent < 40) return 'rarity-rare';
    return 'rarity-common';
  }

  metacriticClass(score: number | null): string {
    if (score == null) return '';
    if (score >= 75) return 'meta-high';
    if (score >= 50) return 'meta-mid';
    return 'meta-low';
  }

  openLightbox(index: number) {
    this.lightboxIndex = index;
  }

  closeLightbox() {
    this.lightboxIndex = null;
  }

  nextScreenshot(event: MouseEvent) {
    event.stopPropagation();
    if (this.lightboxIndex === null) return;
    this.lightboxIndex = (this.lightboxIndex + 1) % this.screenshots.length;
  }

  prevScreenshot(event: MouseEvent) {
    event.stopPropagation();
    if (this.lightboxIndex === null) return;
    this.lightboxIndex = (this.lightboxIndex - 1 + this.screenshots.length) % this.screenshots.length;
  }

  playTrailer(trailer: GameTrailer) {
    this.activeTrailer = trailer;
  }

  closeTrailer() {
    this.activeTrailer = null;
  }

  toggleSpoiler(rev: any) {
    rev.showSpoilerText = !rev.showSpoilerText;
    this.cdr.detectChanges();
  }

  processarGraficoDeNotas(distributionMap: { [key: string]: number } | undefined) {
    if (!distributionMap) {
      this.chartData = [];
      return;
    }

    let maxCount = 0;
    Object.values(distributionMap).forEach(count => {
      if (count > maxCount) maxCount = count;
    });

    this.chartData = Array.from({ length: 10 }, (_, i) => {
      const score = i + 1;
      const count = distributionMap[score.toString()] || distributionMap[score] || 0;
      return {
        score,
        count,
        heightPc: maxCount > 0 ? (count / maxCount) * 100 : 0
      };
    });
  }

  trackByScore(index: number, item: ChartBar) {
    return item.score;
  }

  abrirModal() {
    if (!this.data) return;

    this.editingGame = {
      rawgId: this.data.externalId,
      title: this.data.title,
      coverUrl: this.data.coverUrl,
      status: this.data.userStatus || 'PLAN_TO_PLAY',
      score: this.data.userScore || 0,
      review: this.data.myReview || '',
      isSpoiler: this.data.myReviewSpoiler,
      isHidden: !!this.data.myHidden,
      platform: this.data.myPlatform ?? null,
      updatePlatform: true
    };

    const recovered=this.drafts.restore(this.editingGame.rawgId);
    this.draftRestored=!!recovered;
    if(recovered)this.editingGame={...this.editingGame,...recovered};
    this.saveError='';
    this.isModalOpen = true;
    this.cdr.detectChanges();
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
        this.isSaving = false;
        this.drafts.clear(this.editingGame.rawgId);
        this.fecharModal(true);
        if (this.data) this.carregarHub(this.data.externalId.toString());
      },
      error: (err) => {
        this.saveError=errorMessage(err);
        this.isSaving = false;
        this.cdr.detectChanges();
      }
    });
  }

  getScoreColor(score: number): string {
    if (score >= 9) return '#4caf50';
    if (score >= 7) return '#2196f3';
    if (score >= 5) return '#ff9800';
    return '#f44336';
  }

  getStatusLabel(status: string): string {
    const map: any = {
      'PLAYING': 'Jogando',
      'COMPLETED': 'Zerado',
      'PLATINUM': 'Platinado',
      'PLAN_TO_PLAY': 'Quero Jogar',
      'DROPPED': 'Larguei'
    };
    return map[status] || status;
  }

  votar(rev: any, type: 'LIKE' | 'DISLIKE') {
    if(rev.voteBusy)return;
    const previous={myVote:rev.myVote,likesCount:rev.likesCount,dislikesCount:rev.dislikesCount,voteScore:rev.voteScore};
    const reviewId = rev.reviewId || rev.id;

    if (!reviewId) {
      console.error("❌ ERRO CRÍTICO: ID da review veio nulo/undefined!", rev);
      return;
    }

    rev.voteBusy=true;
    if (rev.myVote === type) {
      rev.myVote = null;
      if (type === 'LIKE') rev.likesCount--;
      else rev.dislikesCount--;
    } else {
      if (rev.myVote === 'LIKE') rev.likesCount--;
      if (rev.myVote === 'DISLIKE') rev.dislikesCount--;

      rev.myVote = type;
      if (type === 'LIKE') rev.likesCount++;
      else rev.dislikesCount++;
    }

    rev.voteScore = (rev.likesCount * 2) - rev.dislikesCount;

    this.gameService.voteReview(reviewId, type).subscribe({
      next:()=>{rev.voteBusy=false;this.cdr.detectChanges();},
      error: (err) => {
        Object.assign(rev,previous);rev.voteBusy=false;this.feedback.error(err);this.cdr.detectChanges();
      }
    });
  }
}
