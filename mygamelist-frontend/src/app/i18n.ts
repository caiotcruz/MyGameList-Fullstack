import { Component, signal, ChangeDetectionStrategy } from '@angular/core';
import { registerLocaleData } from '@angular/common';
import pt from '@angular/common/locales/pt';
import { english } from './english';

registerLocaleData(pt, 'pt-BR');
type Language = 'pt-BR' | 'en-US';
const key = 'mgl.language';
function initial(): Language {
  try { if (localStorage.getItem(key) === 'en-US') return 'en-US'; } catch {}
  return 'pt-BR';
}
const current = signal(initial());
export const locale = current.asReadonly();
export function setLanguage(value: Language) {
  current.set(value);
  if (typeof document !== 'undefined') document.documentElement.lang = value;
  try { localStorage.setItem(key,value); } catch { /* In-memory preference still works. */ }
}
if (typeof document !== 'undefined') document.documentElement.lang = locale();

// Only pass interface strings, never player text or game names.
export function translate(value: string | null | undefined): string {
  if (!value || typeof value !== 'string') return value ?? '';

  if (locale() === 'pt-BR') return value;
  if (Object.hasOwn(english,value)) return english[value];
  const normalized = value.trim().replace(/\s+/g,' ');
  if (Object.hasOwn(english,normalized)) return value.replace(/\S[\s\S]*\S|\S/,()=>english[normalized]);
  if(value.startsWith('Conta suspensa até ')) return value
    .replace('Conta suspensa até ', 'Account suspended until ')
    .replace(' (horário de Brasília).', ' (Brasília time).');
  return value.replace(/^Denúncia registrada · #/, 'Report submitted · #');
}

@Component({
  selector:'app-language',
  standalone:true,
  template: `
    <div role="group" [attr.aria-label]="locale()==='en-US'?'Language':'Idioma'">
      <button type="button" lang="pt-BR" aria-label="PT — Português (Brasil)" title="Português (Brasil)"
        [attr.aria-pressed]="locale()==='pt-BR'" (click)="select('pt-BR')">PT</button>
      <button type="button" lang="en" aria-label="EN — English" title="English"
        [attr.aria-pressed]="locale()==='en-US'" (click)="select('en-US')">EN</button>
    </div>`,
  changeDetection: ChangeDetectionStrategy.Eager,
  styles: `
    :host{display:inline-flex;vertical-align:middle;align-self:center}
    div{display:flex;padding:3px;background:#101719;border:1px solid #526062;border-radius:22px}
    button{font:700 12px system-ui;cursor:pointer;border:none;border-radius:18px;background:transparent;color:#eee;min-height:32px;min-width:36px;padding:0 6px}
    :host button[aria-pressed=true]{background:var(--mgl-accent-strong,#126e64);color:white;opacity:1}
    button:hover{box-shadow:inset 0 0 0 1px white}
    button:focus-visible{outline:2px solid #fff;outline-offset:1px}
  `
})
export class LanguagePicker {
  readonly locale = locale;
  readonly select = setLanguage;
}

export const gameStatuses:Record<string,string> = {PLAYING:'Jogando', PLAN_TO_PLAY:'Planejo jogar',
      COMPLETED:'Zerado', PLATINUM:'Platinado', DROPPED:'Desisti', ON_HOLD:'Em pausa'};
