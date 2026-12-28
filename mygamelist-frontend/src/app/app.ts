import { FeedbackHost } from './components/feedback-host';
import { ThemeService } from './services/theme';
import { Component, DestroyRef, inject, ChangeDetectionStrategy } from '@angular/core';
import { translate } from './i18n';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { computed, signal, effect } from '@angular/core';
import { Router, NavigationEnd, RouterOutlet } from '@angular/router';
import { Navbar } from './components/navbar/navbar';

@Component({
  selector: 'app-root',
  standalone: true,
  imports: [RouterOutlet, Navbar, FeedbackHost],
  templateUrl: './app.html',
  changeDetection: ChangeDetectionStrategy.Eager,
  styleUrl: './app.css'
})
export class App {
  private theme = inject(ThemeService);
  readonly tr = translate;
  private readonly labels: Record<string,string> = {
    steam:'Steam', landing:'MyGameList', home:'Início', search:'Buscar', community:'Comunidade',
    profile:'Perfil', messages:'Mensagens', game:'Detalhes do jogo', lists:'Lista de jogos',
    admin:'Administração', privacy:'Privacidade', releases:'Calendário de lançamentos',
    login:'Entrar', register:'Criar conta', verify:'Código de Verificação',
    'forgot-password':'Esqueci minha senha', 'reset-password':'Redefinir senha',
    termos:'Termos de Uso', 'politica-de-privacidade':'Política de Privacidade'
  };
  private readonly route = signal('');
  readonly ownsMain = computed(() =>
    ['home','community','lists','admin','privacy','releases','termos','politica-de-privacidade'].includes(this.route()));
  readonly pageName = computed(() => translate(this.labels[this.route()] || 'MyGameList'));

  constructor() {
    const pointer=()=>document.documentElement.setAttribute('data-pointer','');
    const keyboard=(event:KeyboardEvent)=>{
      if(event.key==='Tab'||event.key.startsWith('Arrow')||event.key==='Escape')
        document.documentElement.removeAttribute('data-pointer');
    };
    document.addEventListener('pointerdown',pointer,true);
    document.addEventListener('keydown',keyboard,true);
    inject(DestroyRef).onDestroy(()=>{
      document.removeEventListener('pointerdown',pointer,true);
      document.removeEventListener('keydown',keyboard,true);
      document.documentElement.removeAttribute('data-pointer');
    });
    effect(() => {
      const title = this.pageName();
      document.title = title === 'MyGameList' ? title : title + ' · MyGameList';
    });
    let previous = '';
    inject(Router).events.pipe(takeUntilDestroyed()).subscribe(event => {
      if (!(event instanceof NavigationEnd)) return;
      const path = event.urlAfterRedirects.split(/[?#]/)[0];
      this.route.set(path.split('/')[1]);
      if (previous && previous !== path && !event.urlAfterRedirects.includes('#')) {
        requestAnimationFrame(() => {
          const target = path.startsWith('/messages/') ? 'active-thread' : 'content';
          if (!document.querySelector('dialog[open]')) {
            (document.getElementById(target) ?? document.getElementById('content'))?.focus({preventScroll:true});
          }
        });
      }
      previous = path;
    });
  }
}
