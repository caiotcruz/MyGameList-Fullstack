import { translate as translateUi } from '../../i18n';
import { Component, inject, signal, OnDestroy, ChangeDetectionStrategy } from '@angular/core';
import { HttpClient } from '@angular/common/http';
import { Router } from '@angular/router';
import { FormsModule } from '@angular/forms';
import { environment } from '../../../environments/environment';
import { Feedback, errorMessage } from '../../services/feedback';

@Component({
  selector:'app-delete-account', standalone:true, imports:[FormsModule],
  templateUrl:'./delete-account.html',changeDetection: ChangeDetectionStrategy.Eager,
styleUrl:'./delete-account.css'
})
export class DeleteAccount implements OnDestroy {
  readonly tr = translateUi;

  private http=inject(HttpClient);
  private router=inject(Router);
  private feedback=inject(Feedback);
  private id=localStorage.getItem('userId');
  private url=environment.apiUrl+'/account/deletion/';
  private timer?:ReturnType<typeof setInterval>;
  busy=signal(false); sent=signal(false); error=signal(''); wait=signal(0);
  code=''; confirmation='';

  ngOnDestroy(){ clearInterval(this.timer); }
  clear(){this.code=this.confirmation='';this.error.set('');}
  request(){
    if(this.busy() || this.wait())return;
    this.busy.set(true);this.error.set('');
    this.http.post<void>(this.url+'request',{}).subscribe({
      next:()=>{
        this.clear();this.busy.set(false);this.sent.set(true);this.wait.set(60);
        this.timer=setInterval(()=>{
          this.wait.update(v=>v-1);
          if(!this.wait())clearInterval(this.timer);
        },1000);
      },
      error:e=>{this.busy.set(false);this.error.set(e.status===429?'Limite de envios atingido. Aguarde antes de tentar novamente.':errorMessage(e));}
    });
  }
  get ready(){return this.sent() && /^[0-9]{8}$/.test(this.code) && this.confirmation==='EXCLUIR' && !this.busy();}
  confirm(){
    if(!this.ready)return;
    this.busy.set(true);this.error.set('');
    this.http.post<void>(this.url+'confirm',{code:this.code,confirmation:this.confirmation}).subscribe({
      next:()=>{
        localStorage.removeItem('mgl:theme:'+this.id);
        sessionStorage.removeItem('mgl:feed:'+this.id);
        for(const key of Object.keys(sessionStorage)){
          if(key.startsWith('mgl:review-draft:'+this.id+':'))sessionStorage.removeItem(key);
        }
        if(this.id===localStorage.getItem('userId')){
          for(const key of ['token','userName','userId'])localStorage.removeItem(key);
        }
        this.feedback.show('Sua conta foi excluída definitivamente.');
        void this.router.navigateByUrl('/login',{replaceUrl:true});
      },
      error:e=>{this.busy.set(false);this.code='';this.error.set(e.status===400?'Código inválido ou expirado. Após 5 tentativas, solicite outro código.':errorMessage(e));}
    });
  }
}
