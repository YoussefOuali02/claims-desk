import { TestBed } from '@angular/core/testing';
import { HttpClient, provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router, provideRouter } from '@angular/router';
import { sessionInterceptor } from './session.interceptor';

describe('sessionInterceptor', () => {
  beforeEach(() =>
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(withInterceptors([sessionInterceptor])),
        provideHttpClientTesting(),
      ],
    }),
  );

  function respond401(url: string) {
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    TestBed.inject(HttpClient)
      .get(url)
      .subscribe({ error: () => undefined });
    TestBed.inject(HttpTestingController)
      .expectOne(url)
      .flush('', { status: 401, statusText: 'Unauthorized' });
    return navigate;
  }

  it('returns to the login page when the session has expired', () => {
    expect(respond401('/api/claims')).toHaveBeenCalledWith('/login');
  });

  it('leaves sign-in calls alone', () => {
    expect(respond401('/api/auth/me')).not.toHaveBeenCalled();
  });
});
