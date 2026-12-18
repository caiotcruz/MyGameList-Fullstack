import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { ComponentFixture, TestBed } from '@angular/core/testing';

import { Feed } from './feed';

describe('Feed', () => {
  let component: Feed;
  let fixture: ComponentFixture<Feed>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
      imports: [Feed]
    })
    .compileComponents();

    fixture = TestBed.createComponent(Feed);
    component = fixture.componentInstance;
    await fixture.whenStable();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });

  it('resets the cursor and cancels the old page on filter change', () => {
    const http=TestBed.inject(HttpTestingController);
    const first=http.expectOne(r=>r.url.endsWith('/activities'));
    first.flush({items:[],hasMore:true,nextCursor:30});
    component.loadMore();
    const old=http.expectOne(r=>r.params.get('before')==='30');
    component.filters={scope:'FRIENDS',kind:'POST',hideSpoilers:true};
    component.reload();
    expect(old.cancelled).toBe(true);
    http.expectOne(r=>r.params.get('scope')==='FRIENDS' && r.params.get('kind')==='POST'
      && r.params.get('hideSpoilers')==='true' && !r.params.has('before')).flush({items:[],hasMore:false});
  });

  it('keeps the draft after failure and prevents duplicate submissions', () => {
    const http=TestBed.inject(HttpTestingController);
    component.draft={text:'Minha dica',gameId:null,spoiler:true};
    component.publish();
    component.publish();
    const post=http.expectOne(r=>r.method==='POST');
    expect(post.request.body).toEqual(component.draft);
    post.flush({}, {status:500,statusText:'Error'});
    expect(component.draft.text).toBe('Minha dica');
    expect(component.saving).toBe(false);
  });

  it('renders a post without a game and conceals spoilers', () => {
    const http=TestBed.inject(HttpTestingController);
    http.expectOne(r=>r.url.endsWith('/activities')).flush({items:[
      {id:1,user:{name:'Alice',id:2},game:null,types:['POST'],reviewText:'Segredo',reviewSpoiler:true}
    ],hasMore:false});
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).not.toContain('Segredo');
    fixture.nativeElement.querySelector('.spoiler-warning-glass').click();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Segredo');
    expect(fixture.nativeElement.querySelector('.game-cover')).toBeNull();
  });
});
