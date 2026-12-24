import { LanguagePicker, translate as translateUi } from '../../i18n';
import { passwordError } from '../../shared/password-policy';
import { TEXT_LIMITS } from '../../shared/text-limits';
import { Acceptance } from '../../pages/legal/acceptance';
import { LEGAL_VERSION } from '../../pages/legal/edition';
import { Component, inject, ChangeDetectorRef, ChangeDetectionStrategy } from '@angular/core';
import { FormsModule } from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { AuthService } from '../../services/auth';
import { CommonModule } from '@angular/common';
import { finalize } from 'rxjs/operators';
import { ApiResponse } from '../../models/api-response';

import { GoogleSignIn } from '../../components/google-sign-in/google-sign-in';

@Component({
  selector: 'app-register',
  standalone: true,
  imports: [LanguagePicker, Acceptance, GoogleSignIn, FormsModule, RouterLink, CommonModule],
  templateUrl: './register.html',
  changeDetection: ChangeDetectionStrategy.Eager,
  styleUrl: './register.css'
})
export class Register {
  readonly tr = translateUi;

  readonly limits = TEXT_LIMITS;

  private authService = inject(AuthService);
  public router = inject(Router);
  private cdr = inject(ChangeDetectorRef);

  accepted = false;
  name = '';
  email = '';
  password = '';

  isLoading = false;
  errorMessage = '';

  onRegister() {
    if (this.isLoading) return;

    if (!this.name || !this.email || !this.password) {
      this.errorMessage = 'Preencha todos os campos.';
      return;
    }

    const invalidPassword=passwordError(this.password);
    if (invalidPassword) {
      this.errorMessage = invalidPassword;
      return;
    }

    if(!this.accepted){
      this.errorMessage='Confira os Termos de Uso e a Política de Privacidade para continuar.';
      return;
    }
    this.isLoading = true;
    this.errorMessage = '';
    this.cdr.detectChanges();

    const userData = {
      name: this.name,
      email: this.email,
      password: this.password,
      acceptedVersion: LEGAL_VERSION
    };

    this.authService.register(userData)
      .pipe(
        finalize(() => {
          this.isLoading = false;
          this.cdr.detectChanges();
        })
      )
      .subscribe({
        next: (res: ApiResponse<void>) => {
          console.log(res.message);
          this.router.navigate(['/verify'], {
            queryParams: { email: this.email }
          });
        },
        error: (err) => {
          console.error('Erro no registro:', err);

          if (err.error && err.error.message) {
            this.errorMessage = err.error.message;
          } else if (err.status === 0) {
            this.errorMessage = 'Servidor offline. Tente mais tarde.';
          } else {
            this.errorMessage = 'Erro inesperado ao criar conta.';
          }
        }
      });
  }
}
