import { LanguagePicker, translate as translateUi } from '../../i18n';
import {Component, effect, inject, ChangeDetectionStrategy} from '@angular/core';
import {ActivatedRoute,RouterLink} from '@angular/router';
import {LEGAL_CONTACT,LEGAL_VERSION} from './edition';

@Component({
  standalone:true,imports: [LanguagePicker, RouterLink],templateUrl:'./legal.html',changeDetection: ChangeDetectionStrategy.Eager,
styleUrl:'./legal.css'
})
export class Legal {
  readonly tr = translateUi;

  privacy=inject(ActivatedRoute).snapshot.routeConfig?.path==='politica-de-privacidade';
  signedIn=!!localStorage.getItem('token');
  email=LEGAL_CONTACT;
  version=LEGAL_VERSION;
  topics=this.privacy?['Dados e finalidades','Quem vê o quê','Serviços externos','Prazos e exclusão','Seus direitos']:
    ['Sua conta','Regras da comunidade','Publicações e autoria','Denúncias e sanções','Saída e mudanças'];
  private title = effect(() => {
    document.title = this.tr(this.privacy ? 'Política de Privacidade · MyGameList' : 'Termos de Uso · MyGameList');
  });
  ngOnDestroy(){document.title='MyGameList';}
  ngAfterViewInit(){window.scrollTo(0,0);}
  go(id:string){
    const target=document.getElementById(id);
    target?.focus({preventScroll:true});
    if(id==='top'){window.scrollTo(0,0);return;}
    target?.scrollIntoView({block:'start'});
  }
}
