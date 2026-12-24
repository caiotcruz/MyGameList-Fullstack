import { translate as translateUi } from '../../i18n';
import { Avatar } from '../../shared/avatar';
import { ChangeDetectionStrategy, Component, OnChanges, OnDestroy, computed, inject, input, signal } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { RouterLink } from '@angular/router';
import { Subscription } from 'rxjs';
import { environment } from '../../../environments/environment';
import { PlatformBadge } from '../platform-badge/platform-badge';
import { errorMessage } from '../../services/feedback';

type Scope = 'FRIENDS' | 'FOLLOWING';
const statuses = {
  PLAYING:'Jogando', COMPLETED:'Zerou', PLATINUM:'Platinou', ON_HOLD:'Em pausa', DROPPED:'Desistiu'
};
interface Player {
  id:number;
  name:string;
  avatar:string|null;
  platform:string|null;
  status:keyof typeof statuses;
  score:number|null;
  mutual:boolean;
}
interface Group { total:number; rated:number; average:number|null }
interface Page { scope:Scope; friends:Group; following:Group; players:Player[]; more:boolean }

@Component({
  selector:'app-game-friends',
  changeDetection:ChangeDetectionStrategy.OnPush,
  imports: [Avatar, RouterLink,PlatformBadge],
  templateUrl:'./game-friends.html',
  styleUrl:'./game-friends.css'
})
export class GameFriends implements OnChanges, OnDestroy {
  readonly tr = translateUi;

  readonly rawgId=input.required<number>();
  private http=inject(HttpClient);
  private request?:Subscription;
  readonly result=signal<Page|null>(null);
  readonly busy=signal(false);
  readonly error=signal('');
  readonly page=signal(0);
  readonly statuses=statuses;
  readonly group=computed(()=>{
    const value=this.result();
    return value?.scope==='FRIENDS'?value.friends:value?.following;
  });

  ngOnChanges(){
    this.result.set(null);
    this.page.set(0);
    this.load();
  }

  load(scope:Scope|'AUTO'='AUTO',page=0){
    this.request?.unsubscribe();
    this.error.set('');
    this.busy.set(true);
    this.request=this.http.get<Page>(environment.apiUrl+'/games/'+this.rawgId()+'/friends',
      {params:{scope,page}}).subscribe({
        next:value=>{
          if (!value.players.length && value.following.total>0 && (page>0 || scope==='FRIENDS')){
            this.load();
            return;
          }
          this.result.set(value);
          this.page.set(page);
          this.busy.set(false);
        },
        error:err=>{
          this.busy.set(false);
          this.result.set(null);
          this.error.set(errorMessage(err));
        }
      });
  }

  ngOnDestroy(){this.request?.unsubscribe();}
}
