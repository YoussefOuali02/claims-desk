import { CurrencyPipe, DatePipe } from '@angular/common';
import { Component, inject } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import { RouterLink } from '@angular/router';
import { ApiService } from '../core/api.service';
import { StatusBadge } from '../shared/status';

@Component({
  selector: 'app-claim-list',
  imports: [CurrencyPipe, DatePipe, RouterLink, StatusBadge],
  template: `
    <header class="title">
      <h1>Your claims</h1>
      <a class="button" routerLink="new">File a claim</a>
    </header>
    @if (claims.hasValue()) {
      <table class="card">
        <thead>
          <tr>
            <th>Claim</th>
            <th>Incident</th>
            <th>Claimed</th>
            <th>Status</th>
          </tr>
        </thead>
        <tbody>
          @for (claim of claims.value(); track claim.id) {
            <tr>
              <td>
                <a [routerLink]="[claim.id]">{{ claim.reference }}</a>
              </td>
              <td>{{ claim.incidentDate | date: 'mediumDate' }}</td>
              <td>{{ claim.claimedAmount | currency: 'EUR' }}</td>
              <td><app-status [status]="claim.status" /></td>
            </tr>
          } @empty {
            <tr>
              <td colspan="4">You have not filed a claim yet.</td>
            </tr>
          }
        </tbody>
      </table>
    } @else if (claims.error()) {
      <p class="error" role="alert">Your claims could not be loaded. Reload the page.</p>
    } @else {
      <p>Loading…</p>
    }
  `,
})
export class ClaimListPage {
  private readonly api = inject(ApiService);
  protected readonly claims = rxResource({ stream: () => this.api.claims() });
}
