import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { environment } from '../../environments/environment';
import { GroupedActivity } from '../models/activity.model';

export interface Draft { sensitive?:boolean; text:string; spoiler:boolean; gameId:number|null }
export interface Filters { scope:string; kind:string; hideSpoilers:boolean }
export interface FeedPage { items: GroupedActivity[]; nextCursor: number | null; hasMore: boolean; }

@Injectable({
  providedIn: 'root'
})
export class ActivityService {
  private http = inject(HttpClient);

  private apiUrl = environment.apiUrl + '/community/activities';

  getFeed(before: number | null, filters: Filters) {
    const params = before == null ? {...filters} : {...filters,before};
    return this.http.get<FeedPage>(this.apiUrl, {params});
  }

  publish(draft: Draft) { return this.http.post<number>(this.apiUrl+'/posts',draft); }
  edit(id: number,draft: Draft) { return this.http.put<void>(this.apiUrl+'/posts/'+id,draft); }
  remove(id: number) { return this.http.delete<void>(this.apiUrl+'/posts/'+id); }
}
