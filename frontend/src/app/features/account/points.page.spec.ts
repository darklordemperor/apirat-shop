import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { PointsPageComponent } from './points.page';

describe('PointsPageComponent', () => {
  it('shows the balance, what expires first, and where points went', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const fixture = TestBed.createComponent(PointsPageComponent);
    fixture.detectChanges();
    TestBed.inject(HttpTestingController)
      .expectOne('/api/v1/points')
      .flush({
        balance: 1250,
        expiring: { points: 50, at: '2027-12-01T05:00:00Z' },
        entries: [
          {
            kind: 'USED',
            points: -75,
            orderId: null,
            at: '2026-12-24T05:00:00Z',
            expiresAt: null,
          },
          {
            kind: 'EARNED',
            points: 1325,
            orderId: 'a1b2c3d4-0000-4000-8000-000000000000',
            at: '2026-12-23T05:00:00Z',
            expiresAt: '2027-12-23T05:00:00Z',
          },
        ],
      });
    await fixture.whenStable();
    const root: HTMLElement = fixture.nativeElement;
    expect(root.querySelector('[data-testid=points-balance]')!.textContent).toContain('1,250 แต้ม');
    expect(root.textContent).toContain('50 แต้มจะหมดอายุหลัง');
    const entries = [...root.querySelectorAll('[data-testid=points-entry]')].map(
      (entry) => entry.textContent,
    );
    expect(entries[0]).toContain('−75');
    expect(entries[1]).toContain('A1B2C3D4');
    expect(entries[1]).toContain('+1,325');
  });
});
