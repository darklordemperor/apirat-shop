import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { MallApplication } from '../../core/api/api.models';
import { AdminMallPageComponent } from './admin-mall.page';

const APPLICATION: MallApplication = {
  id: 'a1',
  statement: 'Official',
  status: 'PENDING',
  decisionReason: null,
};

describe('AdminMallPageComponent', () => {
  it('rejects a pending application but revokes an approved one', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const page = TestBed.createComponent(AdminMallPageComponent).componentInstance;

    for (const [status, decision] of [
      ['PENDING', 'reject'],
      ['APPROVED', 'revoke'],
    ] as const) {
      const refusing = page.refuse({ ...APPLICATION, status }, 'Not a brand');
      http.expectOne('/api/v1/auth/csrf').flush({});
      const request = http.expectOne(`/api/v1/admin/mall-applications/a1/${decision}`);
      expect(request.request.body).toEqual({ reason: 'Not a brand' });
      request.flush({});
      await refusing;
      expect(page.error()).toBe('');
    }
  });
});
