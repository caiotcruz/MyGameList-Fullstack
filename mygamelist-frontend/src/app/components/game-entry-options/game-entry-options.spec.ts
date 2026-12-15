import { TestBed, ComponentFixture } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting, HttpTestingController } from '@angular/common/http/testing';
import { GameEntryOptions } from './game-entry-options';
import { GAME_PLATFORMS } from '../../shared/game-platforms';
describe('GameEntryOptions',()=>{
 let fixture:ComponentFixture<GameEntryOptions>,http:HttpTestingController;
 beforeEach(()=>{
  TestBed.configureTestingModule({imports:[GameEntryOptions],providers:[provideHttpClient(),provideHttpClientTesting()]});
  fixture=TestBed.createComponent(GameEntryOptions);http=TestBed.inject(HttpTestingController);
 });
 afterEach(()=>http.verify({ignoreCancelled:true}));
 function open(id=1){fixture.componentRef.setInput('rawgId',id);fixture.detectChanges();return http.expectOne(r=>r.url.endsWith(`/${id}/platform-options`));}
 it('only offers Nintendo and an optional empty value for an exclusive',()=>{
  open().flush({known:true,platforms:['NINTENDO']});fixture.detectChanges();
  expect(fixture.componentInstance.platforms.map(p=>p.id)).toEqual(['NINTENDO']);
  expect(fixture.nativeElement.querySelectorAll('option').length).toBe(2);
  expect(fixture.componentInstance.platform).toBeNull();
 });
 it('allows all when metadata is missing',()=>{
  open().flush({known:false,platforms:GAME_PLATFORMS.map(p=>p.id)});fixture.detectChanges();
  expect(fixture.componentInstance.platforms.length).toBe(GAME_PLATFORMS.length);
 });
 it('preserves legacy values without making them selectable again',()=>{
  fixture.componentRef.setInput('platform','STEAM');open().flush({known:true,platforms:['NINTENDO']});fixture.detectChanges();
  expect(fixture.componentInstance.platform).toBe('STEAM');
  expect(fixture.nativeElement.querySelector('option[disabled]').textContent).toContain('registro anterior');
 });
 it('shows retry on failure instead of allowing every platform',async()=>{
  open().flush({}, {status:503,statusText:'Unavailable'});fixture.detectChanges();await fixture.whenStable();
  expect(fixture.nativeElement.querySelector('select').disabled).toBe(true);
  expect(fixture.componentInstance.platforms.length).toBe(0);
  fixture.nativeElement.querySelector('button').click();
  http.expectOne(r=>r.url.endsWith('/platform-options')).flush({known:true,platforms:['PC']});fixture.detectChanges();await fixture.whenStable();
  expect(fixture.nativeElement.querySelector('select').disabled).toBe(false);
 });
 it('cancels stale requests when switching games',()=>{
  const old=open(1);open(2).flush({known:true,platforms:['XBOX']});
  expect(old.cancelled).toBe(true);expect(fixture.componentInstance.platforms.map(p=>p.id)).toEqual(['XBOX']);
 });
 it('renders only console options for GTA VI and clears them when changing titles',()=>{
  open(1).flush({known:true,platforms:['PLAYSTATION','XBOX']});fixture.detectChanges();
  const options=()=>Array.from(fixture.nativeElement.querySelectorAll('option'),(o:any)=>o.textContent.trim());
  expect(options()).toEqual(['Não informar','Xbox','PlayStation']);
  open(2).flush({known:true,platforms:['NINTENDO']});fixture.detectChanges();
  expect(options()).toEqual(['Não informar','Nintendo']);
 });
});
