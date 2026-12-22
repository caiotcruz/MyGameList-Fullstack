import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController,provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Admin } from './admin';

describe('Admin',()=>{
  function setup(role:string){
    TestBed.configureTestingModule({imports:[Admin],providers:[provideRouter([]),provideHttpClient(),provideHttpClientTesting()]});
    const fixture=TestBed.createComponent(Admin);
    const http=TestBed.inject(HttpTestingController);
    fixture.detectChanges();
    http.expectOne(r=>r.url.endsWith('/safety/me')).flush({moderator:true,role});
    http.expectOne(r=>r.url.endsWith('/reports') && r.params.get('status')==='OPEN').flush({
      items:[],counts:{OPEN:0,REVIEWING:2,RESOLVED:0,DISMISSED:0},total:0
    });
    fixture.detectChanges();
    return {fixture,http};
  }
  it('keeps team controls out of the moderator queue and filters by status',()=>{
    const {fixture,http}=setup('MODERATOR');
    expect(fixture.nativeElement.querySelector('nav').textContent).not.toContain('Equipe');
    expect(fixture.nativeElement.querySelector('nav').textContent).not.toContain('Sanções');
    fixture.nativeElement.querySelector('[data-status="REVIEWING"]').click();
    http.expectOne(r=>r.params.get('status')==='REVIEWING').flush({items:[],counts:{},total:0});
    http.verify();
  });
  it('shows an outgoing report without review controls or internal notes',()=>{
    const {fixture,http}=setup('OWNER');
    fixture.componentInstance.detail.set({id:33,submitted_by_me:true,reported:'João',reported_user_id:23,
      target_type:'MESSAGE',target_id:7,reason:'SPAM',revision:0,status:'OPEN',reviewer:null,reviewer_id:null,
      created_at:'2026-12-21T12:00:00',details:'Teste',snapshot:'Mensagem',history:[]});
    fixture.detectChanges();
    const dialog=fixture.nativeElement.querySelector('dialog');
    expect(dialog.textContent).toContain('Enviada por você');
    expect(dialog.textContent).not.toContain('Assumir análise');
    expect(dialog.querySelector('textarea')).toBeNull();
    http.verify();
  });
  it('reserves changes to administrator accounts for the owner',()=>{
    const {fixture,http}=setup('ADMIN');
    fixture.componentInstance.switchTab('team');
    http.expectOne(r=>r.url.endsWith('/team')).flush([
      {id:51,role:'ADMIN',fixed:false,name:'Rui'},{id:52,role:'MODERATOR',fixed:false,name:'Lia'}
    ]);
    http.expectOne(r=>r.url.endsWith('/log')).flush([]);
    fixture.detectChanges();
    const members=fixture.nativeElement.querySelectorAll('article');
    expect(members[0].querySelector('button')).toBeNull();
    expect(members[1].textContent).toContain('Revogar acesso');
    expect(members[1].textContent).not.toContain('Tornar administrador');
    http.verify();
  });

  it('requires a typed ban confirmation and sends a separate reason and internal note',()=>{
    const {fixture,http}=setup('ADMIN');
    const admin=fixture.componentInstance;
    admin.tab='sanctions';
    admin.target.set({id:7,name:'Ana',protectedAccount:false,lastId:5,activeId:null,banned:false});
    admin.kind='BAN';admin.internal='Análise';admin.publicReason='Spam';admin.confirmed=true;
    admin.perform();
    http.expectNone(r=>r.method==='POST');
    admin.banWord='BANIR';admin.perform();
    const call=http.expectOne(r=>r.method==='POST' && r.url.endsWith('/sanctions/7'));
    expect(call.request.body).toMatchObject({kind:'BAN',reason:'Spam',note:'Análise',expectedLastId:5,days:null});
    call.flush({}, {status:409,statusText:'Conflict'});
    expect(admin.conflict()).toBe(true);
    expect(admin.internal).toBe('Análise');
    http.verify();
  });
});
