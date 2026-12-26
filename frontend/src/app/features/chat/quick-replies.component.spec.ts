import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { TestBed } from '@angular/core/testing';
import { QuickRepliesComponent } from './quick-replies.component';

const URL = '/api/v1/seller/conversations/quick-replies';

describe('QuickRepliesComponent', () => {
  it('hands over the reply that was pressed, and saves an edited list', async () => {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    const http = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(QuickRepliesComponent);
    const chosen: string[] = [];
    fixture.componentInstance.chosen.subscribe((text) => chosen.push(text));
    fixture.detectChanges();
    http.expectOne(URL).flush({ texts: ['Ships today', 'Thank you'] });
    await fixture.whenStable();
    fixture.nativeElement.querySelectorAll('[data-testid=quick-reply]')[1].click();
    expect(chosen).toEqual(['Thank you']);

    const list = fixture.componentInstance;
    list.edit(list.replies.value()!.texts);
    list.remove(0);
    list.add();
    list.change(1, ' Measure lying flat ');
    const saving = list.save();
    http.expectOne('/api/v1/auth/csrf').flush({});
    const request = http.expectOne({ method: 'PUT', url: URL });
    expect(request.request.body).toEqual({ texts: ['Thank you', 'Measure lying flat'] });
    request.flush(null);
    await saving;
    await fixture.whenStable();
    expect(fixture.nativeElement.querySelectorAll('[data-testid=quick-reply]')).toHaveLength(2);
    expect(fixture.nativeElement.textContent).toContain('Measure lying flat');
  });
});
