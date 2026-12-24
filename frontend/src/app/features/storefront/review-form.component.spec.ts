import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { ComponentFixture, TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { OwnReview } from '../../core/api/api.models';
import { ReviewFormComponent } from './review-form.component';

const PICTURES = ['/api/v1/products/pictures/a', '/api/v1/products/pictures/b'];

function written(imageUrls: readonly string[]): OwnReview {
  return {
    allowed: true,
    review: {
      id: 'r1',
      reviewerName: 's***i',
      stars: 4,
      text: 'Good',
      createdAt: '2026-12-01T00:00:00Z',
      updatedAt: '2026-12-02T00:00:00Z',
      sellerReply: null,
      sellerRepliedAt: null,
      imageUrls,
      helpfulCount: 0,
    },
    helpfulIds: [],
  };
}

describe('ReviewFormComponent', () => {
  let http: HttpTestingController;
  let fixture: ComponentFixture<ReviewFormComponent>;
  let component: ReviewFormComponent;
  const changed = vi.fn();

  const open = async (own: OwnReview): Promise<HTMLElement> => {
    fixture = TestBed.createComponent(ReviewFormComponent);
    fixture.componentRef.setInput('productId', 'p1');
    fixture.componentRef.setInput('own', own);
    component = fixture.componentInstance;
    component.changed.subscribe(changed);
    await fixture.whenStable();
    return fixture.nativeElement;
  };

  beforeEach(() => {
    changed.mockReset();
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    http = TestBed.inject(HttpTestingController);
  });

  it('asks for stars before it sends a review, and then says that the review changed', async () => {
    const page = await open({ allowed: true, review: null, helpfulIds: [] });

    await component.save('Nice');
    http.expectNone('/api/v1/auth/csrf');
    expect(component.error()).not.toBe('');

    page.querySelectorAll<HTMLInputElement>('input[type="radio"]')[2].click();
    const saving = component.save(' Nice ');
    http.expectOne('/api/v1/auth/csrf').flush({});
    const request = http.expectOne({ method: 'PUT', url: '/api/v1/products/p1/reviews/mine' });
    expect(request.request.body).toEqual({ stars: 3, text: 'Nice' });
    request.flush({});
    await saving;
    expect(changed).toHaveBeenCalledOnce();
  });

  it('sends chosen pictures after the review, and keeps those that could not be sent', async () => {
    await open(written(PICTURES));
    // Without a canvas in the test, the file is chosen already
    const file = new Blob(['x'], { type: 'image/jpeg' });
    vi.stubGlobal('createImageBitmap', () => Promise.reject(new Error('no picture')));
    await component.addPictures([new File([file], 'broken.txt')]);
    expect(component.error()).not.toBe('');
    component['pictures'].update((pictures) => [...pictures, { url: 'blob:1', file }]);
    component.removePicture(0);
    expect(component.pictureUrls()).toEqual([PICTURES[1], 'blob:1']);

    const saving = component.save('Good');
    const answer = async (method: string, url: string, status = 200) => {
      await vi.waitFor(() => http.expectOne('/api/v1/auth/csrf').flush({}));
      const request = await vi.waitFor(() => http.expectOne({ method, url }));
      request.flush({}, { status, statusText: 'x' });
    };
    await answer('PUT', '/api/v1/products/p1/reviews/mine');
    await answer('DELETE', '/api/v1/products/p1/reviews/mine/pictures/a');
    await answer('POST', '/api/v1/products/p1/reviews/mine/pictures', 503);
    await saving;
    expect(component.error()).not.toBe('');
    expect(changed).toHaveBeenCalledOnce();

    fixture.componentRef.setInput('own', written([PICTURES[1]]));
    await fixture.whenStable();
    expect(component.pictureUrls()).toEqual([PICTURES[1], 'blob:1']);
    vi.unstubAllGlobals();
  });
});
