import { ChangeDetectionStrategy, Component, computed, inject, OnInit } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { NavigationEnd, Router, RouterLink, RouterLinkActive, RouterOutlet } from '@angular/router';
import { filter, map, startWith } from 'rxjs';
import { AuthStore } from './core/auth/auth.store';
import { ShopButtonComponent } from './shared/ui/shop-button.component';

@Component({
  selector: 'app-root',
  imports: [RouterOutlet, RouterLink, RouterLinkActive, ShopButtonComponent],
  templateUrl: './app.html',
  changeDetection: ChangeDetectionStrategy.OnPush,
})
export class App implements OnInit {
  readonly auth = inject(AuthStore);
  private readonly router = inject(Router);

  private readonly currentUrl = toSignal(
    this.router.events.pipe(
      filter((event): event is NavigationEnd => event instanceof NavigationEnd),
      map((event) => event.urlAfterRedirects),
      startWith(this.router.url),
    ),
    { initialValue: '/' },
  );

  // Desktop uses top header for customers, sidebar for seller and admin per Handoff spec
  readonly isWorkspaceSidebarMode = computed(() => {
    const url = this.currentUrl();
    return url.startsWith('/seller') || url.startsWith('/admin');
  });

  readonly workspaceTitle = computed(() =>
    this.currentUrl().startsWith('/admin') ? 'Admin Console' : 'Seller Center',
  );

  ngOnInit(): void {
    void this.auth.ensureLoaded();
  }
}
