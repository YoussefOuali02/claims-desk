import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { Router } from '@angular/router';
import { AuthService, homeOf } from '../core/auth.service';
import { problemOf } from '../core/problem';
import { ClaimDraft } from '../customer/claim-draft';

@Component({
  selector: 'app-login',
  imports: [ReactiveFormsModule],
  template: `
    <h1>Sign in</h1>
    <p>
      Demo accounts: <code>amira</code> or <code>karim</code> (customers), <code>hana</code> (claims
      handler).
    </p>
    <form class="card" [formGroup]="form" (ngSubmit)="submit()">
      <label>Username <input formControlName="username" autocomplete="username" /></label>
      <label
        >Password <input type="password" formControlName="password" autocomplete="current-password"
      /></label>
      @if (failure()) {
        <p class="error" role="alert">{{ failure() }}</p>
      }
      <button type="submit" [disabled]="form.invalid || sending()">Sign in</button>
    </form>
  `,
})
export class LoginPage {
  private readonly auth = inject(AuthService);
  private readonly router = inject(Router);
  private readonly drafts = inject(ClaimDraft);
  protected readonly form = inject(FormBuilder).nonNullable.group({
    username: ['', Validators.required],
    password: ['', Validators.required],
  });
  protected readonly sending = signal(false);
  protected readonly failure = signal('');

  protected submit(): void {
    const { username, password } = this.form.getRawValue();
    this.sending.set(true);
    this.failure.set('');
    this.auth.login(username, password).subscribe({
      // Back to a claim they were writing when they were signed out, if there is one.
      next: (user) =>
        this.router.navigateByUrl(
          this.drafts.waitingFor(user.username) ? '/claims/new' : homeOf(user.role),
        ),
      error: (error: HttpErrorResponse) => {
        this.failure.set(problemOf(error).detail);
        this.sending.set(false);
      },
    });
  }
}
