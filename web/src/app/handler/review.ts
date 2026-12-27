import { CurrencyPipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import {
  Component,
  computed,
  effect,
  inject,
  input,
  linkedSignal,
  signal,
  untracked,
} from '@angular/core';
import { rxResource, takeUntilDestroyed } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import {
  EMPTY,
  Observable,
  catchError,
  exhaustMap,
  of,
  switchMap,
  takeWhile,
  tap,
  timer,
} from 'rxjs';
import { ApiService } from '../core/api.service';
import { ClaimDetail, ClaimStatus, Outcome, PayoutQuote } from '../core/models';
import { problemOf } from '../core/problem';
import { ClaimView } from '../shared/claim-view';
import { refreshWhileAwaitingPayout } from '../shared/payout-refresh';
import { ReadingPanel } from './reading';

const DECIDED: ClaimStatus[] = ['APPROVED', 'REJECTED', 'PAID'];

@Component({
  selector: 'app-review',
  imports: [ClaimView, CurrencyPipe, ReactiveFormsModule, ReadingPanel, RouterLink],
  template: `
    <p><a routerLink="/queue">← Claims queue</a></p>
    @if (claim(); as claim) {
      @if (failure()) {
        <p class="error" role="alert">{{ failure() }}</p>
      }
      <app-claim-view [claim]="claim" />
      <app-reading
        [claimId]="id()"
        [files]="claim.files"
        [decided]="decided.includes(claim.summary.status)"
      />

      @switch (claim.summary.status) {
        @case ('SUBMITTED') {
          <h2>Next step</h2>
          <button type="button" [disabled]="sending()" (click)="startReview()">Start review</button>
        }
        @case ('IN_REVIEW') {
          <h2>Decision</h2>
          <form class="card" (submit)="$event.preventDefault()">
            <label data-field="amount"
              >Amount to approve (EUR)
              <input type="number" step="0.01" [formControl]="amount" />
              <!-- Always there, so the buttons do not move under the pointer when the sum arrives. -->
              <span class="hint" data-testid="preview">
                @if (preview(); as quote) {
                  @if (quote.payable > 0) {
                    Excess {{ quote.excess | currency: 'EUR' }}, limit
                    {{ quote.coverLimit | currency: 'EUR' }}, customer receives
                    {{ quote.payable | currency: 'EUR' }}
                  } @else {
                    The amount is within the excess: there is nothing to pay.
                  }
                } @else if (preview() === null) {
                  The payout can't be shown right now. You can still approve.
                }
              </span>
              @if (amount.dirty && !approvable(amount.value)) {
                <span class="error"
                  >Enter an amount above zero and no more than the
                  {{ claim.summary.claimedAmount | currency: 'EUR' }} claimed.</span
                >
              }
            </label>
            <label
              >Note to the customer (required to reject or ask for more)
              <textarea [formControl]="note" rows="3" maxlength="2000"></textarea>
            </label>
            <div class="actions">
              <button type="button" [disabled]="sending()" (click)="decide('APPROVED')">
                Approve
              </button>
              <button
                type="button"
                class="danger"
                [disabled]="sending()"
                (click)="decide('REJECTED')"
              >
                Reject
              </button>
              <button
                type="button"
                class="quiet"
                [disabled]="sending()"
                (click)="decide('NEEDS_INFO')"
              >
                Ask for more
              </button>
            </div>
          </form>
        }
        @case ('NEEDS_INFO') {
          <p>Waiting for the customer to answer.</p>
        }
      }
    } @else if (resource.error()) {
      <p class="error" role="alert">This claim could not be loaded.</p>
    } @else {
      <p>Loading…</p>
    }
  `,
})
export class ReviewPage {
  private readonly api = inject(ApiService);
  protected readonly decided = DECIDED;
  readonly id = input.required<string>();
  protected readonly resource = rxResource({
    params: () => this.id(),
    stream: ({ params }) => this.api.claim(params),
  });
  protected readonly claim = linkedSignal(() =>
    this.resource.hasValue() ? this.resource.value() : undefined,
  );
  protected readonly note = new FormControl('', { nonNullable: true });
  protected readonly amount = new FormControl<number | null>(null);
  // The sum for the amount in the box. Undefined: nothing to show. Null: it could not be fetched.
  protected readonly preview = signal<PayoutQuote | null | undefined>(undefined);
  protected readonly sending = signal(false);
  protected readonly failure = signal('');

  constructor() {
    this.amount.valueChanges
      .pipe(
        tap(() => this.preview.set(undefined)),
        // A newer amount drops whatever was on its way for the one before.
        switchMap((amount) =>
          this.approvable(amount)
            ? // Once typing stops; then again every few seconds for as long as it cannot be fetched.
              timer(300, 5000).pipe(
                exhaustMap(() =>
                  this.api.payoutQuote(this.id(), amount).pipe(catchError(() => of(null))),
                ),
                takeWhile((quote) => quote === null, true),
              )
            : EMPTY,
        ),
        takeUntilDestroyed(),
      )
      .subscribe((quote) => this.preview.set(quote));

    // In review, the box starts with what the customer asked for. Otherwise it is empty, so nothing
    // is asked of the policy service.
    const toDecide = computed(() => {
      const summary = this.claim()?.summary;
      return summary?.status === 'IN_REVIEW' ? summary.claimedAmount : null;
    });
    effect(() => {
      const amount = toDecide();
      untracked(() => this.amount.reset(amount));
    });

    refreshWhileAwaitingPayout(this.claim, () => this.api.claim(this.id()));
  }

  /** Above zero, no more than was claimed, and no finer than a cent. */
  protected approvable(amount: number | null): amount is number {
    const claimed = this.claim()?.summary.claimedAmount ?? 0;
    return (
      amount !== null && amount > 0 && amount <= claimed && /^\d+(\.\d{1,2})?$/.test(String(amount))
    );
  }

  protected startReview(): void {
    this.run(this.api.startReview(this.id()));
  }

  protected decide(outcome: Outcome): void {
    if (outcome !== 'APPROVED' && !this.note.value.trim()) {
      this.failure.set('Add a note explaining this to the customer.');
      return;
    }
    if (outcome !== 'APPROVED') {
      this.run(this.api.decide(this.id(), outcome, this.note.value));
      return;
    }
    const amount = this.amount.value;
    if (!this.approvable(amount)) {
      this.amount.markAsDirty();
      return;
    }
    this.run(this.api.decide(this.id(), outcome, this.note.value, amount));
  }

  private run(action: Observable<ClaimDetail>): void {
    this.sending.set(true);
    this.failure.set('');
    action.subscribe({
      next: (claim) => {
        this.claim.set(claim);
        this.note.reset();
        this.sending.set(false);
      },
      error: (error: HttpErrorResponse) => {
        if (error.status === 409) {
          this.failure.set(
            'This claim was already changed by someone else. Here is where it stands now.',
          );
          this.resource.reload();
        } else {
          this.failure.set(problemOf(error).detail);
        }
        this.sending.set(false);
      },
    });
  }
}
