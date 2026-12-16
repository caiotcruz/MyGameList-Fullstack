import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController } from '@angular/common/http/testing';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { GameFriends } from './game-friends';
import { environment } from '../../../environments/environment';

describe('GameFriends',()=>{
  const empty={total:0,rated:0,average:null};
  const player={id:4,name:'Dani',platform:null,avatar:null,score:null,status:'PLAYING',mutual:true};
  function setup(){
    TestBed.configureTestingModule({imports:[GameFriends],providers:[
      provideHttpClient(),provideHttpClientTesting(),provideRouter([])
    ]});
    const fixture=TestBed.createComponent(GameFriends);
    const http=TestBed.inject(HttpTestingController);
    function game(id:number){
      fixture.componentRef.setInput('rawgId',id);
      fixture.detectChanges();
      return http.expectOne(req=>req.url===environment.apiUrl+'/games/'+id+'/friends');
    }
    return {fixture,game,el:fixture.nativeElement as HTMLElement,http};
  }
  afterEach(()=>TestBed.inject(HttpTestingController).verify());

  it('cancels an old game and leaves no empty section',()=>{
    const {game,el,fixture}=setup();
    const previous=game(1);
    const current=game(2);
    expect(previous.cancelled).toBe(true);
    current.flush({scope:'FOLLOWING',friends:empty,following:empty,players:[],more:false});
    fixture.detectChanges();
    expect(el.querySelector('section')).toBeNull();
  });

  it('does not substitute zero for missing ratings or invent a platform',()=>{
    const {fixture,game,el}=setup();
    const single={...empty,total:1};
    game(5).flush({scope:'FRIENDS',friends:single,following:single,players:[player],more:false});
    fixture.detectChanges();
    expect(el.querySelector('a')?.getAttribute('href')).toBe('/profile/4');
    expect(el.querySelector('.average')).toBeNull();
    expect(el.querySelector('app-platform-badge')).toBeNull();
    expect(el.textContent).toContain('Jogando');
    game(6).flush({scope:'FOLLOWING',friends:empty,following:empty,players:[],more:false});
    fixture.detectChanges();
    expect(el.textContent).not.toContain('Dani');
  });

  it('selects the group average and can recover after an error',()=>{
    const {fixture,game,el,http}=setup();
    const friends={total:1,rated:1,average:8};
    const following={total:2,rated:2,average:8.5};
    game(7).flush({scope:'FRIENDS',friends,following,players:[player],more:false});
    fixture.detectChanges();
    el.querySelectorAll('button')[1].click();
    http.expectOne(req=>req.params.get('scope')==='FOLLOWING').flush({
      scope:'FOLLOWING',friends,following,players:[player,{...player,id:5,name:'Gui',score:9}],more:false});
    fixture.detectChanges();
    expect(el.textContent).toContain('8,5');
    expect(el.textContent).toContain('Gui');
    game(8).flush({}, {status:503,statusText:'Unavailable'});
    fixture.detectChanges();
    el.querySelector('button')!.click();
    http.expectOne(req=>req.params.get('scope')==='AUTO').flush({scope:'FRIENDS',friends,following,players:[player]});
    fixture.detectChanges();
    expect(el.textContent).toContain('Dani');
  });
});
