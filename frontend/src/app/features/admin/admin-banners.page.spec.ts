import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { By } from '@angular/platform-browser';
import { provideRouter } from '@angular/router';
import { AdminBannersPageComponent } from './admin-banners.page';
import { BannerFormComponent } from './banner-form.component';

const BANNERS = '/api/v1/admin/banners';

describe('AdminBannersPageComponent', () => {
  it('says which banners customers see, and changes one', async () => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(AdminBannersPageComponent);
    const element: HTMLElement = fixture.nativeElement;
    fixture.detectChanges();
    const banner = {
      id: 'b1',
      title: 'Sale',
      link: '/',
      imageUrl: '/b1',
      startsAt: '2020-01-01T00:00:00Z',
      endsAt: null,
    };
    http
      .expectOne(BANNERS)
      .flush([
        banner,
        { ...banner, id: 'b2', startsAt: '2099-01-01T00:00:00Z' },
        { ...banner, id: 'b3', endsAt: '2020-01-02T00:00:00Z' },
        { ...banner, id: 'b4', imageUrl: null },
      ]);
    await fixture.whenStable();
    const states = [...element.querySelectorAll('[data-testid="banner"] p:first-child')].map(
      (line) => line.textContent?.split('·')[1].trim(),
    );
    expect(states).toEqual(['กำลังแสดง', 'รอเวลาแสดง', 'สิ้นสุดแล้ว', 'ยังไม่มีรูป จึงยังไม่แสดง']);

    fixture.componentInstance.editing.set('b1');
    await fixture.whenStable();
    const form: BannerFormComponent = fixture.debugElement.query(
      By.directive(BannerFormComponent),
    ).componentInstance;
    for (const link of ['https://example.com/', '//example.com', '/%']) {
      await form.save('Sale', link, '2027-01-01T10:00', '');
      await fixture.whenStable();
      expect(element.querySelector('[role="alert"]')?.textContent).toContain('ลิงก์ในเว็บนี้');
    }
    await form.save('Sale', '/', '2027-01-01T10:00', '2027-01-01T10:00');
    http.expectNone('/api/v1/auth/csrf');

    const saving = form.save(
      ' New ',
      `${document.baseURI}?category=pets`,
      '2027-01-01T10:00',
      '2027-01-02T10:00',
    );
    http.expectOne('/api/v1/auth/csrf').flush({});
    const request = http.expectOne({ method: 'PUT', url: `${BANNERS}/b1` });
    expect(request.request.body).toEqual({
      title: 'New',
      link: '/?category=pets',
      startsAt: new Date('2027-01-01T10:00').toISOString(),
      endsAt: new Date('2027-01-02T10:00').toISOString(),
    });
    request.flush({ ...banner, title: 'New' });
    await saving;
    fixture.detectChanges();
    http.expectOne(BANNERS).flush([{ ...banner, title: 'New' }]);
    await fixture.whenStable();
    expect(element.querySelector('app-banner-form')).toBeNull();
    expect(element.textContent).toContain('New');
  });
});
