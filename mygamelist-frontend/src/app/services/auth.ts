import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import { environment } from '../../environments/environment';
import { ApiResponse } from '../models/api-response';

interface LoginResponse {
  token: string;
  userId: number;
  name: string;
}

@Injectable({
  providedIn: 'root'
})
export class AuthService {
  private http = inject(HttpClient);
  //private apiUrl ="https://mygamelist-api-65ts.onrender.com/auth";
  private apiUrl = environment.apiUrl + '/auth';

  constructor() { }

  googleStart() {
    return this.http.post<{clientId: string; nonce: string}>(this.apiUrl + '/google/start', {});
  }

  googleLogin(credential: string, fields: { name?: string; password?: string; acceptedVersion?: string }) {
    return this.http.post<{step: 'LINK' | 'CREATE' | 'DONE'; session: LoginResponse | null}>(
      this.apiUrl + '/google', {credential, ...fields}
    );
  }

  saveSession(session: LoginResponse) {
    localStorage.setItem('token', session.token);
    localStorage.setItem('userId', String(session.userId));
    localStorage.setItem('userName', session.name);
  }

  login(credentials: any) {
    return this.http.post<ApiResponse<LoginResponse>>(`${this.apiUrl}/login`, credentials);
  }

  register(userData: any) {
    return this.http.post<ApiResponse<void>>(`${this.apiUrl}/register`, userData);
  }

  verify(data: { email: string, codigo: string }) {
    return this.http.post<ApiResponse<void>>(`${this.apiUrl}/verify`, data);
  }

  logout() {
    localStorage.removeItem('token');
    const language = localStorage.getItem('mgl.language');
    localStorage.clear();
    if (language === 'en-US') localStorage.setItem('mgl.language', language);
  }

  isLoggedIn(): boolean {
    return !!localStorage.getItem('token');
  }

  forgotPassword(email: string) {
    return this.http.post<ApiResponse<void>>(`${this.apiUrl}/forgot-password`, { email });
  }

  resetPassword(data: any) {
    return this.http.post<ApiResponse<void>>(`${this.apiUrl}/reset-password`, data);
  }
}