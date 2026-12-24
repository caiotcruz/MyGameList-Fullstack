import { translate as translateUi } from '../../i18n';
import { Acceptance } from '../../pages/legal/acceptance';
import { LEGAL_VERSION } from '../../pages/legal/edition';
import { effect, Component, DestroyRef, ElementRef, inject, input, signal, viewChild, ChangeDetectionStrategy } from '@angular/core';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { AuthService } from '../../services/auth';
import { TEXT_LIMITS } from '../../shared/text-limits';
import { isDevMode } from '@angular/core';
import { Meta } from '@angular/platform-browser';
import { timeout } from 'rxjs';

interface GoogleId {
  initialize(options: { client_id: string; nonce: string; callback: (r: {credential: string}) => void }): void;
  renderButton(element: HTMLElement, options: Record<string, string | number>): void;
}

let sdk: Promise<GoogleId> | undefined;
function loadGoogle() {
  const api = () => (window as Window & {google?: {accounts?: {id?: GoogleId}}}).google?.accounts?.id;
  return sdk ??= new Promise<GoogleId>((resolve, reject) => {
    const existing = api();
    if (existing) return resolve(existing);
    const script = document.createElement('script');
    script.src = 'https://accounts.google.com/gsi/client';
    script.async = true;
    script.referrerPolicy = 'strict-origin';
    const fail = () => { script.remove(); reject(); };
    const timer = window.setTimeout(fail, 10000);
    script.onload = () => { clearTimeout(timer); const id = api(); if (id) resolve(id); else fail(); };
    script.onerror = () => { clearTimeout(timer); fail(); };
    document.head.appendChild(script);
  });
}

@Component({
  selector: 'app-google-sign-in',
  imports: [Acceptance, FormsModule],
  templateUrl: './google-sign-in.html',
  changeDetection: ChangeDetectionStrategy.Eager,
  styleUrl: './google-sign-in.css'
})
export class GoogleSignIn {
  readonly tr = translateUi;

  private auth = inject(AuthService);
  private router = inject(Router);
  private destroy = inject(DestroyRef);
  private host = viewChild.required<ElementRef<HTMLDivElement>>('button');
  private credential = '';
  private generation = 0;
  private meta = inject(Meta);
  private previousPolicy?: string;
  private renderTimer?: number;
  readonly loading = signal(true);
  readonly problem = signal('');
  readonly disabled = input(false);
  readonly ready = signal(false);
  readonly active = signal(false);
  readonly busy = signal(false);
  readonly error = signal('');
  readonly step = signal<'CREATE' | 'LINK' | null>(null);
  readonly max = TEXT_LIMITS.NAME;
  accepted = false;
  value = '';

  private buttonLocale = this.tr('pt-BR');
  private languageEffect = effect(() => {
    const next = this.tr('pt-BR');
    if (!this.active() && this.ready() && next !== this.buttonLocale) {
      this.buttonLocale = next;
      this.reset();
    }
  });
  ngAfterViewInit() { this.start(); }

  private failure(message: string) {
    this.loading.set(false);
    this.problem.set(message);
  }

  private start() {
    const version = ++this.generation;
    const stale = () => this.destroy.destroyed || version !== this.generation;
    this.auth.googleStart().pipe(timeout(10000), takeUntilDestroyed(this.destroy)).subscribe({
      next: async config => {
        const clientId = config?.clientId?.trim();
        if (!clientId) {
          this.loading.set(false);
          if (isDevMode()) this.failure('Google desativado: o backend não recebeu GOOGLE_CLIENT_ID. Confira o .env e reinicie o backend.');
          return;
        }
        if (!config.nonce || !clientId.endsWith('.apps.googleusercontent.com')) {
          this.failure('Configuração do Google incompleta. Confira o ID do cliente Web no backend.');
          return;
        }
        try {
          // Send only the origin to the Google iframe, never the path or query string.
          const policy = this.meta.getTag('name="referrer"');
          if (policy && policy.content === 'no-referrer') {
            this.previousPolicy = policy.content;
            this.meta.updateTag({name:'referrer', content:'strict-origin'});
          }
          const id = await loadGoogle();
          if (stale()) return;
          const el = this.host().nativeElement;
          id.initialize({client_id: clientId, nonce: config.nonce, callback: result => {
            if (stale() || this.disabled() || this.active() || !result.credential) return;
            clearTimeout(this.renderTimer);
            this.problem.set('');
            this.loading.set(false);
            this.credential = result.credential;
            this.active.set(true);
            this.submit();
          }});
          el.replaceChildren();
          id.renderButton(el, {theme:'outline', size:'large', text:'continue_with',
            locale:this.tr('pt-BR'), width: Math.min(400, el.clientWidth || 300)});
          const deadline = Date.now() + 8000;
          const check = () => {
            if (stale() || this.active()) return;
            if (el.getBoundingClientRect().height > 0 && el.childElementCount) {
              this.loading.set(false);
              this.ready.set(true);
            } else if (Date.now() >= deadline) {
              this.failure('O botão do Google não apareceu. Confira os bloqueios do navegador e tente novamente.');
            } else this.renderTimer = window.setTimeout(check, 200);
          };
          check();
        } catch {
          sdk = undefined;
          if (!stale()) this.failure('Não foi possível carregar o Google. Verifique sua conexão e os bloqueios do navegador.');
        }
      },
      error: err => this.failure(err.status === 429 ? 'Muitas tentativas. Aguarde um minuto.' :
        'Não foi possível consultar o login Google no servidor.' + (isDevMode() ? ' /auth/google/start: ' + (err.status || 'sem resposta') : ''))
    });
  }

  submit() {
    if (!this.credential || this.busy()) return;
    const step = this.step();
    if(step==='CREATE' && !this.accepted){
      this.error.set('Confira os Termos e a Política de Privacidade para continuar.');
      return;
    }
    const fields = step === 'LINK' ? {password:this.value} : step === 'CREATE' ? {name:this.value.trim(),acceptedVersion:LEGAL_VERSION} : {};
    this.busy.set(true);
    this.error.set('');
    this.auth.googleLogin(this.credential, fields).pipe(takeUntilDestroyed(this.destroy)).subscribe({
      next: result => {
        this.value = '';
        if (result.step === 'DONE') {
          this.credential = '';
          if (result.session) {
            this.auth.saveSession(result.session);
            void this.router.navigate(['/home']);
          } else this.reset();
          return;
        }
        this.step.set(result.step);
        this.busy.set(false);
      },
      error: err => {
        this.busy.set(false);
        if (step === 'LINK') this.value = '';
        if (!step || err.error?.code === 'GOOGLE_INVALID') this.reset();
        this.error.set(err.error?.message || 'Não foi possível entrar. Tente novamente.');
      }
    });
  }

  reset() {
    clearTimeout(this.renderTimer);
    this.loading.set(true);
    this.problem.set('');
    this.value = this.credential = '';
    this.error.set('');
    this.accepted=false;
    this.step.set(null);
    this.active.set(false);
    this.ready.set(false);
    this.busy.set(false);
    this.host().nativeElement.replaceChildren();
    this.start();
  }

  ngOnDestroy() {
    clearTimeout(this.renderTimer);
    if (this.previousPolicy) this.meta.updateTag({name:'referrer', content:this.previousPolicy});
    this.value = this.credential = '';
  }
}
