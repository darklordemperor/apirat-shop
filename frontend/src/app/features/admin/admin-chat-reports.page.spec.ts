import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { AdminChatReportsPageComponent } from './admin-chat-reports.page';

const REPORT = {
  id: 'r1',
  shopName: 'Mugs',
  customerName: 'somchai',
  byShop: false,
  reason: 'Fraud',
  createdAt: '2026-12-23T03:00:00Z',
};
const LIST = '/api/v1/admin/chat-reports?page=0';
const page = (items: unknown[]) => ({
  items,
  page: 0,
  size: 20,
  totalItems: items.length,
  totalPages: 1,
});

describe('AdminChatReportsPageComponent', () => {
  it('shows a reported chat and closes it', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(AdminChatReportsPageComponent);
    fixture.detectChanges();
    http.expectOne(LIST).flush(page([REPORT]));
    await fixture.whenStable();
    const element: HTMLElement = fixture.nativeElement;
    const press = (label: string) =>
      [...element.querySelectorAll('button')]
        .find((button) => button.textContent.trim() === label)!
        .click();
    expect(element.textContent).toContain('ลูกค้าเป็นผู้รายงาน');

    press('อ่านแชต');
    http.expectOne('/api/v1/admin/chat-reports/r1/messages').flush([
      {
        id: 3,
        fromShop: true,
        text: 'Pay me elsewhere',
        productName: null,
        productSlug: null,
        pictureId: 'p1',
        sentAt: '2026-12-23T02:00:00Z',
      },
    ]);
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
    expect(element.textContent).toContain('Pay me elsewhere');
    expect(element.querySelector('img')!.getAttribute('src')).toBe(
      '/api/v1/admin/chat-reports/r1/pictures/p1',
    );

    press('ปิดแชตนี้');
    await fixture.whenStable();
    element.querySelector('input')!.value = 'It is fraud';
    element.querySelector('form')!.dispatchEvent(new Event('submit'));
    http.expectOne('/api/v1/auth/csrf').flush({});
    await new Promise((resolve) => setTimeout(resolve));
    const decision = http.expectOne('/api/v1/admin/chat-reports/r1/decision');
    expect(decision.request.body).toEqual({ closeChat: true, reason: 'It is fraud' });
    decision.flush(null);
    await new Promise((resolve) => setTimeout(resolve));
    fixture.detectChanges();
    http.expectOne(LIST).flush(page([]));
    await fixture.whenStable();
    expect(element.textContent).toContain('ไม่มีแชตที่ถูกรายงาน');
  });
});
