import { translate as translateUi } from '../i18n';
import { Component, inject, ChangeDetectionStrategy } from '@angular/core';
import { Feedback } from '../services/feedback';
@Component({selector:'app-feedback',standalone:true,changeDetection: ChangeDetectionStrategy.Eager,
template:`@if(feedback.message()){<div class="feedback-toast" role="status" aria-live="polite"><span>{{ tr(feedback.message()) }}</span><button type="button" aria-label="{{ tr('Fechar aviso') }}" (click)="feedback.message.set('')">×</button></div>}`})
export class FeedbackHost {
  readonly tr = translateUi;
 feedback=inject(Feedback); }
