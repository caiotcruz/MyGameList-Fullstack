import {Directive,ElementRef,inject,Input,OnDestroy} from '@angular/core';
import {HttpClient} from '@angular/common/http';
import {Subscription} from 'rxjs';
import {environment} from '../../environments/environment';

@Directive({selector:'img[mglAvatar]',standalone:true})
export class Avatar implements OnDestroy {
  private img=inject(ElementRef<HTMLImageElement>).nativeElement;
  private http=inject(HttpClient);
  private request?:Subscription;
  private observer?:IntersectionObserver;
  private url?:string;

  @Input() set mglAvatar(value:string|null|undefined) {
    this.clean();
    const img=this.img;
    img.hidden=false;
    img.referrerPolicy='no-referrer';
    if(!value)return;
    // Existing photos are image sources only; never attach our bearer token to an external URL.
    if(/^https:\/\/|^data:image\/(?:png|jpeg|webp);base64,/i.test(value)){
      img.src=value;
      return;
    }
    if(!/^avatar:[a-f\d]{8}-(?:[a-f\d]{4}-){3}[a-f\d]{12}$/i.test(value)){
      img.hidden=true;
      return;
    }
    const fetch=()=>{
      this.request=this.http.get(environment.apiUrl+'/users/avatars/'+value.slice(7),{responseType:'blob'})
        .subscribe({
          next:blob=>{
            if(blob.type!=='image/jpeg'){img.hidden=true;return;}
            this.url=URL.createObjectURL(blob);
            img.src=this.url;
          },
          error:()=>{img.hidden=true;}
        });
    };
    if(typeof IntersectionObserver==='undefined'){fetch();return;}
    this.observer=new IntersectionObserver((entries,observer)=>{
      if(this.observer!==observer || !entries.some(entry=>entry.isIntersecting))return;
      observer.disconnect();
      fetch();
    },{rootMargin:'120px'});
    this.observer.observe(img);
  }

  private clean(){
    this.observer?.disconnect();
    this.observer=undefined;
    this.request?.unsubscribe();
    this.img.removeAttribute('src');
    if(this.url)URL.revokeObjectURL(this.url);
    this.url=undefined;
  }
  ngOnDestroy(){this.clean();}
}
