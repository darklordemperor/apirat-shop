import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { AuthStore } from '../../core/auth/auth.store';
import { ReportContentComponent } from './report-content.component';

describe('ReportContentComponent', () => {
  const login = vi.fn();

  function show(signedIn: boolean, admin = false) {
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        {
          provide: AuthStore,
          useValue: {
            isAdmin: signal(admin),
            isAuthenticated: signal(signedIn),
            ensureLoaded: () => Promise.resolve(),
            loginWithKeycloak: login,
          },
        },
      ],
    });
    const fixture = TestBed.createComponent(ReportContentComponent);
    fixture.componentRef.setInput('productId', 'p1');
    fixture.componentRef.setInput('reviewId', 'r1');
    fixture.detectChanges();
    return fixture;
  }

  it('sends what is wrong with a review', async () => {
    const fixture = show(true);
    const element: HTMLElement = fixture.nativeElement;
    element.querySelector('button')!.click();
    await fixture.whenStable();
    element.querySelector('select')!.value = 'OFFENSIVE';
    element.querySelector('textarea')!.value = ' Rude ';
    element.querySelector('form')!.dispatchEvent(new Event('submit'));
    const http = TestBed.inject(HttpTestingController);
    http.expectOne('/api/v1/auth/csrf').flush({});
    const request = http.expectOne('/api/v1/products/p1/reports');
    expect(request.request.body).toEqual({
      reviewId: 'r1',
      questionId: null,
      category: 'OFFENSIVE',
      text: 'Rude',
    });
    request.flush(null);
    await vi.waitFor(async () => {
      await fixture.whenStable();
      expect(element.querySelector('[role=status]')).not.toBeNull();
    });
  });

  it('asks visitors to sign in, and is not there for admins', async () => {
    const fixture = show(false);
    fixture.nativeElement.querySelector('button').click();
    await fixture.whenStable();
    expect(login).toHaveBeenCalled();
    TestBed.resetTestingModule();
    expect(show(true, true).nativeElement.querySelector('button')).toBeNull();
  });
});
