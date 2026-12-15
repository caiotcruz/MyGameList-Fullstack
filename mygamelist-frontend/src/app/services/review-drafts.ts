import { Injectable, OnDestroy } from '@angular/core';

@Injectable({providedIn:'root'})
export class ReviewDrafts implements OnDestroy {
 private pending = new Map<string, {savedAt: number; entry: any}>();
 private timer?: ReturnType<typeof setTimeout>;
 private key(id:unknown){return `mgl:review-draft:${localStorage.getItem('userId')}:${id}`;}
 private onPageHide = () => this.flush();
 private onVisibilityChange = () => { if(document.visibilityState === 'hidden') this.flush(); };
 constructor(){
  window.addEventListener('pagehide', this.onPageHide);
  document.addEventListener('visibilitychange', this.onVisibilityChange);
 }
 save(entry:any){
  if(!entry?.rawgId || !localStorage.getItem('userId')) return;
  // Keep a per-user snapshot immediately; serialize after the typing burst.
  this.pending.set(this.key(entry.rawgId), {savedAt:Date.now(), entry:{...entry}});
  clearTimeout(this.timer);
  this.timer=setTimeout(()=>this.flush(),300);
 }
 flush(){
  clearTimeout(this.timer);
  for(const [key,draft] of this.pending){
   try { sessionStorage.setItem(key,JSON.stringify(draft)); this.pending.delete(key); }
   catch { /* Retain in memory when storage is unavailable. */ }
  }
 }
 restore(id:unknown):any|null {
  try{
   const draft=this.pending.get(this.key(id)) ?? JSON.parse(sessionStorage.getItem(this.key(id)) || 'null');
   if(!draft)return null;
   if(Date.now()-draft.savedAt>86400000){this.clear(id);return null;}
   return draft.entry?.rawgId==id?{...draft.entry}:null;
  }catch{return null;}
 }
 clear(id:unknown){
  const key=this.key(id);this.pending.delete(key);
  try{sessionStorage.removeItem(key);}catch{}
 }
 ngOnDestroy(){
  this.flush();
  window.removeEventListener('pagehide',this.onPageHide);
  document.removeEventListener('visibilitychange',this.onVisibilityChange);
 }
}
