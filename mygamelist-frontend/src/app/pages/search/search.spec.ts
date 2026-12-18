import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { ComponentFixture, TestBed } from '@angular/core/testing';

import { Search } from './search';

describe('Search', () => {
  let component: Search;
  let fixture: ComponentFixture<Search>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
      imports: [Search]
    })
    .compileComponents();

    fixture = TestBed.createComponent(Search);
    component = fixture.componentInstance;
    await fixture.whenStable();
  });

  afterEach(()=>localStorage.clear());

  it('filters a game added locally while recommendations load',()=>{
    localStorage.setItem('token','fixture');component.carregarRecomendacoes();
    component.userGameIds.add(22);
    TestBed.inject(HttpTestingController).expectOne(r=>r.url.endsWith('/games/recommendations')).flush({state:'READY',pendingGenres:0,genres:[],games:[
      {rawgId:22,title:'Already added',matchedGenres:[],affinity:.8},
      {rawgId:23,title:'New',matchedGenres:['puzzle'],affinity:.8}
    ]});
    expect(component.recommendations?.games.map(g=>g.rawgId)).toEqual([23]);
    expect(component.recommendationsLoading).toBe(false);
  });

  it('allows retry without breaking search when recommendations fail',()=>{
    localStorage.setItem('token','fixture');component.games=[{id:5,name:'Search result'}];
    component.carregarRecomendacoes();
    const http=TestBed.inject(HttpTestingController);
    http.expectOne(r=>r.url.endsWith('/games/recommendations')).flush({}, {status:503,statusText:'Unavailable'});
    expect(component.recommendationsError).toContain('Não foi possível');
    expect(component.games[0].id).toBe(5);
    component.carregarRecomendacoes();
    http.expectOne(r=>r.url.endsWith('/games/recommendations')).flush({state:'EMPTY_HISTORY',pendingGenres:0,genres:[],games:[]});
    expect(component.recommendationsError).toBe('');
    expect(component.recommendations?.state).toBe('EMPTY_HISTORY');
  });

  it('ignores an obsolete recommendation response',()=>{
    localStorage.setItem('token','fixture');const http=TestBed.inject(HttpTestingController);
    component.carregarRecomendacoes();const older=http.expectOne(r=>r.url.endsWith('/games/recommendations'));
    component.carregarRecomendacoes();const newer=http.expectOne(r=>r.url.endsWith('/games/recommendations'));
    newer.flush({state:'READY',pendingGenres:0,genres:[],games:[]});
    older.flush({state:'EMPTY_HISTORY',pendingGenres:0,genres:[],games:[]});
    expect(component.recommendations?.state).toBe('READY');
  });

  it('should create' , () => {
    expect(component).toBeTruthy();
  });
  it('forwards filters and resets pagination without requiring a title', async()=>{
    const http=TestBed.inject(HttpTestingController);
    component.currentPage=4;component.genre='puzzle';component.minMetacritic=80;component.ordering='-metacritic';
    component.filtersChanged();
    await new Promise(resolve=>setTimeout(resolve,350));
    const request=http.expectOne(r=>r.url.endsWith('/games/search'));
    expect(request.request.params.get('query')).toBe('');
    expect(request.request.params.get('page')).toBe('1');
    expect(request.request.params.get('genre')).toBe('puzzle');
    expect(request.request.params.get('minMetacritic')).toBe('80');
    expect(request.request.params.get('ordering')).toBe('-metacritic');
    expect(request.request.params.get('paged')).toBe('true');
    request.flush({items:[],more:true});
    expect(fixture.nativeElement.querySelector('.load-more-footer')).toBeTruthy();
    component.carregarMais();await new Promise(resolve=>setTimeout(resolve,350));
    const more=http.expectOne(r=>r.url.endsWith('/games/search'));
    expect(more.request.params.get('page')).toBe('2');expect(more.request.params.get('genre')).toBe('puzzle');
    more.flush({items:[{id:1,name:"Game"}],more:false});expect(component.games.length).toBe(1);expect(component.hasMore).toBe(false);
  });
  it('cancels obsolete filters and distinguishes errors from empty results', async()=>{
    const http=TestBed.inject(HttpTestingController);
    component.genre='puzzle';component.filtersChanged();await new Promise(resolve=>setTimeout(resolve,350));
    const old=http.expectOne(r=>r.url.endsWith('/games/search'));
    component.genre='action';component.filtersChanged();expect(old.cancelled).toBe(true);
    await new Promise(resolve=>setTimeout(resolve,350));
    http.expectOne(r=>r.url.endsWith('/games/search')).flush({message:'Catálogo indisponível'},{status:503,statusText:'Unavailable'});
    expect(component.searchError).toBeTruthy();expect(component.games).toEqual([]);
    component.clearFilters();expect(component.hasSearch).toBe(false);
  });

  it('keeps filter edits isolated until Apply and discards cancelled edits',async()=>{
    const dialog={showModal:()=>{},close:()=>{}} as HTMLDialogElement;
    component.genre='puzzle';component.openFilters(dialog);component.draftFilters.genre='action';
    expect(component.genre).toBe('puzzle');
    component.openFilters(dialog);expect(component.draftFilters.genre).toBe('puzzle');
    component.draftFilters.minMetacritic=80;component.applyFilters(dialog);
    expect(component.genre).toBe('puzzle');expect(component.activeFilterCount).toBe(2);
    await new Promise(resolve=>setTimeout(resolve,350));
    const request=TestBed.inject(HttpTestingController).expectOne(r=>r.url.endsWith('/games/search'));
    expect(request.request.params.get('minMetacritic')).toBe('80');request.flush({items:[],more:false});
  });

  it('forwards console without a title and clears it with the other filters',async()=>{
    component.console='NINTENDO';component.filtersChanged();expect(component.hasSearch).toBe(true);expect(component.activeFilterCount).toBe(1);
    await new Promise(resolve=>setTimeout(resolve,350));
    const request=TestBed.inject(HttpTestingController).expectOne(r=>r.url.endsWith('/games/search'));
    expect(request.request.params.get('console')).toBe('NINTENDO');request.flush({items:[],more:false});
    component.clearFilters();expect(component.console).toBe('');expect(component.activeFilterCount).toBe(0);expect(component.hasSearch).toBe(false);
  });

});
