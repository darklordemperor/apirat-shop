import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { ActivatedRoute, convertToParamMap, provideRouter } from '@angular/router';
import { vi } from 'vitest';
import { OrderReviewPageComponent } from './order-review.page';

const item = (variantId: string, productSlug: string, quantity = 1) => ({
  variantId,
  productSlug,
  productName: `Name ${productSlug}`,
  quantity,
  imageUrl: null,
});

describe('OrderReviewPageComponent', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<OrderReviewPageComponent>;

  const open = async (order: object): Promise<HTMLElement> => {
    fixture = TestBed.createComponent(OrderReviewPageComponent);
    fixture.detectChanges();
    http
      .expectOne('/api/v1/orders/o1')
      .flush({ order: { returnRequest: null, refundStatus: null, ...order } });
    // Not whenStable: the requests for the products are still open
    await new Promise((resolve) => setTimeout(resolve));
    fixture.detectChanges();
    return fixture.nativeElement;
  };

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        provideRouter([]),
        {
          provide: ActivatedRoute,
          useValue: { snapshot: { paramMap: convertToParamMap({ id: 'o1' }) } },
        },
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  it('has one form for each product that the customer kept', async () => {
    const page = await open({
      status: 'COMPLETED',
      refundStatus: 'SUCCEEDED',
      returnRequest: { items: [{ variantId: 'v3', quantity: 1 }] },
      items: [item('v1', 'mug'), item('v2', 'mug'), item('v3', 'lamp'), item('v4', 'old')],
    });
    http.expectNone('/api/v1/products/lamp');
    http.expectOne('/api/v1/products/mug').flush({ id: 'p1' });
    http.expectOne('/api/v1/products/old').flush({}, { status: 404, statusText: 'x' });
    const own = await vi.waitFor(() => {
      fixture.detectChanges();
      return http.expectOne('/api/v1/products/p1/reviews/mine');
    });
    own.flush({ allowed: true, review: null, helpfulIds: [] });
    await fixture.whenStable();
    const [mug, old, ...others] = page.querySelectorAll('[data-testid="item-review"]');
    expect(others).toHaveLength(0);
    expect(mug.querySelector('form')).not.toBeNull();
    expect(mug.querySelector('a[href="/products/mug"]')).not.toBeNull();
    expect(old.querySelector('form')).toBeNull();
    expect(old.textContent).toContain('ไม่ได้ขายแล้ว');
  });

  it('waits until the catalog knows that the order is completed', async () => {
    const page = await open({ status: 'COMPLETED', items: [item('v1', 'mug')] });
    http.expectOne('/api/v1/products/mug').flush({ id: 'p1' });
    const answer = async (allowed: boolean): Promise<void> => {
      const own = await vi.waitFor(
        () => {
          fixture.detectChanges();
          return http.expectOne('/api/v1/products/p1/reviews/mine');
        },
        { timeout: 3000 },
      );
      own.flush({ allowed, review: null, helpfulIds: [] });
      await new Promise((resolve) => setTimeout(resolve));
      fixture.detectChanges();
    };
    await answer(false);
    expect(page.querySelector('form')).toBeNull();
    expect(page.textContent).toContain('กำลังเตรียมแบบรีวิว');
    await answer(true);
    expect(page.querySelector('form')).not.toBeNull();
  });

  it('has no form before the order arrived', async () => {
    const page = await open({ status: 'SHIPPED', items: [item('v1', 'mug')] });
    http.expectNone('/api/v1/products/mug');
    expect(page.querySelector('form')).toBeNull();
    expect(page.textContent).toContain('รีวิวได้หลังจากยืนยันรับสินค้าแล้ว');
  });
});
