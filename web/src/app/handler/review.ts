import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, input, linkedSignal, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { FormControl, ReactiveFormsModule } from '@angular/forms';
import { RouterLink } from '@angular/router';
import { Observable } from 'rxjs';
import { ApiService } from '../core/api.service';
import { ClaimDetail, ClaimStatus, Outcome } from '../core/models';
import { problemOf } from '../core/problem';
import { ClaimView } from '../shared/claim-view';
import { ReadingPanel } from './reading';

const DECIDED: ClaimStatus[] = ['APPROVED', 'REJECTED', 'PAID'];

@Component({
  selector: 'app-review',
  imports: [ClaimView, ReactiveFormsModule, ReadingPanel, RouterLink],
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
  protected readonly sending = signal(false);
  protected readonly failure = signal('');

  protected startReview(): void {
    this.run(this.api.startReview(this.id()));
  }

  protected decide(outcome: Outcome): void {
    if (outcome !== 'APPROVED' && !this.note.value.trim()) {
      this.failure.set('Add a note explaining this to the customer.');
      return;
    }
    this.run(this.api.decide(this.id(), outcome, this.note.value));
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
