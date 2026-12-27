import { CurrencyPipe, DatePipe } from '@angular/common';
import { Component, inject } from '@angular/core';
import { toSignal } from '@angular/core/rxjs-interop';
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
    @if (claims(); as list) {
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
          @for (claim of list; track claim.id) {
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
    } @else {
      <p>Loading…</p>
    }
  `,
})
export class ClaimListPage {
  protected readonly claims = toSignal(inject(ApiService).claims());
}
