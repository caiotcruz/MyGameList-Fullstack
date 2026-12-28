import { translate as translateUi } from '../../i18n';
import { Component, DestroyRef, inject, signal, computed, ChangeDetectionStrategy } from '@angular/core';
import { Router, ActivatedRoute, RouterLink } from '@angular/router';
import { FormsModule } from '@angular/forms';
import { CdkDrag, CdkDropList, CdkDragHandle, moveItemInArray } from '@angular/cdk/drag-drop';
import { Observable, Subject, Subscription, of, timer, switchMap, catchError } from 'rxjs';
import { takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { Detail, Entry, ListFields, Lists, blank } from './lists';
import { Feedback, errorMessage } from '../../services/feedback';
import { GameService } from '../../services/game';
import { SafetyActions } from '../safety-actions/safety-actions';

interface Candidate { id:number; name:string; background_image?:string; image?:string }

@Component({
  selector:'app-list-page',
  imports:[RouterLink,FormsModule,CdkDrag,CdkDragHandle,CdkDropList,ListFields,SafetyActions],
  templateUrl:'./list-page.html',changeDetection: ChangeDetectionStrategy.Eager,
styleUrl:'./lists.css'
})
export class ListPage {
  readonly tr = translateUi;

  private lists=inject(Lists);
  private games=inject(GameService);
  private nav=inject(Router);
  private feedback=inject(Feedback);
  private destroy=inject(DestroyRef);
  private request?:Subscription;
  private query$=new Subject<string>();
  private id=0;
  readonly me=Number(localStorage.getItem('userId'));
  readonly data=signal<Detail|null>(null);
  readonly busy=signal(false);
  readonly error=signal('');
  readonly searching=signal(false);
  readonly results=signal<Candidate[]>([]);
  readonly searchError=signal('');
  readonly added=computed(()=>new Set(this.data()?.items.map(g=>g.rawgId)));
  readonly more=signal(false);
  readonly editing=signal(false);
  readonly sorting=signal(false);
  readonly ordered=signal<Entry[]>([]);
  readonly shown=computed(()=>this.sorting()?this.ordered():this.data()?.items??[]);
  draft=blank();
  query='';
  message='';
  removeTarget:Entry|null=null;

  constructor(){
    this.destroy.onDestroy(()=>this.request?.unsubscribe());
    this.query$.pipe(switchMap(q=>{
      this.results.set([]);
      this.searchError.set('');
      this.searching.set(q.length>=2);
      if(q.length<2)return of([]);
      return timer(350).pipe(switchMap(()=>this.games.searchGames(q)),catchError(e=>{
        this.searchError.set(errorMessage(e));return of([]);
      }));
    }),takeUntilDestroyed()).subscribe(items=>{this.results.set(items);this.searching.set(false);});
    inject(ActivatedRoute).paramMap.pipe(takeUntilDestroyed()).subscribe(params=>{
      this.id=Number(params.get('id'));
      this.data.set(null);
      this.editing.set(false);
      this.sorting.set(false);
      this.message='';
      this.search('');
      this.load();
    });
  }

  search(text:string){this.query=text;this.query$.next(text.trim());}
  private fail(e:any){
    this.busy.set(false);
    if([401,403,404].includes(e.status))this.data.set(null);
    this.error.set(errorMessage(e));
  }
  load(){
    this.request?.unsubscribe();
    this.busy.set(true);
    this.error.set('');
    this.request=this.lists.detail(this.id).subscribe({
      next:d=>{this.data.set(d);this.more.set(d.comments.length===20);this.busy.set(false);},
      error:e=>this.fail(e)
    });
  }
  private save(action:Observable<void>,done:()=>void=()=>this.load()){
    if(this.busy())return;
    this.busy.set(true);
    this.error.set('');
    this.request=action.subscribe({
      next:()=>{this.busy.set(false);done();},error:e=>this.fail(e)
    });
  }
  edit(d:Detail){
    const {title,description,published,revision}=d.info;
    this.draft={title,description,published,revision};
    this.editing.set(true);
  }
  update(){
    this.save(this.lists.edit(this.id,this.draft),()=>{
      this.editing.set(false);this.load();
    });
  }
  deleteList(d:Detail){
    this.save(this.lists.delete(this.id,d.info.revision),()=>{
      this.feedback.show('Lista excluída. Sua coleção foi mantida.');
      void this.nav.navigate(['/profile',this.me]);
    });
  }
  add(rawg:number){this.save(this.lists.toggle(this.id,rawg));}
  remove(item:Entry){this.save(this.lists.toggle(this.id,item.rawgId,true));}
  startOrder(d:Detail){
    this.search('');
    this.ordered.set([...d.items]);this.sorting.set(true);
  }
  move(from:number,to:number){
    const items=[...this.ordered()];
    moveItemInArray(items,from,to);this.ordered.set(items);
  }
  reorder(d:Detail){
    this.save(this.lists.order(this.id,d.info.revision,this.ordered()),()=>{
      this.sorting.set(false);this.load();
    });
  }
  like(d:Detail){
    this.save(this.lists.like(this.id,!d.liked),()=>{
      this.data.set({...d,liked:!d.liked,likes:d.likes+(d.liked?-1:1)});
    });
  }
  send(){
    if(this.message.trim())this.save(this.lists.comment(this.id,this.message),()=>{
      this.message='';this.load();
    });
  }
  removeComment(id:number){this.save(this.lists.removeComment(this.id,id));}
  older(d:Detail){
    this.busy.set(true);
    this.request=this.lists.older(this.id,d.comments[d.comments.length-1].id).subscribe({
      next:notes=>{
        this.more.set(notes.length===20);
        this.data.set({...d,comments:[...d.comments,...notes]});this.busy.set(false);
      },error:e=>this.fail(e)
    });
  }
  caption='';
  spoiler=false;
  sensitive=false;
  publishing=signal(false);
  publishError=signal('');
  publish(d:Detail,dialog:HTMLDialogElement){
    if(this.publishing()||!d.info.mine||!d.info.published)return;
    this.publishing.set(true);
    this.publishError.set('');
    this.lists.publish(d.info.id,d.info.revision,this.caption,this.spoiler,this.sensitive)
      .pipe(takeUntilDestroyed(this.destroy)).subscribe({
        next:()=>{
          this.publishing.set(false);
          dialog.close();
          this.feedback.show(this.tr('Lista publicada no feed.'));
        },
        error:e=>{
          this.publishing.set(false);
          this.publishError.set(e.status===409?this.tr('Lista já compartilhada ou alterada. Confira o feed e recarregue a lista.'):errorMessage(e));
        }
      });
  }
  async share(){
    const link=location.origin+location.pathname;
    try {await navigator.clipboard.writeText(link);this.feedback.show('Link copiado.');}
    catch {window.prompt(this.tr('Copie o link da lista:'),link);}
  }
}
