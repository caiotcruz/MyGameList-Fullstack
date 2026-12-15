import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { ComponentFixture, TestBed } from '@angular/core/testing';

import { Profile } from './profile';

describe('Profile', () => {
  let component: Profile;
  let fixture: ComponentFixture<Profile>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
      imports: [Profile]
    })
    .compileComponents();

    fixture = TestBed.createComponent(Profile);
    component = fixture.componentInstance;
    await fixture.whenStable();
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });
  it('does not expose pending platform edits until saved',()=>{
    component.displayedPlatforms=['STEAM'];component.abrirEdicao();
    component.toggleDisplayedPlatform('NINTENDO',true);component.toggleDisplayedPlatform('STEAM',false);
    expect(component.editData.displayedPlatforms).toEqual(['NINTENDO']);expect(component.displayedPlatforms).toEqual(['STEAM']);
    component.abrirEdicao();expect(component.editData.displayedPlatforms).toEqual(['STEAM']);
    component.toggleDisplayedPlatform('STEAM',false);expect(component.editData.displayedPlatforms).toEqual([]);
  });

  it('shows only currently playing games and hides private entries from visitors',()=>{
    component.userGames=[
      {id:1,status:'PLAYING',game:{rawgId:1,title:'Public game'}},
      {id:2,status:'PLAYING',hidden:true,game:{rawgId:2,title:'Private game'}},
      {id:3,status:'COMPLETED',game:{rawgId:3,title:'Finished game'}}
    ];
    component.calcularHallDaFama();fixture.changeDetectorRef.markForCheck();fixture.detectChanges();
    expect(component.playingGames.map(g=>g.id)).toEqual([1]);
    expect(fixture.nativeElement.querySelector('.playing-now').textContent).toContain('Public game');
    expect(fixture.nativeElement.querySelector('.playing-now').textContent).not.toContain('Private game');
    component.isMyProfile=true;component.calcularHallDaFama();
    expect(component.playingGames.map(g=>g.id)).toEqual([1,2]);
    component.userGames=[];component.calcularHallDaFama();fixture.changeDetectorRef.markForCheck();fixture.detectChanges();
    expect(fixture.nativeElement.querySelector('.playing-now')).toBeNull();
  });

});
