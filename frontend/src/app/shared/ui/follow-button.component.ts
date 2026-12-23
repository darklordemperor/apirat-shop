import { ChangeDetectionStrategy, Component, computed, inject, input } from '@angular/core';
import { FollowedShop } from '../../core/api/api.models';
import { FollowingStore } from '../../core/following.store';

@Component({
  selector: 'app-follow-button',
  changeDetection: ChangeDetectionStrategy.OnPush,
  template: `
    <button
      type="button"
      class="rounded-xl border border-brand-primary px-3 py-1.5 text-sm font-semibold"
      [class]="followed() ? 'text-brand-primary' : 'bg-brand-primary text-white'"
      [attr.aria-pressed]="followed()"
      (click)="following.toggle(shop())"
    >
      @if (followed()) {
        <ng-container i18n>กำลังติดตาม</ng-container>
      } @else {
        <ng-container i18n>+ ติดตาม</ng-container>
      }
      <span class="sr-only">{{ shop().name }}</span>
    </button>
  `,
})
export class FollowButtonComponent {
  readonly shop = input.required<FollowedShop>();
  protected readonly following = inject(FollowingStore);
  readonly followed = computed(() => this.following.follows(this.shop().id));
}
