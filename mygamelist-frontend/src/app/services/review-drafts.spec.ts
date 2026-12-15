import { ReviewDrafts } from './review-drafts';
import { vi } from 'vitest';

describe('ReviewDrafts',()=>{
 let drafts:ReviewDrafts;
 beforeEach(()=>{vi.useFakeTimers();localStorage.setItem('userId','1');sessionStorage.clear();drafts=new ReviewDrafts();});
 afterEach(()=>{drafts.ngOnDestroy();vi.useRealTimers();localStorage.clear();sessionStorage.clear();vi.restoreAllMocks();});
 it('batches rapid typing and restores the latest text immediately',()=>{
  const write=vi.spyOn(Storage.prototype,'setItem');
  drafts.save({rawgId:10,review:'a'});drafts.save({rawgId:10,review:'ab'});
  expect(write).not.toHaveBeenCalled();expect(drafts.restore(10).review).toBe('ab');
  vi.advanceTimersByTime(300);expect(write).toHaveBeenCalledTimes(1);
  expect(JSON.parse(sessionStorage.getItem('mgl:review-draft:1:10')!).entry.review).toBe('ab');
 });
 it('does not resurrect a draft after success or discard',()=>{
  drafts.save({rawgId:10,review:'pending'});drafts.clear(10);vi.advanceTimersByTime(300);
  expect(drafts.restore(10)).toBeNull();expect(sessionStorage.length).toBe(0);
 });
 it('keeps drafts isolated across account changes and flushes on page exit',()=>{
  drafts.save({rawgId:10,review:'user one'});localStorage.setItem('userId','2');
  expect(drafts.restore(10)).toBeNull();drafts.save({rawgId:10,review:'user two'});
  window.dispatchEvent(new Event('pagehide'));
  expect(drafts.restore(10).review).toBe('user two');localStorage.setItem('userId','1');expect(drafts.restore(10).review).toBe('user one');
 });
 it('retains the draft in memory when storage fails',()=>{
  vi.spyOn(Storage.prototype,'setItem').mockImplementation(()=>{throw new Error('quota');});
  drafts.save({rawgId:10,review:'retained'});vi.advanceTimersByTime(300);expect(drafts.restore(10).review).toBe('retained');
 });
});
