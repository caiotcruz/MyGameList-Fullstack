import { authGuard } from './guards/auth.guard';
import { inject } from '@angular/core';
import { Router, CanActivateFn } from '@angular/router';
import { SafetyService } from './services/safety';
import { catchError, map, of } from 'rxjs';
import { Routes } from '@angular/router';


const staffGuard:CanActivateFn=()=>{
  const fallback=inject(Router).createUrlTree(['/home']);
  return inject(SafetyService).me().pipe(map(me=>me.moderator || fallback),catchError(()=>of(fallback)));
};

export const routes: Routes = [
    { path:'termos',title:'Termos de Uso · MyGameList',loadComponent:()=>import('./pages/legal/legal').then(m=>m.Legal) },
    { path:'politica-de-privacidade',title:'Política de Privacidade · MyGameList',loadComponent:()=>import('./pages/legal/legal').then(m=>m.Legal) },
    { path:'steam',canActivate:[authGuard],loadComponent:()=>import('./pages/steam/steam').then(m=>m.Steam) },
    { path:'admin',canActivate:[authGuard,staffGuard],loadComponent:()=>import('./pages/admin/admin').then(m=>m.Admin) },
    { path: 'lists/:id', canActivate: [authGuard], loadComponent: () => import('./components/custom-lists/list-page').then(m => m.ListPage) },
    { path: 'privacy', canActivate: [authGuard], loadComponent: () => import('./pages/privacy/privacy').then(m => m.Privacy) },
    { path: '', redirectTo: 'landing', pathMatch: 'full' },
    { path: 'login', loadComponent: () => import('./pages/login/login').then(m => m.Login) },
    { path: 'releases', canActivate: [authGuard], loadComponent: () => import('./pages/releases/releases').then(m => m.Releases) },
    { path: 'search', canActivate: [authGuard], loadComponent: () => import('./pages/search/search').then(m => m.Search) },
    { path: 'community', canActivate: [authGuard], loadComponent: () => import('./pages/community/community').then(m => m.Community) },
    { path: 'profile/:id', canActivate: [authGuard], loadComponent: () => import('./pages/profile/profile').then(m => m.Profile) },
    { path: 'register', loadComponent: () => import('./pages/register/register').then(m => m.Register)},
    { path: 'home', canActivate: [authGuard], loadComponent: () => import('./pages/home/home').then(m => m.Home) },
    { path: 'game/:id', canActivate: [authGuard], loadComponent: () => import('./pages/game-details/game-details').then(m => m.GameDetails) },
    { path: 'messages', canActivate: [authGuard], loadComponent: () => import('./pages/messages/messages').then(m => m.Messages) },
    { path: 'messages/:userId', canActivate: [authGuard], loadComponent: () => import('./pages/messages/messages').then(m => m.Messages) },
    { path: 'landing', loadComponent: () => import('./pages/landing/landing').then(m => m.Landing) },
    { path: 'verify', loadComponent: () => import('./pages/verify/verify').then(m => m.Verify) },
    { path: 'forgot-password', loadComponent: () => import('./pages/forgot-password/forgot-password').then(m => m.ForgotPassword) },
    { path: 'reset-password', loadComponent: () => import('./pages/reset-password/reset-password').then(m => m.ResetPassword) },
    { path: '**', redirectTo: 'landing' }
];