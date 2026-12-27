import { CurrencyPipe } from '@angular/common';
import { Component, computed, inject } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { ApiService } from '../core/api.service';
import { ClaimStatus, ClaimSummary } from '../core/models';
import { StatusBadge } from '../shared/status';

const urgency: Record<ClaimStatus, number> = {
  SUBMITTED: 0,
  IN_REVIEW: 0,
  NEEDS_INFO: 1,
  APPROVED: 2,
  REJECTED: 2,
  PAID: 2,
};

@Component({
  selector: 'app-queue',
  imports: [CurrencyPipe, RouterLink, StatusBadge],
  template: `
    <h1>Claims queue</h1>
    @if (claims.hasValue()) {
      <table class="card">
        <thead>
          <tr>
            <th>Claim</th>
            <th>Claimed</th>
            <th>Waiting</th>
            <th>Status</th>
          </tr>
        </thead>
        <tbody>
          @for (claim of sorted(); track claim.id) {
            <tr>
              <td>
                <a [routerLink]="[claim.id]">{{ claim.reference }}</a>
              </td>
              <td>{{ claim.claimedAmount | currency: 'EUR' }}</td>
              <td>{{ isDecided(claim) ? '—' : age(claim.createdAt) }}</td>
              <td><app-status [status]="claim.status" /></td>
            </tr>
          } @empty {
            <tr>
              <td colspan="4">No claims yet.</td>
            </tr>
          }
        </tbody>
      </table>
    } @else if (claims.error()) {
      <p class="error" role="alert">The queue could not be loaded. Reload the page.</p>
    } @else {
      <p>Loading…</p>
    }
  `,
})
export class QueuePage {
  private readonly api = inject(ApiService);
  protected readonly claims = rxResource({ stream: () => this.api.claims() });
  // What needs the handler comes first; the service already sends the oldest first.
  protected readonly sorted = computed(() =>
    this.claims.hasValue()
      ? [...this.claims.value()].sort((a, b) => urgency[a.status] - urgency[b.status])
      : [],
  );

  protected isDecided(claim: ClaimSummary): boolean {
    return urgency[claim.status] === urgency.APPROVED;
  }

  /** Time since the claim was filed. */
  protected age(createdAt: string): string {
    const days = Math.floor((Date.now() - Date.parse(createdAt)) / 86_400_000);
    if (days < 1) return 'today';
    return days === 1 ? '1 day' : `${days} days`;
  }
}
