import { translate as translateUi } from '../../i18n';
import { ChangeDetectorRef, Component, inject, OnInit, OnDestroy, ChangeDetectionStrategy } from '@angular/core';
import { CommonModule } from '@angular/common';
import { RouterModule, Router, NavigationEnd } from '@angular/router'; 
import { SafetyService } from '../../services/safety';
import { AuthService } from '../../services/auth';
import { NotificationService } from '../../services/notification';
import { MessageService } from '../../services/message';
import { filter, takeUntil } from 'rxjs/operators';
import { Subject, Subscription } from 'rxjs';
import { errorMessage } from '../../services/feedback';

@Component({
  selector: 'app-navbar',
  standalone: true,
  imports: [CommonModule, RouterModule],
  templateUrl: './navbar.html',
  changeDetection: ChangeDetectionStrategy.Eager,
  styleUrl: './navbar.css'
})
export class Navbar implements OnInit, OnDestroy {
  readonly tr = translateUi;

  authService = inject(AuthService);
  router = inject(Router);
  notificationService = inject(NotificationService);
  messageService = inject(MessageService);

  private cdr = inject(ChangeDetectorRef);
  private destroyed$ = new Subject<void>();
  private countRequest?: Subscription;
  private notificationRequest?: Subscription;
  notificationsLoading = false;
  notificationsError = '';
  unreadCount = 0;
  unreadMessages = 0;
  notifications: any[] = [];
  showDropdown = false;

  private intervalId: any;

  private safety=inject(SafetyService);
  private staffUser:string|null=null;
  staff=false;
  private checkStaff(force=false){
    const id=this.shouldShowNavbar()?this.myId:null;
    if(!force && id===this.staffUser) return;
    if(id!==this.staffUser) this.staff=false;
    this.staffUser=id;
    if(!id) return;
    this.safety.me().pipe(takeUntil(this.destroyed$)).subscribe({
      next:me=>{if(this.staffUser===id){this.staff=me.moderator;this.cdr.markForCheck();}},
      error:()=>{this.staff=false;this.cdr.markForCheck();}
    });
  }

  ngOnInit() {
    this.checkStaff();
    this.checarNotificacoes();
    this.checarMensagens();

    this.router.events.pipe(
      filter(event => event instanceof NavigationEnd), takeUntil(this.destroyed$)
    ).subscribe(() => {
      this.checkStaff();
      this.checarNotificacoes();
      this.checarMensagens();
    });

    this.intervalId = setInterval(() => {
      this.checkStaff(true);
      this.checarNotificacoes();
      this.checarMensagens();
    }, 30000);
  }

  ngOnDestroy() {
    this.destroyed$.next();
    this.destroyed$.complete();
    this.notificationRequest?.unsubscribe();
    if (this.intervalId) {
      clearInterval(this.intervalId);
    }
  }

  checarNotificacoes() {
    if (this.shouldShowNavbar()) {
      this.countRequest?.unsubscribe();
      this.countRequest=this.notificationService.getUnreadCount().pipe(takeUntil(this.destroyed$)).subscribe({
        next: (count) => { this.unreadCount = count; this.cdr.markForCheck(); },
        error: () => {}
      });
    }
  }

  checarMensagens() {
    if (this.shouldShowNavbar()) {
      this.messageService.getUnreadCount().pipe(takeUntil(this.destroyed$)).subscribe({
        next: (count) => { this.unreadMessages = count; this.cdr.markForCheck(); },
        error: () => { this.unreadMessages = 0; this.cdr.markForCheck(); }
      });
    }
  }

  get myId(): string | null {
    return localStorage.getItem('userId');
  }

  sair() {
    this.resetNotifications();
    this.authService.logout();
    this.router.navigate(['/landing']);
  }

  shouldShowNavbar(): boolean {
    if (!this.authService.isLoggedIn()) return false;
    const currentUrl = this.router.url;
    return !(currentUrl.startsWith('/termos') || currentUrl.startsWith('/politica-de-privacidade') || currentUrl.includes('/login') || currentUrl.includes('/register'));
  }

  toggleNotifications() {
    this.showDropdown = !this.showDropdown;
    this.notificationRequest?.unsubscribe();
    if (!this.showDropdown) {
      this.notificationsLoading = false;
      return;
    }
    this.loadNotifications();
  }

  loadNotifications() {
    this.notificationRequest?.unsubscribe();
    this.notificationsLoading = true;
    this.notificationsError = '';
    this.notificationRequest = this.notificationService.getNotifications()
      .pipe(takeUntil(this.destroyed$)).subscribe({
        next: data => {
          this.notifications = data;
          this.notificationsLoading = false;
          this.cdr.markForCheck();
          this.countRequest?.unsubscribe();
          const unread=data.filter(n=>!n.read);
          this.unreadCount=unread.length;
          if(!unread.length)return;
          const through=unread.reduce((max,n)=>Math.max(max,n.id),0);
          this.notificationService.markAllAsRead(through).pipe(takeUntil(this.destroyed$)).subscribe({
            next:()=>{
              if(this.notifications!==data)return;
              unread.forEach(n=>n.read=true);
              this.unreadCount=0;
              this.checarNotificacoes();
              this.cdr.markForCheck();
            },
            error:()=>{
              if(this.notifications!==data)return;
              this.notificationsError='Não foi possível marcar como lidas. Tente novamente.';
              this.cdr.markForCheck();
            }
          });
        },
        error: err => {
          this.notificationsLoading = false;
          this.notificationsError = errorMessage(err);
          this.cdr.markForCheck();
        }
      });
  }

  onNotificationClick(notif: any) {
    this.showDropdown = false;

    if (notif.actor?.id) {
      this.router.navigate(['/profile', notif.actor.id]);
    }
  }

  getNotificationText(type: string): string {
    switch(type) {
      case 'LIKE': return 'curtiu sua atividade';
      case 'COMMENT': return 'comentou na sua atividade';
      case 'FOLLOW': return 'começou a te seguir';
      default: return 'interagiu com você';
    }
  }

  formatDate(dateStr: string): string {
    const date = new Date(dateStr);
    return date.toLocaleDateString(this.tr('pt-BR')) + ' ' + date.toLocaleTimeString(this.tr('pt-BR'), {hour: '2-digit', minute:'2-digit'});
  }

  resetNotifications() {
    this.countRequest?.unsubscribe();
    this.notificationRequest?.unsubscribe();
    this.notificationsLoading = false;
    this.notificationsError = ''; 
    this.notifications = [];
    this.unreadCount = 0;
    this.showDropdown = false;
  }
}