import { AfterViewInit, Directive, ElementRef, inject, OnDestroy } from '@angular/core';

// The browser makes the rest of the page inert, including the sidebar.
@Directive({ selector: 'dialog[mglModal]' })
export class Modal implements AfterViewInit, OnDestroy {
  private readonly dialog = inject<ElementRef<HTMLDialogElement>>(ElementRef).nativeElement;
  private opener: HTMLElement | null = null;

  ngAfterViewInit() {
    const active = document.activeElement;
    this.opener = active instanceof HTMLElement ? active : null;
    this.dialog.showModal();
  }

  ngOnDestroy() {
    this.dialog.close();
    const opener = this.opener;
    queueMicrotask(() => {
      if (document.activeElement !== document.body) return;
      if (opener?.isConnected && !opener.matches(':disabled')) opener.focus();
      if (document.activeElement === document.body) document.getElementById('content')?.focus();
    });
  }
}
