import { LanguagePicker, translate as translateUi } from '../../i18n';
import { Component, inject, ChangeDetectorRef, ChangeDetectionStrategy } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router } from '@angular/router';
import { AuthService } from '../../services/auth';
import { CommonModule } from '@angular/common';

import { GoogleSignIn } from '../../components/google-sign-in/google-sign-in';

@Component({
  selector: 'app-login',
  standalone: true,
  imports: [LanguagePicker, GoogleSignIn, FormsModule, CommonModule],
  templateUrl: './login.html',
  changeDetection: ChangeDetectionStrategy.Eager,
  styleUrl: './login.css'
})
export class Login {
  readonly tr = translateUi;

  private authService = inject(AuthService);
  public router = inject(Router);
  private cdr = inject(ChangeDetectorRef);

  email = '';
  password = '';
  isLoading = false;
  errorMessage = '';

  onLogin() {
    if (this.isLoading) return;
    
    if (!this.email || !this.password) {
      this.errorMessage = 'Por favor, preencha todos os campos.';
      return;
    }

    this.isLoading = true;
    this.errorMessage = '';
    this.cdr.detectChanges();

    const credentials = { email: this.email, password: this.password };

    this.authService.login(credentials).subscribe({
      next: (res) => { 
        this.isLoading = false;
        this.authService.saveSession(res.data);
        this.router.navigate(['/home']);
      },
      error: (err) => {
        this.isLoading = false;
        // Authentication failures are presented in the form, without logging credentials.

        if (err.error && err.error.message) {
          this.errorMessage = err.error.message;
        } else if (err.status === 401 || err.status === 403) {
          this.errorMessage = 'E-mail ou senha inválidos.';
        } else {
          this.errorMessage = 'Erro ao conectar com o servidor.';
        }
        
        this.cdr.detectChanges();
      }
    });
  }

  goToRegister() {
    this.router.navigate(['/register']);
  }
}