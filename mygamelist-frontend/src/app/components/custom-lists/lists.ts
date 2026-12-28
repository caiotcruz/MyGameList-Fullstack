import { translate as translateUi } from '../../i18n';
import { Component, Injectable, inject, input, ChangeDetectionStrategy } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { FormsModule } from '@angular/forms';
import { environment } from '../../../environments/environment';

export interface Form { title:string; description:string; published:boolean; revision:number }
export interface Card { id:number; title:string; published:boolean; total:number; covers:string[]; containsGame:boolean }
export interface Entry { rawgId:number; title:string; coverUrl:string|null; hidden:boolean }
export interface Note { id:number; userId:number; name:string; body:string }
export interface Detail {
  info: Form & {id:number; ownerId:number; name:string; mine:boolean};
  items:Entry[]; likes:number; liked:boolean; comments:Note[];
}
export function blank():Form { return {title:'',description:'',published:false,revision:0}; }

@Injectable({providedIn:'root'})
export class Lists {


  private http=inject(HttpClient);
  private url=environment.apiUrl+'/lists';
  cards(profile:number,game:number) {
    return this.http.get<Card[]>(this.url+(game?'?game='+game:'?profile='+profile));
  }
  create(form:Form,game:number){return this.http.post<number>(this.url+(game?'?game='+game:''),form);}
  publish(id:number,revision:number,text:string,spoiler:boolean,sensitive:boolean){
    return this.http.post<number>(this.url+'/'+id+'/share',{revision,text,spoiler,sensitive});
  }
  detail(id:number){return this.http.get<Detail>(this.url+'/'+id);}
  edit(id:number,form:Form){return this.http.put<void>(this.url+'/'+id,form);}
  delete(id:number,revision:number){return this.http.delete<void>(this.url+'/'+id+'?revision='+revision);}
  toggle(id:number,rawg:number,remove=false){
    const url=this.url+'/'+id+'/games/'+rawg;
    return remove?this.http.delete<void>(url):this.http.put<void>(url,{});
  }
  order(id:number,revision:number,items:Entry[]){
    return this.http.put<void>(this.url+'/'+id+'/order',{revision,ids:items.map(x=>x.rawgId)});
  }
  like(id:number,liked:boolean){return this.http.put<void>(this.url+'/'+id+'/like?liked='+liked,{});}
  comment(id:number,body:string){return this.http.post<void>(this.url+'/'+id+'/comments',{body});}
  removeComment(id:number,note:number){return this.http.delete<void>(this.url+'/'+id+'/comments/'+note);}
  older(id:number,before:number){return this.http.get<Note[]>(this.url+'/'+id+'/comments?before='+before);}
}

@Component({
  selector:'app-list-fields', imports:[FormsModule], styleUrl:'./lists.css',
  changeDetection: ChangeDetectionStrategy.Eager,
  template:`
    <label>{{ tr('Nome da lista') }}
      <input [(ngModel)]="form().title" maxlength="100" required placeholder="{{ tr('Ex.: Jogos para um domingo de chuva') }}">
    </label>
    <label>{{ tr('Descrição (opcional)') }}
      <textarea [(ngModel)]="form().description" maxlength="1500" rows="3" placeholder="{{ tr('O que une esses jogos?') }}"></textarea>
    </label>
    <label class="check"><input type="checkbox" [(ngModel)]="form().published"> {{ tr('Exibir no meu perfil') }}</label>
    <p>{{form().published ? tr('Pública para a comunidade. Jogos ocultos continuam privados.') : tr('Privada · só você pode ver esta lista.')}}</p>
  `
})
export class ListFields { readonly tr = translateUi; readonly form=input.required<Form>(); }
