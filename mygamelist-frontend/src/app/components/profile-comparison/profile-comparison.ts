import { translate as translateUi } from '../../i18n';
import { Component, ElementRef, OnChanges, OnDestroy, computed, inject, input, signal, viewChild, ChangeDetectionStrategy } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { environment } from '../../../environments/environment';
import { errorMessage } from '../../services/feedback';

interface Match {
  rawgId: number;
  title: string;
  coverUrl: string | null;
  mine: number | null;
  theirs: number | null;
}
interface Comparison {
  name: string;
  compatibility: number | null;
  paired: number;
  minimum: number;
  myTotal: number;
  theirTotal: number;
  ratings: number | null;
  genres: number | null;
  overlap: number | null;
  sameFavorite: boolean | null;
  sharedGenres: string[];
  common: Match[];
}

@Component({
  selector: 'app-profile-comparison',
  imports: [RouterLink],
  templateUrl: './profile-comparison.html',
  changeDetection: ChangeDetectionStrategy.Eager,
  styleUrl: './profile-comparison.css'
})
export class ProfileComparison implements OnChanges, OnDestroy {
  readonly tr = translateUi;

  readonly target = input.required<number>();
  private dialog = viewChild.required<ElementRef<HTMLDialogElement>>('panel');
  private http = inject(HttpClient);
  private request?: Subscription;
  readonly data = signal<Comparison | null>(null);
  readonly failure = signal('');
  readonly order = signal('Todos');
  readonly limit = signal(8);
  readonly labels: Record<string,string> = {
    action:'Ação', indie:'Indie', adventure:'Aventura', 'role-playing-games-rpg':'RPG',
    strategy:'Estratégia', shooter:'Tiro', casual:'Casual', simulation:'Simulação',
    puzzle:'Puzzle', arcade:'Arcade', platformer:'Plataforma', racing:'Corrida',
    sports:'Esportes', fighting:'Luta', family:'Família', 'board-games':'Tabuleiro',
    educational:'Educacional', card:'Cartas', 'massively-multiplayer':'MMO'
  };
  readonly games = computed(() => {
    const list = this.data()?.common ?? [];
    const order = this.order();
    if (order === 'Todos') return list;
    const gap = (game: Match) => Math.abs(game.mine! - game.theirs!);
    return list.filter(g => g.mine != null && g.theirs != null)
      .sort((a,b) => (gap(a)-gap(b)) * (order === 'Mais próximas' ? 1 : -1));
  });
  readonly visible = computed(() => this.games().slice(0,this.limit()));

  open() {
    const panel = this.dialog().nativeElement;
    if (!panel.open) panel.showModal();
    this.clear();
    panel.scrollTop = 0;
    this.request = this.http.get<Comparison>(environment.apiUrl + '/users/' + this.target() + '/comparison')
      .subscribe({next: value => this.data.set(value), error: err => this.failure.set(errorMessage(err))});
  }

  changeOrder(value:string) {
    this.order.set(value);
    this.limit.set(8);
  }

  clear() {
    this.request?.unsubscribe();
    this.data.set(null);
    this.failure.set('');
    this.changeOrder('Todos');
  }

  ngOnChanges() {
    if (this.request) {
      this.dialog().nativeElement.close();
      this.clear();
    }
  }
  ngOnDestroy() { this.request?.unsubscribe(); }
}
