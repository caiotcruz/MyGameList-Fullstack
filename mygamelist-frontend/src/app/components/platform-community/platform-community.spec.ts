import { TestBed } from '@angular/core/testing';
import { PlatformCommunity } from './platform-community';
describe('PlatformCommunity',()=>{
 it('sorts counts and computes shares using only reported platforms',()=>{
  const fixture=TestBed.createComponent(PlatformCommunity);
  const counts=[{platform:'PC',users:2},{platform:'NINTENDO',users:6}];
  fixture.componentRef.setInput('counts',counts);fixture.detectChanges();
  expect(fixture.componentInstance.total).toBe(8);
  expect(fixture.componentInstance.rows[0].percent).toBe(75);
  expect(fixture.componentInstance.rows[0].label).toBe('Nintendo');
  expect(counts[0].platform).toBe('PC');
  expect(fixture.nativeElement.querySelectorAll('li').length).toBe(2);
 });
 it('renders an empty state without misleading counts',()=>{
  const fixture=TestBed.createComponent(PlatformCommunity);
  fixture.componentRef.setInput('counts',[]);fixture.detectChanges();
  expect(fixture.nativeElement.querySelector('.platform-empty')).toBeTruthy();
  expect(fixture.nativeElement.querySelector('.platform-total')).toBeNull();
 });
});
