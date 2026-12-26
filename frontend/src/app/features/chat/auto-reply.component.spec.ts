import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { AutoReplyComponent } from './auto-reply.component';

const URL = '/api/v1/seller/conversations/auto-reply';

describe('AutoReplyComponent', () => {
  it('saves the text with the opening hours, and stops', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(AutoReplyComponent);
    const page = fixture.componentInstance;
    fixture.detectChanges();
    http.expectOne(URL).flush({
      setting: { text: 'Later', openDays: ['SUNDAY'], opensAt: '10:00:00', closesAt: '16:30:00' },
    });
    await fixture.whenStable();
    const times = [...fixture.nativeElement.querySelectorAll('input[type=time]')];
    expect(times.map((input: HTMLInputElement) => input.value)).toEqual(['10:00', '16:30']);

    page.toggle('SUNDAY');
    await page.save('Later', '10:00', '16:30');
    expect(page.error()).toContain('อย่างน้อย 1 วัน');
    http.expectNone('/api/v1/auth/csrf');

    page.toggle('SUNDAY');
    page.toggle('MONDAY');
    const saving = page.save(' Tomorrow ', '18:00', '02:00');
    http.expectOne('/api/v1/auth/csrf').flush({});
    const request = http.expectOne({ method: 'PUT', url: URL });
    expect(request.request.body).toEqual({
      text: 'Tomorrow',
      openDays: ['MONDAY', 'SUNDAY'],
      opensAt: '18:00',
      closesAt: '02:00',
    });
    request.flush(null);
    await saving;
    expect(page.notice()).not.toBe('');

    const stopping = page.stop();
    await Promise.resolve();
    http.match('/api/v1/auth/csrf').forEach((csrf) => csrf.flush({}));
    http.expectOne({ method: 'DELETE', url: URL }).flush(null);
    await stopping;
    await fixture.whenStable();
    expect(page.current().text).toBe('');
  });
});
