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

});
