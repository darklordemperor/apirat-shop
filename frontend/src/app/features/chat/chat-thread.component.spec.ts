import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { RouterTestingHarness } from '@angular/router/testing';
import { ChatThreadComponent } from './chat-thread.component';

const CHAT = '/api/v1/conversations/shop-1';
const message = (id: number, fromShop: boolean, text: string) => ({
  id,
  fromShop,
  text,
  productName: null,
  productSlug: null,
  pictureId: null as string | null,
  sentAt: '2026-12-23T03:00:00Z',
});

describe('ChatThreadComponent', () => {
  let http: HttpTestingController;
  let harness: RouterTestingHarness;

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [
        provideRouter([
          { path: 'messages/:id', component: ChatThreadComponent, data: { side: 'customer' } },
        ]),
        provideHttpClient(),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
    harness = await RouterTestingHarness.create('/messages/shop-1?product=mug');
  });

  const settle = () => new Promise((done) => setTimeout(done));
  const text = () => harness.routeNativeElement!.textContent.replace(/\s+/g, ' ');

  it('shows the messages, tells they are read, and adds the ones that follow', async () => {
    http.expectOne('/api/v1/products/mug').flush({ id: 'mug', name: 'Mug' });
    http.expectOne(`${CHAT}/messages`).flush({
      name: 'Mugs & more',
      open: true,
      otherReadId: 4,
      messages: [message(4, false, 'Hello'), message(5, false, 'Anyone?'), message(6, true, 'Yes')],
    });
    await settle();
    http.expectOne('/api/v1/auth/csrf').flush({});
    const read = http.expectOne(`${CHAT}/read`);
    expect(read.request.body).toEqual({ until: 6 });
    read.flush(null);
    await harness.fixture.whenStable();
    expect(text()).toMatch(/Hello .* · อ่านแล้ว.*Anyone\?/);
    expect(text().match(/อ่านแล้ว/g)).toHaveLength(1);

    const input = harness.routeNativeElement!.querySelector('textarea')!;
    input.value = ' Is it blue? ';
    input.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter', shiftKey: true }));
    http.expectNone('/api/v1/auth/csrf');
    input.dispatchEvent(new KeyboardEvent('keydown', { key: 'Enter' }));
    http.expectOne('/api/v1/auth/csrf').flush({});
    const sent = http.expectOne({ method: 'POST', url: `${CHAT}/messages` });
    expect(sent.request.body).toEqual({ text: 'Is it blue?', productId: 'mug' });
    sent.flush(null);
    await settle();
    http.expectOne(`${CHAT}/messages?after=6`).flush({
      name: 'Mugs & more',
      open: true,
      otherReadId: 6,
      messages: [message(7, false, 'Is it blue?'), { ...message(8, false, ''), pictureId: 'p1' }],
    });
    await settle();
    await harness.fixture.whenStable();
    expect(text()).toContain('Is it blue?');
    expect(harness.routeNativeElement!.querySelector('img')!.getAttribute('src')).toBe(
      `${CHAT}/pictures/p1`,
    );
    expect(input.value).toBe('');
    // The product goes with one message only
    expect(TestBed.inject(Router).url).toBe('/messages/shop-1');
  });

  it('asks the admins to read the chat', async () => {
    http.expectOne('/api/v1/products/mug').flush({ id: 'mug', name: 'Mug' });
    const thread = { name: 'Mugs', open: true, closedByAdmin: false, otherReadId: 0 };
    http
      .expectOne(`${CHAT}/messages`)
      .flush({ ...thread, reported: false, messages: [message(1, true, 'Pay me elsewhere')] });
    await settle();
    http.expectOne('/api/v1/auth/csrf').flush({});
    http.expectOne(`${CHAT}/read`).flush(null);
    await harness.fixture.whenStable();
    const element = harness.routeNativeElement!;
    [...element.querySelectorAll('button')]
      .find((button) => button.textContent.trim() === 'รายงานแชต')!
      .click();
    await harness.fixture.whenStable();
    element.querySelector<HTMLInputElement>('app-reason-form input')!.value = ' Fraud ';
    element.querySelector('app-reason-form form')!.dispatchEvent(new Event('submit'));
    http.expectOne('/api/v1/auth/csrf').flush({});
    const report = http.expectOne(`${CHAT}/report`);
    expect(report.request.body).toEqual({ reason: 'Fraud' });
    report.flush(null);
    await settle();
    http.expectOne(`${CHAT}/messages?after=1`).flush({ ...thread, reported: true, messages: [] });
    await settle();
    await harness.fixture.whenStable();
    expect(text()).toContain('รายงานแล้ว');
    expect(element.querySelector('app-reason-form')).toBeNull();
  });

  it('cannot write to a closed shop', async () => {
    http.expectOne('/api/v1/products/mug').flush({ id: 'mug', name: 'Mug' });
    http
      .expectOne(`${CHAT}/messages`)
      .flush({ name: 'Gone', open: false, otherReadId: 0, messages: [] });
    await settle();
    await harness.fixture.whenStable();
    expect(text()).toContain('ร้านนี้ปิดให้บริการแล้ว');
    expect(harness.routeNativeElement!.querySelector('textarea')).toBeNull();
  });
});
