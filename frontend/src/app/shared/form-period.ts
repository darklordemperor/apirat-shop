import { AbstractControl, ValidationErrors } from '@angular/forms';

/** For a `datetime-local` field. */
export function inFuture(control: AbstractControl<string>): ValidationErrors | null {
  return new Date(control.value) > new Date() ? null : { past: true };
}

/** For a form with `startsAt`, which may be empty, and `expiresAt`. */
export function startsBeforeItExpires(form: AbstractControl): ValidationErrors | null {
  const { startsAt, expiresAt } = form.value;
  return startsAt && expiresAt && new Date(startsAt) >= new Date(expiresAt)
    ? { period: true }
    : null;
}
