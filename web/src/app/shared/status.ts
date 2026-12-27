import { Component, computed, input } from '@angular/core';
import { ClaimStatus } from '../core/models';

const LABELS: Record<ClaimStatus, string> = {
  SUBMITTED: 'Submitted',
  IN_REVIEW: 'In review',
  NEEDS_INFO: 'Needs information',
  APPROVED: 'Approved',
  REJECTED: 'Rejected',
  PAID: 'Paid',
};

@Component({
  selector: 'app-status',
  template: '<span class="status" [attr.data-status]="status()">{{ label() }}</span>',
})
export class StatusBadge {
  readonly status = input.required<ClaimStatus>();
  protected readonly label = computed(() => LABELS[this.status()]);
}
