import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { signal } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { BrowserApp } from '../../core/browser-app';
import { PushSettingsComponent } from './push-settings.component';

describe('PushSettingsComponent', () => {
  it('shows what the browser allows, and stays off when the user says no', async () => {
    const app = {
      canInstall: signal(true),
      install: vi.fn(),
      pushState: vi.fn().mockResolvedValue('off'),
      turnPushOn: vi.fn(),
    };
    TestBed.configureTestingModule({
      providers: [
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: BrowserApp, useValue: app },
      ],
    });
    const fixture = TestBed.createComponent(PushSettingsComponent);
    fixture.detectChanges();
    TestBed.inject(HttpTestingController)
      .expectOne('/api/v1/users/me/push-subscriptions')
      .flush({ publicKey: 'key', endpoints: ['https://push/1'] });
    await fixture.whenStable();
    expect(app.pushState).toHaveBeenCalledWith(['https://push/1']);
    const page: HTMLElement = fixture.nativeElement;
    const box = () => page.querySelector('input')!;
    const click = async () => {
      box().click();
      await vi.waitFor(() => expect(fixture.componentInstance.busy()).toBe(false));
      await fixture.whenStable();
    };

    app.turnPushOn.mockResolvedValue(false);
    await click();
    expect(app.turnPushOn).toHaveBeenCalledWith('key');
    expect(box().checked).toBe(false);

    app.turnPushOn.mockRejectedValue(new DOMException('no push service'));
    await click();
    expect(box().checked).toBe(false);
    expect(page.querySelector('[role=alert]')!.textContent).toContain('ไม่สำเร็จ');

    app.turnPushOn.mockResolvedValue(true);
    await click();
    expect(box().checked).toBe(true);
    expect(page.querySelector('[role=alert]')).toBeNull();

    app.pushState.mockResolvedValue('blocked');
    await click();
    expect(page.querySelector('input')).toBeNull();
    expect(page.textContent).toContain('บล็อก');
    page.querySelector('button')!.click();
    expect(app.install).toHaveBeenCalledOnce();
  });
});
