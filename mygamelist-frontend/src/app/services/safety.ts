import { Injectable, inject } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { environment } from '../../environments/environment';
export type MessagePolicy='EVERYONE'|'PEOPLE_I_FOLLOW'|'NOBODY';
export type ReportTarget='USER'|'ACTIVITY'|'COMMENT'|'REVIEW'|'MESSAGE'|'CUSTOM_LIST'|'LIST_COMMENT';
export interface BlockedUser { id:number;name:string; }
export type Role='USER'|'MODERATOR'|'ADMIN'|'OWNER';
export interface Member {id:number;name:string;role:Role;fixed:boolean}
export interface RoleEvent {id:number;actor:string;actor_id:number;subject:string;subject_id:number;previous_role:Role;next_role:Role;created_at:string}
export interface RestrictedAccount {id:number;name:string;protectedAccount:boolean;lastId:number;activeId:number|null;banned:boolean}
export interface Sanction {id:number;userId:number;name:string;actor:string;reportId:number|null;reason:string;note:string;startedAt:string;endsAt:string|null;revokedAt:string|null;revokedBy:string|null;revocationNote:string|null;state:string}
export interface SanctionPage {items:Sanction[];more:boolean}
export type Status='OPEN'|'REVIEWING'|'RESOLVED'|'DISMISSED';
export interface CaseRow {submitted_by_me:boolean;id:number;target_type:string;target_id:number;reason:string;status:Status;created_at:string;reported:string;reported_user_id:number;reviewer:string|null;reviewer_id:number|null;revision:number}
export interface CaseDetail extends CaseRow {details:string;snapshot:string;history:{revision:number;status:Status;note:string;created_at:string;reviewer:string|null}[]}
export interface QueuePage {items:CaseRow[];counts:Record<Status,number>;total:number}
@Injectable({providedIn:'root'})
export class SafetyService {
 private http=inject(HttpClient);private url=environment.apiUrl+'/safety';
 me(){return this.http.get<{messagePolicy:MessagePolicy;moderator:boolean;role:Role;showExplicit:boolean}>(this.url+'/me');}
 content(showExplicit:boolean){return this.http.put<void>(this.url+'/content',{showExplicit});}
 classify(id:number,rating:string){return this.http.put<void>(this.url+'/moderation/games/'+id,{rating});}
 preferences(messagePolicy:MessagePolicy){return this.http.put<void>(this.url+'/preferences',{messagePolicy});}
 blocks(){return this.http.get<BlockedUser[]>(this.url+'/blocks');}
 relationship(id:number){return this.http.get<{blockedByMe:boolean;interactionAllowed:boolean}>(this.url+'/relationship/'+id);}
 block(id:number){return this.http.put<void>(this.url+'/blocks/'+id,{});}
 unblock(id:number){return this.http.delete<void>(this.url+'/blocks/'+id);}
 report(targetType:ReportTarget,targetId:number,reason:string,details:string){return this.http.post<{id:number}>(this.url+'/reports',{targetType,targetId,reason,details});}
 private admin=this.url+'/moderation';
 reports(params:Record<string,string|number|boolean>){return this.http.get<QueuePage>(this.admin+'/reports',{params});}
 detail(id:number){return this.http.get<CaseDetail>(this.admin+'/reports/'+id);}
 review(item:CaseDetail,status:Status,note:string){return this.http.put<void>(this.admin+'/reports/'+item.id,{status,note,revision:item.revision});}
 team(id?:number){return this.http.get<Member[]>(this.admin+'/team',{params:id?{id}:{}});}
 log(){return this.http.get<RoleEvent[]>(this.admin+'/team/log');}
 change(member:Member,role:Role){return this.http.put<void>(this.admin+'/team/'+member.id,{expected:member.role,role});}
 sanctions(filter:string,page:number,userId?:number){
   const params:Record<string,string|number>={filter,page};
   if(userId)params['userId']=userId;
   return this.http.get<SanctionPage>(this.admin+'/sanctions',{params});
 }
 account(id:number){return this.http.get<RestrictedAccount>(this.admin+'/sanctions/'+id);}
 restrict(target:RestrictedAccount,kind:'BAN'|'SUSPEND',days:number,reason:string,note:string,report:CaseDetail|null){
   return this.http.post<void>(this.admin+'/sanctions/'+target.id,{
     kind,days:kind==='BAN'?null:days,reason,note,expectedLastId:target.lastId,
     reportId:report?.id,revision:report?.revision
   });
 }
 revoke(entry:Sanction,note:string){
   return this.http.post<void>(this.admin+'/sanctions/'+entry.userId+'/'+entry.id+'/revoke',{note});
 }
}
