import { gameStatuses, translate as translateUi } from '../../i18n';
import { PlatformBadge } from '../platform-badge/platform-badge';
import { TEXT_LIMITS } from '../../shared/text-limits';
import { SafetyActions } from '../../components/safety-actions/safety-actions';
import { Feedback, errorMessage } from '../../services/feedback';
import { Component, Input, OnInit, OnDestroy, inject, ChangeDetectorRef, ChangeDetectionStrategy } from '@angular/core';
import { DatePipe, CommonModule } from '@angular/common';
import { FormsModule } from '@angular/forms';
import { Subscription } from 'rxjs';
import { ActivityService, Draft, Filters } from '../../services/activity';
import { CommunityService } from '../../services/community';
import { RouterModule } from '@angular/router';

@Component({
  selector: 'app-feed',
  standalone: true,
  imports: [PlatformBadge, SafetyActions, CommonModule, DatePipe, FormsModule, RouterModule],
  templateUrl: './feed.html',
  changeDetection: ChangeDetectionStrategy.Eager,
  styleUrl: './feed.css'
})
export class Feed implements OnInit, OnDestroy {
  readonly tr = translateUi;

  @Input() games: {id:number;title:string}[] = [];
  readonly scopes = [['ALL','Minha rede'],['FOLLOWING','Seguindo'],['FRIENDS','Amigos'],['MINE','Só eu']];
  filters: Filters = {scope:'ALL',kind:'ALL',hideSpoilers:false};
  draft: Draft = {text:'',spoiler:false,gameId:null};
  saving = false;
  private request?: Subscription;
  private draftKey = '';

  keepDraft() {
    if (!this.myId) return;
    try {
      if(this.draft.text || this.draft.gameId || this.draft.spoiler || this.draft.sensitive)
        sessionStorage.setItem(this.draftKey,JSON.stringify(this.draft));
      else sessionStorage.removeItem(this.draftKey);
    } catch { /* Storage may be disabled; keep the draft in memory. */ }
  }

  publish() {
    if(this.saving || !this.draft.text.trim() || this.draft.text.length>this.limits.POST) return;
    this.saving=true;
    this.activityService.publish(this.draft).subscribe({
      next:()=>{
        this.saving=false;
        this.draft={text:'',spoiler:false,gameId:null};
        this.keepDraft();
        if(!['ALL','MINE'].includes(this.filters.scope)) this.filters.scope='ALL';
        if(!['ALL','POST'].includes(this.filters.kind)) this.filters.kind='ALL';
        this.feedback.show('Publicação enviada.');
        this.reload();
      },
      error:err=>{this.saving=false;this.feedback.error(err);this.cdr.markForCheck();}
    });
  }

  saveEdit(item:any) {
    if(item.pending || !item.edit.text.trim()) return;
    item.pending=true;
    this.activityService.edit(item.id,item.edit).subscribe({
      next:()=>{
        item.pending=false;
        item.reviewText=item.edit.text.trim();
        item.reviewSpoiler=item.edit.spoiler;
        item.sensitive=!!item.edit.sensitive;
        item.edit=null;
        if(item.sensitive) this.reload();
        item.showSpoilerText=false;
        if(this.filters.hideSpoilers && item.reviewSpoiler) this.activities=this.activities.filter(a=>a.id!==item.id);
        this.cdr.markForCheck();
      },
      error:err=>{item.pending=false;this.feedback.error(err);this.cdr.markForCheck();}
    });
  }

  remove(item:any) {
    if(item.pending || !confirm(this.tr('Excluir esta publicação e ocultar seus comentários?'))) return;
    item.pending=true;
    this.activityService.remove(item.id).subscribe({
      next:()=>{this.activities=this.activities.filter(a=>a.id!==item.id);this.cdr.markForCheck();},
      error:err=>{item.pending=false;this.feedback.error(err);this.cdr.markForCheck();}
    });
  }

  reload() {
    this.request?.unsubscribe();
    this.activities=[];
    this.loading=false;
    this.nextCursor=null;
    this.hasMore=true;
    this.loadMore();
  }

  ngOnDestroy(){ this.request?.unsubscribe(); }

  readonly limits = TEXT_LIMITS;

  feedback=inject(Feedback);

  activityService = inject(ActivityService);
  communityService = inject(CommunityService);
  cdr = inject(ChangeDetectorRef);

  activities: any[] = [];
  myId: number = 0;

  nextCursor: number | null = null;
  hasMore = true;
  loading = false;
  feedError = false;

  ngOnInit() {
    this.myId = Number(localStorage.getItem('userId'));
    this.draftKey='mgl:feed:'+this.myId;
    try {
      const saved=JSON.parse(sessionStorage.getItem(this.draftKey) || 'null');
      if(this.myId && typeof saved?.text==='string') this.draft=saved;
    } catch { /* Ignore invalid local drafts. */ }
    this.loadMore();
  }

  loadMore() {
    if (this.loading || !this.hasMore) return;
    this.loading = true;
    this.feedError = false;
    this.request=this.activityService.getFeed(this.nextCursor,this.filters).subscribe({
      next: data => {
        const seen = new Set(this.activities.map(a => a.id));
        this.activities.push(...data.items.filter(a => !seen.has(a.id)).map(a => ({
          ...a, showComments: false, showSpoilerText: false
        })));
        this.hasMore = data.hasMore;
        this.nextCursor = data.nextCursor;
        this.loading = false;
        this.cdr.markForCheck();
      },
      error: () => { this.loading = false; this.feedError = true; this.cdr.markForCheck(); }
    });
  }

  toggleSpoiler(item: any) {
    item.showSpoilerText = !item.showSpoilerText;
    this.cdr.markForCheck();
  }

  toggleLike(item: any) {
    item.likedByMe = !item.likedByMe;
    item.likesCount += item.likedByMe ? 1 : -1;

    this.communityService.toggleLike(item.id).subscribe({
      error: () => {
        item.likedByMe = !item.likedByMe;
        item.likesCount += item.likedByMe ? 1 : -1;
        this.feedback.show('Erro ao curtir');
      }
    });
  }

  toggleComments(item: any) {
    item.showComments = !item.showComments;
  }

  enviarComentario(item: any, inputHtml: HTMLInputElement | HTMLTextAreaElement) {
    const texto = inputHtml.value;
    if (!texto.trim()) return;
    if(texto.length>this.limits.COMMENT){this.feedback.show('Comentário acima do limite. Seu texto foi preservado.');return;}

    this.communityService.postComment(item.id, texto).subscribe({
      next: (novoComentario) => {
        item.comments = [...(item.comments || []), novoComentario];
        inputHtml.value = '';
        this.cdr.markForCheck();
      },
      error: () => this.feedback.show('Erro ao comentar')
    });
  }

  podeDeletarComentario(comment: any, activityUser: any): boolean {
    if (!this.myId) return false;
    return comment.user?.id === this.myId || activityUser?.id === this.myId;
  }

  deletarComentario(item: any, commentId: number) {
    const backupComments = [...(item.comments || [])];
    item.comments = item.comments.filter((c: any) => c.id !== commentId);
    this.cdr.markForCheck();

    this.communityService.deleteComment(item.id, commentId).subscribe({
      error: () => {
        item.comments = backupComments;
        this.cdr.markForCheck();
        this.feedback.show('Erro ao deletar comentário.');
      }
    });
  }

  hasAction(item: any, type: string): boolean {
    return item.types?.includes(type);
  }

  getRatingValue(item: any): number | null {
    const score = item.ratingValue ?? item.score ?? item.ratingScore;

    if (score !== undefined && score !== null && Number(score) > 0) {
      return Number(score);
    }
    return null;
  }

  temNota(item: any): boolean {
    return this.getRatingValue(item) !== null;
  }

  getActionText(type: string): string {
    switch(type) {
      case 'ADDED_TO_LIST': return 'adicionou à biblioteca';
      case 'CHANGED_STATUS': return 'alterou o status para';
      case 'RATED': return 'deu nota';
      case 'REVIEWED': return 'fez uma review de';
      default: return 'atualizou';
    }
  }

  formatStatus(status: string): string {
    if (!status) return '';
    return gameStatuses[status] ?? status.replace(/_/g, ' ').toLowerCase();
  }
}
