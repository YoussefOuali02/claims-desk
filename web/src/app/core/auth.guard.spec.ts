import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import {
  ActivatedRouteSnapshot,
  Router,
  RouterStateSnapshot,
  UrlTree,
  provideRouter,
} from '@angular/router';
import { Observable, firstValueFrom } from 'rxjs';
import { authGuard } from './auth.guard';
import { Role } from './models';

function run(role: Role) {
  const result = TestBed.runInInjectionContext(() =>
    authGuard(role)({} as ActivatedRouteSnapshot, {} as RouterStateSnapshot),
  );
  return firstValueFrom(result as Observable<boolean | UrlTree>);
}

describe('authGuard', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }),
  );

  it('sends an anonymous visitor to the login page', async () => {
    const outcome = run('CUSTOMER');
    TestBed.inject(HttpTestingController)
      .expectOne('/api/auth/me')
      .flush('', { status: 401, statusText: 'Unauthorized' });

    expect(TestBed.inject(Router).serializeUrl((await outcome) as UrlTree)).toBe('/login');
  });

  it('lets the right role through', async () => {
    const outcome = run('HANDLER');
    TestBed.inject(HttpTestingController)
      .expectOne('/api/auth/me')
      .flush({ username: 'hana', role: 'HANDLER' });

    expect(await outcome).toBe(true);
  });

  it('sends a customer who opens a handler page back to their claims', async () => {
    const outcome = run('HANDLER');
    TestBed.inject(HttpTestingController)
      .expectOne('/api/auth/me')
      .flush({ username: 'amira', role: 'CUSTOMER' });

    expect(TestBed.inject(Router).serializeUrl((await outcome) as UrlTree)).toBe('/claims');
  });
});
