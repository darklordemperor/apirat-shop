import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideRouter } from '@angular/router';
import { SubscriptionOffer, SubscriptionOverview } from '../../core/api/api.models';
import { MembershipPageComponent } from './membership.page';

const PLANS: SubscriptionOverview['plans'] = [
  { tier: 'BRONZE', monthlyPrice: 59, annualPrice: 590, monthlyCouponQuota: 2 },
  { tier: 'GOLD', monthlyPrice: 249, annualPrice: 2490, monthlyCouponQuota: 8 },
];
const UPGRADE: SubscriptionOffer = {
  kind: 'UPGRADE',
  tier: 'GOLD',
  period: 'MONTHLY',
  amount: 95,
  fullPrice: 249,
  startsAt: '2027-01-16T00:00:00Z',
  endsAt: '2027-02-01T00:00:00Z',
};
const BRONZE: SubscriptionOverview = {
  current: {
    tier: 'BRONZE',
    period: 'MONTHLY',
    startsAt: '2027-01-01T00:00:00Z',
    endsAt: '2027-02-01T00:00:00Z',
  },
  next: null,
  pendingPurchase: null,
  renewal: {
    active: false,
    tier: 'BRONZE',
    period: 'MONTHLY',
    amount: 59,
    chargesAt: '2027-01-29T00:00:00Z',
    failed: false,
  },
  plans: PLANS,
  offers: [UPGRADE],
};
const PENDING: SubscriptionOverview = {
  ...BRONZE,
  pendingPurchase: {
    id: 'p1',
    kind: 'UPGRADE',
    tier: 'GOLD',
    period: 'MONTHLY',
    amount: 95,
    expiresAt: '2027-01-16T00:15:00Z',
  },
};

describe('MembershipPageComponent', () => {
  let fixture: ComponentFixture<MembershipPageComponent>;
  let http: HttpTestingController;

  const text = (): string => fixture.nativeElement.textContent.replace(/\s+/g, ' ');

  async function answerOverview(overview: SubscriptionOverview): Promise<void> {
    fixture.detectChanges();
    http.expectOne('/api/v1/subscriptions/me').flush(overview);
    await new Promise((resolve) => setTimeout(resolve));
    fixture.detectChanges();
    http.match('/api/v1/wallet').forEach((request) => request.flush({ balance: 0 }));
    await fixture.whenStable();
  }

  async function pay(outcome: 'SUCCESS' | 'FAILURE' | 'TIMEOUT', status: string): Promise<void> {
    const paying = fixture.componentInstance.pay('p1', outcome);
    http.expectOne('/api/v1/auth/csrf').flush({});
    const request = http.expectOne('/api/v1/payments/p1/charge');
    expect(request.request.body).toEqual({ outcome });
    request.flush({ checkoutId: 'p1', amount: 95, status });
    await paying;
    await fixture.whenStable();
  }

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting(), provideRouter([])],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(MembershipPageComponent);
    fixture.detectChanges();
    http.expectOne('/api/v1/coupons/quota').flush({
      tier: 'BRONZE',
      monthlyQuota: 2,
      used: 1,
      periodEnd: '2027-02-01T00:00:00Z',
    });
    await answerOverview(BRONZE);
  });

  afterEach(() => fixture.destroy());

  it('shows the quota and only the offers of each plan', () => {
    expect(text()).toContain('ใช้คูปองสมาชิกแล้ว 1 / 2 ครั้ง');
    expect(fixture.nativeElement.querySelectorAll('[data-testid=plan-GOLD] button')).toHaveLength(
      1,
    );
    expect(fixture.nativeElement.querySelector('[data-testid=plan-BRONZE] button')).toBeNull();
    expect(text()).toContain('อัปเกรดทันที จ่ายส่วนต่าง ฿95.00');
  });

  it('says what a renewal costs before it is switched on, and when money is missing', async () => {
    const press = (label: string): void =>
      [...fixture.nativeElement.querySelectorAll('app-membership-renewal button')]
        .find((button: HTMLElement) => button.textContent?.includes(label))
        .click();
    expect(text()).toContain('จะหัก ฿59.00 จากกระเป๋าเงินราววันที่ 29 ม.ค. 2570');
    press('เปิดการต่ออายุ');
    http.expectOne('/api/v1/auth/csrf').flush({});
    const on = http.expectOne('/api/v1/subscriptions/renewal');
    expect(on.request.body).toEqual({ active: true });
    on.flush(null);
    await new Promise((resolve) => setTimeout(resolve));
    await answerOverview({
      ...BRONZE,
      renewal: { ...BRONZE.renewal!, active: true, failed: true },
    });
    expect(text()).toContain('เปิดอยู่ จะหัก ฿59.00');
    expect(text()).toContain('เงินในกระเป๋าไม่พอ');

    press('ปิดการต่ออายุ');
    http.expectOne('/api/v1/auth/csrf').flush({});
    expect(http.expectOne('/api/v1/subscriptions/renewal').request.body).toEqual({ active: false });
  });

  it('pays the chosen plan and waits until the membership has changed', async () => {
    const choosing = fixture.componentInstance.choose(UPGRADE);
    http.expectOne('/api/v1/auth/csrf').flush({});
    const request = http.expectOne('/api/v1/subscriptions/purchases');
    expect(request.request.body).toEqual({ tier: 'GOLD', period: 'MONTHLY' });
    request.flush(PENDING.pendingPurchase);
    await choosing;
    await answerOverview(PENDING);
    expect(text()).toContain('รอชำระเงิน ฿95.00 · Gold รายเดือน');

    await pay('TIMEOUT', 'PROCESSING');
    expect(text()).toContain('ผู้ให้บริการไม่ตอบกลับ');

    await pay('SUCCESS', 'SUCCEEDED');
    expect(text()).toContain('กำลังยืนยันการชำระเงิน');
    await new Promise((resolve) => setTimeout(resolve, 1100));
    fixture.detectChanges();
    http.expectOne('/api/v1/subscriptions/me').flush({
      ...BRONZE,
      current: { ...BRONZE.current!, tier: 'GOLD' },
      offers: [],
    });
    await new Promise((resolve) => setTimeout(resolve));
    fixture.detectChanges();
    http.expectOne('/api/v1/coupons/quota').flush(null, { status: 204, statusText: 'No Content' });
    await fixture.whenStable();
    expect(text()).toContain('Gold · รายเดือน');
    expect(text()).toContain('อัปเดตสมาชิกแล้ว');
    expect(text()).not.toContain('ใช้คูปองสมาชิกแล้ว');
  });
});
