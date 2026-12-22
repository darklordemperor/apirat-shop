import { ChangeDetectionStrategy, Component, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { ActivatedRoute, RouterLink } from '@angular/router';
import { map } from 'rxjs';
import { ShopButtonComponent } from '../../shared/ui/shop-button.component';

@Component({
  selector: 'app-product-detail-page',
  imports: [RouterLink, ShopButtonComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <div class="mx-auto max-w-3xl rounded-2xl border border-border-subtle bg-surface-card p-6">
      <a routerLink="/" class="text-xs font-medium text-brand-violet hover:underline">
        ← กลับหน้าร้าน
      </a>
      <h1 class="mt-3 text-xl font-bold text-ink-primary">Product SSR Route: {{ slug() }}</h1>
      <p class="mt-2 text-sm text-ink-muted">
        หน้านี้เรนเดอร์แบบ Server-Side Rendering (SSR) สำหรับ Public Product Pages และจะเชื่อมต่อข้อมูลจริงจาก
        catalog-service และ inventory-service ใน Phase 2–3
      </p>
      <div class="mt-6">
        <app-shop-button variant="primary">เพิ่มลงตะกร้า (Phase 3)</app-shop-button>
      </div>
    </div>
  `,
})
export class ProductDetailPageComponent {
  private readonly route = inject(ActivatedRoute);
  readonly slug = toSignal(this.route.paramMap.pipe(map((params) => params.get('slug') ?? '')), {
    initialValue: '',
  });
}
