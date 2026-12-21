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
    fixture.nativeElement.querySelector('[data-status="REVIEWING"]').click();
    http.expectOne(r=>r.params.get('status')==='REVIEWING').flush({items:[],counts:{},total:0});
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
});
