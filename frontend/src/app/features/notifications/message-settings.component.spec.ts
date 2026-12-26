import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MessageSettingsComponent } from './message-settings.component';

describe('MessageSettingsComponent', () => {
  it('saves every change at once', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(MessageSettingsComponent);
    fixture.detectChanges();
    const url = '/api/v1/users/me/message-settings';
    http.expectOne(url).flush({ orderEmails: true, language: 'th' });
    await fixture.whenStable();
    const element: HTMLElement = fixture.nativeElement;
    const emails = element.querySelector('input')!;
    expect(emails.checked).toBe(true);
    emails.click();
    http.expectOne('/api/v1/auth/csrf').flush({});
    await new Promise((resolve) => setTimeout(resolve));
    const saved = http.expectOne({ method: 'PUT', url });
    expect(saved.request.body).toEqual({ orderEmails: false, language: 'th' });
    saved.flush(null);
    await new Promise((resolve) => setTimeout(resolve));
    await fixture.whenStable();
    expect(element.textContent).toContain('บันทึกแล้ว');
    expect(element.querySelector('select')!.disabled).toBe(true);
  });
});
