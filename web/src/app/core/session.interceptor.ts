import { HttpErrorResponse, HttpInterceptorFn } from '@angular/common/http';
import { inject } from '@angular/core';
import { Router } from '@angular/router';
import { tap } from 'rxjs';
import { AuthService } from './auth.service';

/** When the session expires mid-use, go back to the login page instead of showing errors. */
export const sessionInterceptor: HttpInterceptorFn = (request, next) => {
  const router = inject(Router);
  const auth = inject(AuthService);
  return next(request).pipe(
    tap({
      error: (error: HttpErrorResponse) => {
        if (error.status === 401 && !request.url.startsWith('/api/auth/')) {
          auth.forget();
          router.navigateByUrl('/login');
        }
      },
    }),
  );
};
