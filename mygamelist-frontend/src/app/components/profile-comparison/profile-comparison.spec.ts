import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { environment } from '../../../environments/environment';
import { ProfileComparison } from './profile-comparison';

describe('ProfileComparison', () => {
  function setup() {
    TestBed.configureTestingModule({imports:[ProfileComparison], providers:[
      provideRouter([]), provideHttpClient(), provideHttpClientTesting()
    ]});
    const fixture = TestBed.createComponent(ProfileComparison);
    fixture.componentRef.setInput('target', 7);
    fixture.detectChanges();
    const el = fixture.nativeElement.querySelector('dialog');
    el.showModal = vi.fn();
    el.close = vi.fn();
    const http = TestBed.inject(HttpTestingController);
    http.expectNone(() => true);
    fixture.componentInstance.open();
    const request = http.expectOne(environment.apiUrl+'/users/7/comparison');
    return {fixture, request, el};
  }

  it('cancels a pending comparison when navigating to another profile', () => {
    const {fixture,request,el} = setup();
    fixture.componentRef.setInput('target', 9);
    fixture.detectChanges();
    expect(request.cancelled).toBe(true);
    expect(el.close).toHaveBeenCalled();
  });

  it('keeps missing ratings out of the ranking and never renders missing affinity as 0%', () => {
    const {fixture,request,el} = setup();
    request.flush({name:'B',compatibility:null,minimum:3,paired:2,sharedGenres:[],common:[
      {rawgId:1,title:'A',mine:null,theirs:1},
      {rawgId:2,title:'B',mine:1,theirs:9},
      {rawgId:3,title:'C',mine:8,theirs:9}
    ]});
    fixture.detectChanges();
    expect(el.querySelector('strong').textContent).toBe('—');
    const panel = fixture.componentInstance;
    panel.changeOrder('Mais próximas');
    expect(panel.games().map(x=>x.title)).toEqual(['C','B']);
    panel.changeOrder('Mais distantes');
    expect(panel.games().map(x=>x.title)).toEqual(['B','C']);
    panel.changeOrder('Todos');
    expect(panel.games()).toHaveLength(3);
  });
});
