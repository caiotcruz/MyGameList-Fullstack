import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router } from '@angular/router';
import { LEGAL_VERSION } from '../../pages/legal/edition';
import { GoogleSignIn } from './google-sign-in';
import { environment } from '../../../environments/environment';

describe('GoogleSignIn', () => {
  const url = environment.apiUrl + '/auth/google';
  const navigate = vi.fn();
  let callback: (result: {credential: string}) => void;
  const id = {
    initialize: vi.fn(config => callback = config.callback),
    renderButton: vi.fn((el: HTMLElement) => {
      el.appendChild(document.createElement('iframe'));
      vi.spyOn(el,'getBoundingClientRect').mockReturnValue({height:40} as DOMRect);
    })
  };
  beforeEach(() => {
    vi.clearAllMocks();
    localStorage.clear();
    vi.stubGlobal('google', {accounts:{id}});
    TestBed.configureTestingModule({imports:[GoogleSignIn], providers:[
      provideHttpClient(), provideHttpClientTesting(), {provide:Router,useValue:{navigate}}
    ]});
  });
  afterEach(() => {
    TestBed.inject(HttpTestingController).verify();
    vi.unstubAllGlobals();
    localStorage.clear();
  });

  it('does not load a button when disabled', () => {
    const fixture = TestBed.createComponent(GoogleSignIn);
    fixture.detectChanges();
    TestBed.inject(HttpTestingController).expectOne(url+'/start').flush({clientId:'',nonce:''});
    expect(id.renderButton).not.toHaveBeenCalled();
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('GOOGLE_CLIENT_ID');
    fixture.nativeElement.querySelector('button').click();
    TestBed.inject(HttpTestingController).expectOne(url+'/start').flush({clientId:'',nonce:''});
  });

  it('offers a retry if the API is unavailable', () => {
    const fixture = TestBed.createComponent(GoogleSignIn);
    fixture.detectChanges();
    TestBed.inject(HttpTestingController).expectOne(url+'/start').flush({}, {status:503,statusText:'Unavailable'});
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toContain('Tentar novamente');
    expect(id.initialize).not.toHaveBeenCalled();
  });

  for (const step of ['CREATE','LINK']) {
    it('finishes '+step+' without persisting the Google credential', async () => {
      const fixture = TestBed.createComponent(GoogleSignIn);
      const http = TestBed.inject(HttpTestingController);
      fixture.detectChanges();
      http.expectOne(url+'/start').flush({clientId:'client.apps.googleusercontent.com',nonce:'challenge'});
      await fixture.whenStable();
      expect(fixture.componentInstance.ready()).toBe(true);
      expect(id.initialize).toHaveBeenCalledWith(expect.objectContaining({nonce:'challenge'}));
      callback({credential:'google-token'});
      http.expectOne(url).flush({step,session:null});
      fixture.detectChanges();
      expect(fixture.nativeElement.querySelector('input').type).toBe(step==='CREATE'?'text':'password');
      expect(localStorage.length).toBe(0);
      fixture.componentInstance.value = 'chosen';
      if(step==='CREATE'){
        fixture.componentInstance.submit();
        http.expectNone(url);
        fixture.nativeElement.querySelector('input[type=checkbox]').click();
      }
      fixture.componentInstance.submit();
      const req = http.expectOne(url);
      expect(req.request.body).toEqual({credential:'google-token',[step==='CREATE'?'name':'password']:'chosen',...(step==='CREATE'?{acceptedVersion:LEGAL_VERSION}:{})});
      req.flush({step:'DONE',session:{token:'app-token',userId:4,name:'Player'}});
      expect(localStorage.getItem('token')).toBe('app-token');
      expect(JSON.stringify(localStorage)).not.toContain('google-token');
      expect(navigate).toHaveBeenCalledWith(['/home']);
    });
  }
});
