import { translate as translateUi } from '../../i18n';
import { Component, ElementRef, OnChanges, OnDestroy, inject, input, signal, viewChild, ChangeDetectionStrategy } from '@angular/core';
import { Router, RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { Lists, ListFields, Card, blank } from './lists';
import { errorMessage, Feedback } from '../../services/feedback';

@Component({
  selector:'app-list-shelf', imports:[ListFields,RouterLink],
  templateUrl:'./list-shelf.html',changeDetection: ChangeDetectionStrategy.Eager,
styleUrl:'./lists.css'
})
export class ListShelf implements OnChanges, OnDestroy {
  readonly tr = translateUi;

  readonly profile=input(0);
  readonly game=input(0);
  readonly owner=input(false);
  readonly hiddenGame=input(false);
  readonly refresh=input<unknown>();
  readonly cards=signal<Card[]>([]);
  readonly pending=signal(false);
  readonly error=signal('');
  readonly createMode=signal(false);
  private modal=viewChild<ElementRef<HTMLDialogElement>>('modal');
  private service=inject(Lists);
  private router=inject(Router);
  private feedback=inject(Feedback);
  private request?:Subscription;
  draft=blank();

  ngOnChanges(){
    this.request?.unsubscribe();
    this.cards.set([]);
    this.error.set('');
    this.pending.set(false);
    if(this.modal()?.nativeElement.open) this.modal()!.nativeElement.close();
    if(this.profile()) this.load();
  }

  load(){
    this.pending.set(true);
    this.error.set('');
    this.request=this.service.cards(this.profile(),this.game()).subscribe({
      next:cards=>{this.cards.set(cards);this.pending.set(false);},error:e=>this.fail(e)
    });
  }

  open(){
    this.draft=blank();
    this.createMode.set(!this.game());
    this.error.set('');
    this.modal()!.nativeElement.showModal();
    if(this.game()) this.load();
  }

  private fail(e:unknown){this.pending.set(false);this.error.set(errorMessage(e));}

  create(){
    if(this.pending() || !this.draft.title.trim()) return;
    this.pending.set(true);
    this.request=this.service.create(this.draft,this.game()).subscribe({
      next:id=>{
        this.pending.set(false);
        this.modal()!.nativeElement.close();
        this.feedback.show(this.game()?'Lista criada com o jogo.':'Lista criada.');
        void this.router.navigate(['/lists',id]);
      },error:e=>this.fail(e)
    });
  }

  toggle(card:Card){
    if(this.pending()) return;
    this.pending.set(true);
    this.error.set('');
    this.request=this.service.toggle(card.id,this.game(),card.containsGame).subscribe({
      next:()=>{
        this.cards.update(cards=>cards.map(c=>c.id===card.id?
          {...c,total:c.total+(c.containsGame?-1:1),containsGame:!c.containsGame}:c));
        this.pending.set(false);
      },error:e=>this.fail(e)
    });
  }
  ngOnDestroy(){this.request?.unsubscribe();}
}
