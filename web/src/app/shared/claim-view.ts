import { CurrencyPipe, DatePipe } from '@angular/common';
import { Component, input } from '@angular/core';
import { ClaimDetail } from '../core/models';
import { StatusBadge } from './status';

/** The read-only part of a claim, the same for the customer and the handler. */
@Component({
  selector: 'app-claim-view',
  imports: [CurrencyPipe, DatePipe, StatusBadge],
  template: `
    <header class="title">
      <h1>{{ claim().summary.reference }}</h1>
      <app-status [status]="claim().summary.status" />
    </header>

    <dl class="card facts">
      <div>
        <dt>Incident date</dt>
        <dd>{{ claim().summary.incidentDate | date: 'mediumDate' }}</dd>
      </div>
      <div>
        <dt>Claimed</dt>
        <dd>{{ claim().summary.claimedAmount | currency: 'EUR' }}</dd>
      </div>
      <div>
        <dt>Policy</dt>
        <dd>{{ claim().policy.number }} · {{ claim().policy.address }}</dd>
      </div>
      @if (claim().payout; as payout) {
        <div>
          <dt>Approved amount</dt>
          <dd>{{ payout.approvedAmount | currency: 'EUR' }}</dd>
        </div>
        @if (payout.amountPaid !== null) {
          <div>
            <dt>Excess</dt>
            <dd>{{ payout.excess | currency: 'EUR' }}</dd>
          </div>
          <div>
            <dt>Cover limit</dt>
            <dd>{{ payout.coverLimit | currency: 'EUR' }}</dd>
          </div>
          <div>
            <dt>Amount paid</dt>
            <dd>{{ payout.amountPaid | currency: 'EUR' }}</dd>
          </div>
        } @else {
          <div>
            <dt>Amount paid</dt>
            <dd>Payout not recorded yet</dd>
          </div>
        }
      }
      <div class="wide">
        <dt>What happened</dt>
        <dd>{{ claim().description }}</dd>
      </div>
    </dl>

    <h2>Files</h2>
    <ul class="card">
      @for (file of claim().files; track file.id) {
        <li>
          <a [href]="'/api/claims/' + claim().summary.id + '/files/' + file.id" download>{{
            file.name
          }}</a>
        </li>
      } @empty {
        <li>No files attached.</li>
      }
    </ul>

    <h2>History</h2>
    <ol class="card">
      @for (entry of claim().history; track $index) {
        <li>
          <app-status [status]="entry.status" />
          by {{ entry.by }}, {{ entry.at | date: 'medium' }}
          @if (entry.note) {
            <p class="note">{{ entry.note }}</p>
          }
        </li>
      }
    </ol>
  `,
})
export class ClaimView {
  readonly claim = input.required<ClaimDetail>();
}
