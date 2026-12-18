import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { ComponentFixture, TestBed } from '@angular/core/testing';

import { Community } from './community';

describe('Community', () => {
  let component: Community;
  let fixture: ComponentFixture<Community>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
      imports: [Community]
    })
    .compileComponents();

    fixture = TestBed.createComponent(Community);
    component = fixture.componentInstance;
    await fixture.whenStable();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  const tick=()=>new Promise(resolve=>setTimeout(resolve,10));
  const person={id:8,name:'Luna',level:3,following:false,common:1,connections:0,via:[]};
  it('cancels stale results and resets pagination on filter change',async()=>{
    const http=TestBed.inject(HttpTestingController);
    await tick();
    const old=http.expectOne(r=>r.params.get('filter')==='FOR_YOU');
    component.choose(component.filters[1]);
    expect(old.cancelled).toBe(true);
    await tick();
    http.expectOne(r=>r.params.get('filter')==='PLAYING' && !r.params.get('cursor'))
      .flush({items:[person],next:'2:8'});
    component.load(true);
    await tick();
    http.expectOne(r=>r.params.get('cursor')==='2:8')
      .flush({items:[person,{...person,id:9}],next:null});
    expect(component.people().map(p=>p.id)).toEqual([8,9]);
  });
  it('does not double follow or show success after failure',async()=>{
    const http=TestBed.inject(HttpTestingController);
    await tick();
    http.expectOne(r=>r.url.endsWith('/discover')).flush({items:[person],next:null});
    component.toggle(component.people()[0]);
    component.toggle(component.people()[0]);
    http.expectOne(r=>r.url.endsWith('/8/follow')).flush({}, {status:403,statusText:'Forbidden'});
    expect(component.pending().size).toBe(0);
    expect(component.people()[0].following).toBe(false);
    component.toggle(component.people()[0]);
    http.expectOne(r=>r.url.endsWith('/8/follow')).flush({});
    expect(component.people()[0].following).toBe(true);
  });
});
