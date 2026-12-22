import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { MallApplicationComponent } from './mall-application.component';

const URL = '/api/v1/seller/shop/mall-application';

describe('MallApplicationComponent', () => {
  let fixture: ComponentFixture<MallApplicationComponent>;
  let http: HttpTestingController;

  const element = (): HTMLElement => fixture.nativeElement;

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
    fixture = TestBed.createComponent(MallApplicationComponent);
    fixture.detectChanges();
  });

  it('applies once and then waits for the decision', async () => {
    http.expectOne(URL).flush(null, { status: 204, statusText: 'No Content' });
    await fixture.whenStable();
    expect(element().querySelector('form')).not.toBeNull();

    const applying = fixture.componentInstance.apply('Official');
    http.expectOne('/api/v1/auth/csrf').flush({});
    const request = http.expectOne({ method: 'POST', url: URL });
    expect(request.request.body).toEqual({ statement: 'Official' });
    request.flush({ id: 'a1', statement: 'Official', status: 'PENDING', decisionReason: null });
    await applying;
    await fixture.whenStable();
    expect(element().textContent).toContain('รอผู้ดูแลระบบตรวจสอบ');
    expect(element().querySelector('form')).toBeNull();
  });

  it('shows why the shop was removed and lets it apply again', async () => {
    http
      .expectOne(URL)
      .flush({ id: 'a1', statement: 'x', status: 'REVOKED', decisionReason: 'ของปลอม' });
    await fixture.whenStable();
    expect(element().textContent).toContain('ของปลอม');
    expect(element().querySelector('form')).not.toBeNull();
  });
});
