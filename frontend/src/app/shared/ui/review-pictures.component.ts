import { ChangeDetectionStrategy, Component, input } from '@angular/core';
import { ProductImageComponent } from './product-image.component';

/** The pictures of a review. Each opens in full in a new tab. */
@Component({
  selector: 'app-review-pictures',
  imports: [ProductImageComponent],
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block empty:hidden' },
  template: `
    @if (urls().length > 0) {
      <ul class="mt-2 flex flex-wrap gap-2">
        @for (url of urls(); track url) {
          <li class="w-20">
            <a target="_blank" [href]="url">
              <app-product-image
                [lazy]="true"
                name="รูปจากรีวิว {{ $index + 1 }}"
                i18n-name
                [url]="url"
              />
            </a>
          </li>
        }
      </ul>
    }
  `,
})
export class ReviewPicturesComponent {
  readonly urls = input.required<readonly string[]>();
}
