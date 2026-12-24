import { provideHttpClient } from '@angular/common/http';
import { provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { ComponentFixture, TestBed } from '@angular/core/testing';

import { setLanguage } from '../../i18n';
import { AuthService } from '../../services/auth';
import { Login } from './login';

describe('Login', () => {
  let component: Login;
  let fixture: ComponentFixture<Login>;

  beforeEach(async () => {
    await TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
      imports: [Login]
    })
    .compileComponents();

    fixture = TestBed.createComponent(Login);
    component = fixture.componentInstance;
    await fixture.whenStable();
  });

  afterEach(() => {
    setLanguage('pt-BR');
    localStorage.removeItem('mgl.language');
  });

  it('changes language in place and keeps the preference on logout', async () => {
    const root: HTMLElement = fixture.nativeElement;
    const email = root.querySelector<HTMLInputElement>('#email')!;
    email.value = 'test@example.com';
    email.dispatchEvent(new Event('input'));
    root.querySelector<HTMLButtonElement>('app-language button[lang=en]')!.click();
    await fixture.whenStable();
    expect(root.textContent).toContain('Forgot password');
    expect(component.email).toBe('test@example.com');
    expect(document.documentElement.lang).toBe('en-US');
    TestBed.inject(AuthService).logout();
    expect(localStorage.getItem('mgl.language')).toBe('en-US');
  });

  it('should create', () => {
    expect(component).toBeTruthy();
  });
});
