import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { Releases } from './releases';

describe('Release calendar',()=>{
  function setup(){
    TestBed.configureTestingModule({imports:[Releases],providers:[provideHttpClient(),provideHttpClientTesting(),provideRouter([])]});
    const fixture=TestBed.createComponent(Releases);
    fixture.detectChanges();
    const page=fixture.componentInstance;
    const http=TestBed.inject(HttpTestingController);
    const first=http.expectOne(r=>r.url.endsWith('/games/releases'));
    return {page,http,first};
  }

  it('loads any day separately and cancels stale responses when switching platform',()=>{
    const {page,http,first}=setup();
    first.flush({items:[],more:false});
    page.select(12);
    const old=http.expectOne(r=>r.params.get('day')==='12');
    page.changeConsole('NINTENDO');
    expect(old.cancelled).toBe(true);
    http.expectOne(r=>r.params.get('console')==='NINTENDO' && r.params.get('day')==='12')
      .flush({items:[{id:42,date:page.calendar().month+'-12'}],more:false});
    expect(page.marked().has(12)).toBe(true);
    page.move(1);
    expect(page.day()).toBeNull();
    expect(page.marked().size).toBe(0);
    http.expectOne(r=>!r.params.has('day') && r.params.get('console')==='NINTENDO').flush({items:[],more:false});
    http.verify();
  });

  it('preserves loaded games on failure and retries the same page without duplicates',()=>{
    const {page,http,first}=setup();
    const game={id:1,date:page.calendar().month+'-08'};
    first.flush({items:[game],more:true});
    page.load(true);
    http.expectOne(r=>r.params.get('page')==='2').flush({}, {status:503,statusText:'Offline'});
    expect(page.items()).toHaveLength(1);
    page.load(true);
    http.expectOne(r=>r.params.get('page')==='2').flush({items:[game,{...game,id:2}],more:false});
    expect(page.groups()[0].games).toHaveLength(2);
    expect(page.failure()).toBe('');
    http.verify();
  });
});
