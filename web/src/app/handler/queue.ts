import { CurrencyPipe } from '@angular/common';
import { Component, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { ApiService } from '../core/api.service';
import { StatusBadge } from '../shared/status';

@Component({
  selector: 'app-queue',
  imports: [CurrencyPipe, RouterLink, StatusBadge],
  template: `
    <h1>Claims queue</h1>
    @if (claims(); as list) {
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
          @for (claim of list; track claim.id) {
            <tr>
              <td>
                <a [routerLink]="[claim.id]">{{ claim.reference }}</a>
              </td>
              <td>{{ claim.claimedAmount | currency: 'EUR' }}</td>
              <td>{{ age(claim.createdAt) }}</td>
              <td><app-status [status]="claim.status" /></td>
            </tr>
          } @empty {
            <tr>
              <td colspan="4">No claims yet.</td>
            </tr>
          }
        </tbody>
      </table>
    } @else {
      <p>Loading…</p>
    }
  `,
})
export class QueuePage {
  protected readonly claims = toSignal(inject(ApiService).claims());

  /** Time since the claim was filed. */
  protected age(createdAt: string): string {
    const days = Math.floor((Date.now() - Date.parse(createdAt)) / 86_400_000);
    if (days < 1) return 'today';
    return days === 1 ? '1 day' : `${days} days`;
  }
}
