import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { Recap } from './recap';

describe('Annual recap',()=>{
  function setup(years:number[],preview=false){
    TestBed.configureTestingModule({imports:[Recap],providers:[provideHttpClient(),provideHttpClientTesting()]});
    const fixture=TestBed.createComponent(Recap);
    fixture.detectChanges();
    const http=TestBed.inject(HttpTestingController);
    http.expectOne(r=>r.url.endsWith('/recap')).flush({current:2026,released:years.includes(2026),years,preview});
    fixture.detectChanges();
    const component=fixture.componentInstance;
    const dialog=fixture.nativeElement.querySelector('dialog');
    dialog.showModal=()=>dialog.setAttribute('open','');
    return {fixture,component,http};
  }
  it('hides the banner without releases or preview permission',()=>{
    const {fixture,http}=setup([]);
    expect(fixture.nativeElement.querySelector('aside')).toBeNull();
    http.verify();
  });
  it('keeps the archive selection and cancels a preview on close',()=>{
    const {component,http,fixture}=setup([2025,2024],true);
    component.selected=2024;
    fixture.nativeElement.querySelector('.options button:last-child').click();
    const request=http.expectOne(r=>r.url.endsWith('/2026') && r.params.get('preview')==='true');
    component.clear();
    expect(request.cancelled).toBe(true);
    expect(component.selected).toBe(2024);
    http.verify();
  });
  it('requests official data without preview and does not show a previous story on failure',()=>{
    const {component,http}=setup([2026,2025]);
    component.open(2026);
    http.expectOne(r=>r.params.get('preview')==='false').flush({days:1,months:[1,0,0,0,0,0,0,0,0,0,0,0]});
    component.go(1);
    expect(component.peak).toBe('Janeiro');
    component.open(2025);
    http.expectOne(r=>r.url.endsWith('/2025')).flush({}, {status:403,statusText:'Forbidden'});
    expect(component.data()).toBeNull();
    expect(component.index()).toBe(0);
    expect(component.failed()).toBeTruthy();
  });
});
