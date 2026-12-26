import { HttpErrorResponse } from '@angular/common/http';
import { Component, ErrorHandler, PLATFORM_ID, REQUEST_CONTEXT } from '@angular/core';
import { TestBed } from '@angular/core/testing';
import { provideRouter, Router } from '@angular/router';
import { vi } from 'vitest';
import { BrowserReports, ReportingErrorHandler } from './browser-reports';

@Component({ template: '' })
class EmptyComponent {}

describe('BrowserReports', () => {
  const fetchMock = vi.fn().mockImplementation(async () => new Response());
  const sent = () => fetchMock.mock.calls.map(([, options]) => JSON.parse(options.body));

  beforeEach(() => {
    vi.useFakeTimers();
    fetchMock.mockClear();
    document.cookie = 'XSRF-TOKEN=; max-age=0';
    vi.stubGlobal('fetch', fetchMock);
    vi.spyOn(console, 'error').mockImplementation(() => undefined);
    TestBed.configureTestingModule({
      providers: [
        provideRouter([{ path: 'products/:slug', component: EmptyComponent }]),
        { provide: ErrorHandler, useClass: ReportingErrorHandler },
      ],
    });
  });

  afterEach(() => {
    vi.useRealTimers();
    vi.unstubAllGlobals();
    vi.restoreAllMocks();
  });

  it('sends each error once, with the route instead of the address', async () => {
    document.cookie = 'XSRF-TOKEN=abc';
    await TestBed.inject(Router).navigateByUrl('/products/red-shoes?q=secret');
    const handler = TestBed.inject(ErrorHandler);
    handler.handleError(new Error('Cannot load /x.js?q=secret'));
    handler.handleError(new Error('Cannot load /x.js?q=secret'));
    handler.handleError('only a text');
    // Known to the shop already
    handler.handleError(new HttpErrorResponse({ status: 500 }));
    expect(fetchMock).not.toHaveBeenCalled();
    vi.advanceTimersByTime(2_000);

    const [report] = sent();
    expect(fetchMock).toHaveBeenCalledTimes(1);
    expect(fetchMock.mock.calls[0][1].headers['X-XSRF-TOKEN']).toBe('abc');
    expect(report.failures.map((failure: { message: string }) => failure.message)).toEqual([
      'Cannot load /x.js',
      'only a text',
    ]);
    expect(report.failures[0].page).toBe('products/:slug');
    expect(JSON.stringify(report)).not.toContain('secret');
  });

  it('names the first page, and asks for the token before it is needed', async () => {
    const reports = TestBed.inject(BrowserReports);
    const started = reports.start();
    expect(fetchMock).toHaveBeenCalledExactlyOnceWith('/api/v1/auth/csrf');
    fetchMock.mockClear();
    await TestBed.inject(Router).navigateByUrl('/products/red-shoes');
    await started;
    reports.addFailure(new Error('late'));
    vi.advanceTimersByTime(2_000);
    expect(sent()[0].page).toBe('products/:slug');
  });

  it('hands errors over to the server that renders the page', async () => {
    const reportFailure = vi.fn();
    TestBed.overrideProvider(PLATFORM_ID, { useValue: 'server' });
    TestBed.overrideProvider(REQUEST_CONTEXT, { useValue: { reportFailure } });
    const handler = TestBed.inject(ErrorHandler);
    handler.handleError(new Error('before the page is known'));
    await TestBed.inject(Router).navigateByUrl('/products/red-shoes');
    handler.handleError(new Error('x is undefined'));
    vi.advanceTimersByTime(2_000);
    expect(reportFailure.mock.calls.map(([failure]) => [failure.page, failure.message])).toEqual([
      ['other', 'before the page is known'],
      ['products/:slug', 'x is undefined'],
    ]);
    expect(fetchMock).not.toHaveBeenCalled();
  });

  it('stops after ten different errors', () => {
    const reports = TestBed.inject(BrowserReports);
    for (let i = 0; i < 30; i++) {
      reports.addFailure(new Error(`error ${i}`));
    }
    vi.advanceTimersByTime(2_000);
    expect(sent()[0].failures).toHaveLength(10);
  });
});
