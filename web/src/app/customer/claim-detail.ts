import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, input, linkedSignal, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { FormBuilder, ReactiveFormsModule, Validators } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { ApiService } from '../core/api.service';
import { problemOf } from '../core/problem';
import { FILE_LIMITS, overLimits } from '../core/files';
import { ClaimView } from '../shared/claim-view';
import { refreshWhileAwaitingPayout } from '../shared/payout-refresh';

@Component({
  selector: 'app-claim-detail',
  imports: [ClaimView, ReactiveFormsModule, RouterLink],
  template: `
    <p><a routerLink="/claims">← Your claims</a></p>
    @if (claim(); as claim) {
      <app-claim-view [claim]="claim" />

      @if (claim.summary.status === 'NEEDS_INFO') {
        <h2>Your answer</h2>
        <form class="card" data-testid="answer-form" [formGroup]="form" (ngSubmit)="answer()">
          <label
            >Message <textarea formControlName="message" rows="3" maxlength="2000"></textarea>
          </label>
          <label
            >Attach files
            <input
              type="file"
              multiple
              accept="image/jpeg,image/png,application/pdf"
              (change)="choose($event)"
          /></label>
          @if (failure()) {
            <p class="error" role="alert">{{ failure() }}</p>
          }
          <button type="submit" [disabled]="form.invalid || sending()">Send answer</button>
        </form>
      }
    } @else if (resource.error()) {
      <p class="error" role="alert">This claim could not be loaded.</p>
    } @else {
      <p>Loading…</p>
    }
  `,
})
export class ClaimDetailPage {
  private readonly api = inject(ApiService);
  readonly id = input.required<string>();
  protected readonly resource = rxResource({
    params: () => this.id(),
    stream: ({ params }) => this.api.claim(params),
  });
  // Follows the loaded claim, and can be replaced by what a later action returns.
  protected readonly claim = linkedSignal(() =>
    this.resource.hasValue() ? this.resource.value() : undefined,
  );
  protected readonly form = inject(FormBuilder).nonNullable.group({
    message: ['', [Validators.required, Validators.pattern(/\S[\s\S]*/)]],
  });
  protected readonly sending = signal(false);
  protected readonly failure = signal('');
  private files: File[] = [];

  constructor() {
    refreshWhileAwaitingPayout(this.claim, () => this.api.claim(this.id()));
  }

  protected choose(event: Event): void {
    this.files = Array.from((event.target as HTMLInputElement).files ?? []);
  }

  protected answer(): void {
    if (overLimits(this.files)) {
      this.failure.set(FILE_LIMITS);
      return;
    }
    this.sending.set(true);
    this.failure.set('');
    this.api.answer(this.id(), this.form.getRawValue().message, this.files).subscribe({
      next: (claim) => {
        this.claim.set(claim);
        this.files = [];
        this.form.reset();
        this.sending.set(false);
      },
      error: (error: HttpErrorResponse) => {
        this.failure.set(problemOf(error).detail);
        this.sending.set(false);
      },
    });
  }
}
