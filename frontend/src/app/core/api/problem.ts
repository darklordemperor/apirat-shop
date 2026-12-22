import { HttpErrorResponse } from '@angular/common/http';

interface ProblemDetail {
  readonly detail?: string;
  readonly errors?: Readonly<Record<string, string>>;
}

/** Turns a backend ProblemDetail response into one message for the user. */
export function problemMessage(error: unknown): string {
  if (!(error instanceof HttpErrorResponse)) {
    return 'เกิดข้อผิดพลาดที่ไม่คาดคิด กรุณาลองใหม่';
  }
  if (error.status === 0 || error.status === 502 || error.status === 504) {
    return 'เชื่อมต่อระบบไม่ได้ กรุณาลองใหม่อีกครั้ง';
  }
  if (error.status === 401) {
    return 'เซสชันหมดอายุ กรุณาเข้าสู่ระบบใหม่';
  }
  const problem = error.error as ProblemDetail | null;
  const fieldErrors = Object.entries(problem?.errors ?? {});
  if (fieldErrors.length > 0) {
    return fieldErrors.map(([field, message]) => `${field}: ${message}`).join(', ');
  }
  return problem?.detail ?? `คำขอไม่สำเร็จ (${error.status})`;
}
