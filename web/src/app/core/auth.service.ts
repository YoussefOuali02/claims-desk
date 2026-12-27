import { HttpClient } from '@angular/common/http';
import { Injectable, inject, signal } from '@angular/core';
import { Observable, catchError, map, of, switchMap, tap } from 'rxjs';
import { Role, User } from './models';

export const homeOf = (role: Role) => (role === 'HANDLER' ? '/queue' : '/claims');

@Injectable({ providedIn: 'root' })
export class AuthService {
  private readonly http = inject(HttpClient);
  private readonly signedIn = signal<User | null>(null);
  readonly user = this.signedIn.asReadonly();

  /** The signed-in user, asking the server the first time (a page reload keeps the session). */
  current(): Observable<User | null> {
    const known = this.signedIn();
    return known ? of(known) : this.fetch();
  }

  login(username: string, password: string): Observable<User> {
    // Asking first also hands out a fresh CSRF cookie, which signing out removes.
    return this.fetch().pipe(
      switchMap(() => this.http.post<User>('/api/auth/login', { username, password })),
      tap((user) => this.signedIn.set(user)),
    );
  }

  logout(): Observable<void> {
    return this.http.post<void>('/api/auth/logout', {}).pipe(tap(() => this.forget()));
  }

  forget(): void {
    this.signedIn.set(null);
  }

  private fetch(): Observable<User | null> {
    return this.http.get<User>('/api/auth/me').pipe(
      tap((user) => this.signedIn.set(user)),
      catchError(() => of(null)),
      map((user) => user),
    );
  }
}
