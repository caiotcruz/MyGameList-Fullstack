import { TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { LEGAL_VERSION } from '../legal/edition';
import { Privacy } from './privacy';

describe('Content preferences',()=>{
  it('requires an explicit choice, restores a failed save and keeps messaging settings independent',async()=>{
    TestBed.configureTestingModule({imports:[Privacy],providers:[
      provideRouter([]),provideHttpClient(),provideHttpClientTesting()
    ]});
    const fixture=TestBed.createComponent(Privacy);
    const http=TestBed.inject(HttpTestingController);
    fixture.detectChanges();
    http.expectOne(r=>r.url.endsWith('/safety/me')).flush({messagePolicy:'NOBODY',moderator:false});
    http.expectOne(r=>r.url.endsWith('/safety/blocks')).flush([]);
    await fixture.whenStable();
    http.expectOne(r=>r.url.endsWith('/account/legal')).flush({version:null,acceptedAt:null});
    fixture.detectChanges();
    const receipt=fixture.nativeElement.querySelector('app-legal-receipt');
    expect(receipt.querySelector('button').disabled).toBe(true);
    receipt.querySelector('input').click();
    fixture.detectChanges();
    receipt.querySelector('button').click();
    const accept=http.expectOne(r=>r.url.endsWith('/account/legal') && r.method==='POST');
    expect(accept.request.body).toEqual({acceptedVersion:LEGAL_VERSION});
    accept.flush({version:LEGAL_VERSION,acceptedAt:'2026-12-22T12:00:00Z'});
    fixture.detectChanges();
    expect(receipt.textContent).toContain('Aceite registrado');
    const checkbox:HTMLInputElement=fixture.nativeElement.querySelector('.content-option input');
    const save:HTMLButtonElement=fixture.nativeElement.querySelector('.content-card button');
    expect(checkbox.checked).toBe(false);
    expect(save.disabled).toBe(true);
    checkbox.click(); fixture.detectChanges(); save.click();
    const change=http.expectOne(r=>r.url.endsWith('/safety/content'));
    expect(change.request.method).toBe('PUT');
    expect(change.request.body).toEqual({showExplicit:true});
    change.flush({}, {status:503,statusText:'Unavailable'});
    await fixture.whenStable();
    expect(checkbox.checked).toBe(false);
    expect(fixture.componentInstance.policy).toBe('NOBODY');
    http.verify();
  });
});
