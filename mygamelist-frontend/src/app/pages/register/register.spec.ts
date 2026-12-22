import { provideHttpClient } from '@angular/common/http';
import { LEGAL_VERSION } from '../legal/edition';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { ComponentFixture, TestBed } from '@angular/core/testing';

import { Register } from './register';

describe('Register', () => {
  let component: Register;
  let fixture: ComponentFixture<Register>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
      imports: [Register]
    })
    .compileComponents();

    fixture = TestBed.createComponent(Register);
    component = fixture.componentInstance;
    await fixture.whenStable();
  });

  it('does not submit registration before explicit acceptance',()=>{
    const http=TestBed.inject(HttpTestingController);
    component.name='Player'; component.email='player@example.test';component.password='test-password';
    component.onRegister();
    http.expectNone(r=>r.url.endsWith('/auth/register'));
    fixture.nativeElement.querySelector('app-acceptance input').click();
    component.onRegister();
    const request=http.expectOne(r=>r.url.endsWith('/auth/register'));
    expect(request.request.body.acceptedVersion).toBe(LEGAL_VERSION);
  });
  it('should create', () => {
    expect(component).toBeTruthy();
  });
});
