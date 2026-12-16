import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { of } from 'rxjs';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { environment } from '../../../environments/environment';
import { ListShelf } from './list-shelf';
import { ListPage } from './list-page';

describe('Custom lists',()=>{
  const url=environment.apiUrl+'/lists';
  beforeEach(()=>TestBed.configureTestingModule({
    imports:[ListShelf,ListPage],providers:[provideRouter([]),provideHttpClient(),provideHttpClientTesting()]
  }));
  afterEach(()=>TestBed.inject(HttpTestingController).verify());

  it('clears the previous profile while the next one is loading',()=>{
    const fixture=TestBed.createComponent(ListShelf);
    const http=TestBed.inject(HttpTestingController);
    fixture.componentRef.setInput('profile',1);
    fixture.detectChanges();
    http.expectOne(url+'?profile=1').flush([{id:12,title:'Adventure',published:true,total:1,covers:[]}]);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Adventure');
    fixture.componentRef.setInput('profile',2);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).not.toContain('Adventure');
    http.expectOne(url+'?profile=2').flush([]);
    fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('section')).toBeNull();
  });

  it('loads the game picker only on demand and creates a private list by default',()=>{
    const fixture=TestBed.createComponent(ListShelf);
    const http=TestBed.inject(HttpTestingController);
    fixture.componentRef.setInput('game',42);
    fixture.detectChanges();
    http.expectNone(url+'?game=42');
    fixture.nativeElement.querySelector('dialog').showModal=vi.fn();
    const panel=fixture.componentInstance;
    panel.open();
    http.expectOne(url+'?game=42').flush([]);
    panel.draft.title='Top 5';
    panel.create();
    const req=http.expectOne(url+'?game=42');
    expect(req.request.body.published).toBe(false);
    req.flush({}, {status:503,statusText:'Unavailable'});
    expect(panel.draft.title).toBe('Top 5');
    expect(panel.pending()).toBe(false);
  });

  it('keeps the original order until saved and preserves edits on version conflict',()=>{
    TestBed.overrideProvider(ActivatedRoute,{useValue:{paramMap:of(convertToParamMap({id:'12'}))}});
    const fixture=TestBed.createComponent(ListPage);
    const http=TestBed.inject(HttpTestingController);
    const page=fixture.componentInstance;
    http.expectOne(url+'/12').flush({info:{mine:true,revision:9},items:[{rawgId:3},{rawgId:7}],comments:[]});
    const d=page.data()!;
    page.startOrder(d);page.move(1,0);
    expect(d.items[0].rawgId).toBe(3);
    page.reorder(d);
    const req=http.expectOne(url+'/12/order');
    expect(req.request.body).toEqual({revision:9,ids:[7,3]});
    req.flush({message:'Desatualizada'}, {status:409,statusText:'Conflict'});
    expect(page.sorting()).toBe(true);
    expect(page.ordered()[0].rawgId).toBe(7);
  });
});
