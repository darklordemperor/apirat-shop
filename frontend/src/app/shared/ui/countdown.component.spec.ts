import { TestBed } from '@angular/core/testing';
import { CountdownComponent } from './countdown.component';

describe('CountdownComponent', () => {
  beforeEach(() => {
    vi.useFakeTimers({ now: new Date('2026-12-23T00:00:00Z') });
  });
  afterEach(() => {
    vi.useRealTimers();
  });

  it('counts down and says once that the time is over', () => {
    const fixture = TestBed.createComponent(CountdownComponent);
    let finished = 0;
    fixture.componentInstance.finished.subscribe(() => finished++);
    const show = (until: string) => {
      fixture.componentRef.setInput('until', until);
      fixture.detectChanges();
      return fixture.nativeElement.textContent;
    };
    expect(show('2026-12-25T01:02:03Z')).toBe('2 วัน 01:02:03');
    expect(show('2026-12-23T00:00:02Z')).toBe('00:00:02');
    vi.advanceTimersByTime(1000);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toBe('00:00:01');
    expect(finished).toBe(0);
    vi.advanceTimersByTime(5000);
    fixture.detectChanges();
    expect(fixture.nativeElement.textContent).toBe('00:00:00');
    expect(finished).toBe(1);
  });
});
