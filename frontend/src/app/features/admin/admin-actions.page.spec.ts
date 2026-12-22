import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { AdminActionsPageComponent } from './admin-actions.page';

describe('AdminActionsPageComponent', () => {
  it('shows who did what and why, and switches to the other history on its first page', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(AdminActionsPageComponent);
    fixture.detectChanges();
    http
      .expectOne((request) => request.url === '/api/v1/admin/actions/user-service')
      .flush({
        items: [
          {
            id: 'a1',
            adminName: 'admin1',
            action: 'USER_BLOCKED',
            targetName: 'somchai',
            reason: 'Sold fakes',
            at: '2026-12-22T00:00:00Z',
          },
        ],
        page: 0,
        size: 20,
        totalItems: 21,
        totalPages: 2,
      });
    await fixture.whenStable();
    const text = fixture.nativeElement.textContent;
    for (const part of ['ระงับผู้ใช้', 'somchai', 'Sold fakes', 'admin1', '1 / 2']) {
      expect(text).toContain(part);
    }

    fixture.componentInstance.page.set(1);
    fixture.componentInstance.show('catalog-service');
    fixture.detectChanges();
    const other = http.expectOne((r) => r.url === '/api/v1/admin/actions/catalog-service');
    expect(other.request.params.get('page')).toBe('0');
  });
});
