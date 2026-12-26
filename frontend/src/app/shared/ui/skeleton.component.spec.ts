import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Type } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { of } from 'rxjs';
import { AddressesPageComponent } from '../../features/account/addresses.page';
import { SecurityPageComponent } from '../../features/account/security.page';
import { AdminActionsPageComponent } from '../../features/admin/admin-actions.page';
import { AdminApplicationsPageComponent } from '../../features/admin/admin-applications.page';
import { AdminBooksPageComponent } from '../../features/admin/admin-books.page';
import { AdminCategoriesPageComponent } from '../../features/admin/admin-categories.page';
import { AdminDeadLettersPageComponent } from '../../features/admin/admin-dead-letters.page';
import { AdminMallPageComponent } from '../../features/admin/admin-mall.page';
import { AdminOrdersPageComponent } from '../../features/admin/admin-orders.page';
import { AdminProductsPageComponent } from '../../features/admin/admin-products.page';
import { AdminReturnsPageComponent } from '../../features/admin/admin-returns.page';
import { AdminUsersPageComponent } from '../../features/admin/admin-users.page';
import { ChatThreadComponent } from '../../features/chat/chat-thread.component';
import { OrderItemReviewComponent } from '../../features/checkout/order-item-review.component';
import { ReceiptPageComponent } from '../../features/checkout/receipt.page';
import { TaxInvoicePageComponent } from '../../features/checkout/tax-invoice.page';
import { BundleProductsComponent } from '../../features/coupons/bundle-products.component';
import { CouponsPageComponent } from '../../features/coupons/coupons.page';
import { MembershipPageComponent } from '../../features/membership/membership.page';
import { MessageSettingsComponent } from '../../features/notifications/message-settings.component';
import { PushSettingsComponent } from '../../features/notifications/push-settings.component';
import { ApplySellerPageComponent } from '../../features/seller/apply-seller.page';
import { MallApplicationComponent } from '../../features/seller/mall-application.component';
import { ProductEditorPageComponent } from '../../features/seller/product-editor.page';
import { SellerEarningsPageComponent } from '../../features/seller/seller-earnings.page';
import { SellerReviewsPageComponent } from '../../features/seller/seller-reviews.page';
import { ShippingSettingsPageComponent } from '../../features/seller/shipping-settings.page';
import { ShopSettingsPageComponent } from '../../features/seller/shop-settings.page';
import { ShopStaffPageComponent } from '../../features/seller/shop-staff.page';
import { StaffInvitationsPageComponent } from '../../features/seller/staff-invitations.page';
import { ProductQuestionsComponent } from '../../features/storefront/product-questions.component';
import { ProductReviewsComponent } from '../../features/storefront/product-reviews.component';
import { WalletPanelComponent } from '../../features/wallet/wallet-panel.component';
import { SkeletonComponent, SkeletonShape } from './skeleton.component';

const COMPONENTS: readonly [Type<unknown>, Record<string, unknown>?][] = [
  [AddressesPageComponent],
  [SecurityPageComponent],
  [AdminActionsPageComponent],
  [AdminApplicationsPageComponent],
  [AdminBooksPageComponent],
  [AdminCategoriesPageComponent],
  [AdminDeadLettersPageComponent],
  [AdminMallPageComponent],
  [AdminOrdersPageComponent],
  [AdminProductsPageComponent],
  [AdminReturnsPageComponent],
  [AdminUsersPageComponent],
  [ChatThreadComponent],
  [OrderItemReviewComponent, { item: { productName: 'Mug', productSlug: 'mug', imageUrl: null } }],
  [ReceiptPageComponent],
  [TaxInvoicePageComponent],
  [BundleProductsComponent, { shopId: 'shop-1', max: 5, picked: [] }],
  [CouponsPageComponent],
  [MembershipPageComponent],
  [MessageSettingsComponent],
  [PushSettingsComponent],
  [ApplySellerPageComponent],
  [MallApplicationComponent],
  [ProductEditorPageComponent],
  [SellerEarningsPageComponent],
  [SellerReviewsPageComponent],
  [ShippingSettingsPageComponent],
  [ShopSettingsPageComponent],
  [ShopStaffPageComponent],
  [StaffInvitationsPageComponent],
  [ProductQuestionsComponent, { productId: 'mug' }],
  [ProductReviewsComponent, { productId: 'mug' }],
  [
    WalletPanelComponent,
    { url: '/api/v1/wallet', transferPath: 'top-ups', balanceLabel: '', action: '' },
  ],
];

describe('SkeletonComponent', () => {
  it.each<[SkeletonShape, number]>([
    ['form', 2 * 3 + 1],
    ['messages', 3],
    ['lines', 3],
  ])('draws %s for the eyes and says it once for screen readers', (shape, parts) => {
    const fixture = TestBed.createComponent(SkeletonComponent);
    fixture.componentRef.setInput('shape', shape);
    fixture.detectChanges();
    const root: HTMLElement = fixture.nativeElement;
    expect(root.getAttribute('role')).toBe('status');
    expect(root.querySelectorAll('[aria-hidden=true] .skeleton')).toHaveLength(parts);
    expect(root.textContent.trim()).toBe('กำลังโหลด…');
  });

  it.each(COMPONENTS.map(([type, inputs]) => ({ name: type.name, type, inputs })))(
    'keeps the place in $name until there is an answer, also a bad one',
    async ({ type, inputs }) => {
      const params = convertToParamMap({ id: 'id-1' });
      const none = convertToParamMap({});
      TestBed.configureTestingModule({
        providers: [
          provideRouter([]),
          provideHttpClient(),
          provideHttpClientTesting(),
          {
            provide: ActivatedRoute,
            useValue: {
              snapshot: { paramMap: params, queryParamMap: none, data: { issuer: 'seller' } },
              paramMap: of(params),
              queryParamMap: of(none),
            },
          },
        ],
      });
      const fixture = TestBed.createComponent(type);
      Object.entries(inputs ?? {}).forEach(([name, value]) =>
        fixture.componentRef.setInput(name, value),
      );
      fixture.detectChanges();
      const skeletons = () => fixture.nativeElement.querySelectorAll('app-skeleton').length;
      expect(skeletons()).toBeGreaterThan(0);

      const http = TestBed.inject(HttpTestingController);
      for (let round = 0; round < 3; round++) {
        http
          .match(() => true)
          .filter((request) => !request.cancelled)
          .forEach((request) => request.flush(null, { status: 500, statusText: 'Broken' }));
        await new Promise((done) => setTimeout(done));
        fixture.detectChanges();
      }
      expect(skeletons()).toBe(0);
    },
  );
});
