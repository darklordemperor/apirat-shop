import { ChangeDetectionStrategy, Component, input, model } from '@angular/core';
import { ShopPermission } from '../../core/auth/auth.models';
import { SHOP_PERMISSIONS } from './shop-permissions';

@Component({
  selector: 'app-permission-picker',
  changeDetection: ChangeDetectionStrategy.OnPush,
  host: { class: 'block' },
  template: `
    <fieldset class="grid gap-2 sm:grid-cols-2" [attr.aria-label]="label()">
      @for (permission of all; track permission.id) {
        <label class="flex items-start gap-2 text-sm">
          <input
            type="checkbox"
            class="mt-1"
            [checked]="chosen().includes(permission.id)"
            (change)="toggle(permission.id)"
          />
          <span>
            <span class="font-medium">{{ permission.label }}</span>
            <span class="block text-xs text-ink-muted">{{ permission.hint }}</span>
          </span>
        </label>
      }
    </fieldset>
  `,
})
export class PermissionPickerComponent {
  readonly label = input.required<string>();
  readonly chosen = model.required<readonly ShopPermission[]>();
  readonly all = SHOP_PERMISSIONS;

  toggle(id: ShopPermission): void {
    this.chosen.update((chosen) =>
      chosen.includes(id) ? chosen.filter((one) => one !== id) : [...chosen, id],
    );
  }
}
