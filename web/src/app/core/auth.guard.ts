import { inject } from '@angular/core';
import { CanActivateFn, Router } from '@angular/router';
import { map } from 'rxjs';
import { AuthService, homeOf } from './auth.service';
import { Role } from './models';

/** Keeps each role on its own pages. The server enforces the same rule; this only avoids dead ends. */
export const authGuard =
  (role: Role): CanActivateFn =>
  () => {
    const router = inject(Router);
    return inject(AuthService)
      .current()
      .pipe(
        map((user) => {
          if (!user) {
            return router.parseUrl('/login');
          }
          return user.role === role ? true : router.parseUrl(homeOf(user.role));
        }),
      );
  };
