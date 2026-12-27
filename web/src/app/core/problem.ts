import { HttpErrorResponse } from '@angular/common/http';
import { FILE_LIMITS } from './files';

export interface Problem {
  detail: string;
  field?: string;
}

/** Reads the service's error body; falls back to a plain message when there is none. */
export function problemOf(error: HttpErrorResponse): Problem {
  if (error.status === 413) {
    return { detail: FILE_LIMITS, field: 'files' };
  }
  const body = error.error;
  return body?.detail
    ? { detail: body.detail, field: body.field }
    : { detail: 'Something went wrong. Please try again.' };
}
