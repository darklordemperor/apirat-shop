import { ComponentFixture } from '@angular/core/testing';
import { HttpTestingController } from '@angular/common/http/testing';

/** For tests: a cart with one shirt, and what order-service says about it. */
export const CART = {
  shops: [
    {
      shopId: 's1',
      shopName: 'Shop',
      mall: true,
      freeShippingFrom: 150,
      opensOn: null,
      items: [
        {
          variantId: 'v1',
          productSlug: 'shirt',
          productName: 'Shirt',
          optionLabel: '',
          unitPrice: 100,
          regularPrice: 125,
          quantity: 1,
          lineTotal: 100,
          sellable: true,
          available: 5,
          imageUrl: null,
        },
      ],
    },
  ],
};

export function quote(change: object = {}): object {
  return {
    merchandiseTotal: 100,
    shippingTotal: 40,
    productDiscount: 0,
    shippingDiscount: 0,
    pointsDiscount: 0,
    points: { balance: 0, usable: 0, earned: 1 },
    grandTotal: 140,
    shops: [
      {
        shopId: 's1',
        subtotal: 100,
        shippingFee: 40,
        weightGrams: 500,
        carrier: 'THAILAND_POST',
        carriers: [
          { carrier: 'THAILAND_POST', fee: 40 },
          { carrier: 'FLASH_EXPRESS', fee: 60 },
        ],
      },
    ],
    appliedCoupons: [],
    removedCoupons: [],
    bundles: [],
    bundleHints: [],
    cashRefusal: null,
    ...change,
  };
}

/** Every write asks for the CSRF token first. Returns what was asked. */
export async function answerPreview(
  fixture: ComponentFixture<unknown>,
  http: HttpTestingController,
  body: object,
): Promise<unknown> {
  await new Promise((resolve) => setTimeout(resolve));
  http.expectOne('/api/v1/auth/csrf').flush({});
  const request = http.expectOne('/api/v1/checkout/preview');
  request.flush(body);
  await fixture.whenStable();
  return request.request.body;
}

/** jsdom draws no dialogs. */
export function pretendDialogs(): void {
  HTMLDialogElement.prototype.showModal = function (): void {
    this.open = true;
  };
  HTMLDialogElement.prototype.close = function (): void {
    this.open = false;
    this.dispatchEvent(new Event('close'));
  };
}
