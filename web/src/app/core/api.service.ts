import { HttpClient } from '@angular/common/http';
import { Injectable, inject } from '@angular/core';
import {
  ClaimDetail,
  ClaimSummary,
  NewClaim,
  Outcome,
  PayoutQuote,
  Policy,
  Reading,
} from './models';

@Injectable({ providedIn: 'root' })
export class ApiService {
  private readonly http = inject(HttpClient);

  policies() {
    return this.http.get<Policy[]>('/api/policies');
  }

  claims() {
    return this.http.get<ClaimSummary[]>('/api/claims');
  }

  claim(id: number | string) {
    return this.http.get<ClaimDetail>(`/api/claims/${id}`);
  }

  fileClaim(claim: NewClaim, files: File[]) {
    const form = new FormData();
    form.append('claim', new Blob([JSON.stringify(claim)], { type: 'application/json' }));
    files.forEach((file) => form.append('files', file));
    return this.http.post<ClaimDetail>('/api/claims', form);
  }

  answer(id: number | string, message: string, files: File[]) {
    const form = new FormData();
    form.append('message', message);
    files.forEach((file) => form.append('files', file));
    return this.http.post<ClaimDetail>(`/api/claims/${id}/answer`, form);
  }

  startReview(id: number | string) {
    return this.http.post<ClaimDetail>(`/api/claims/${id}/start-review`, {});
  }

  reading(id: number | string) {
    return this.http.get<Reading>(`/api/claims/${id}/reading`);
  }

  readAgain(id: number | string) {
    return this.http.post<void>(`/api/claims/${id}/reading`, {});
  }

  payoutQuote(id: number | string, amount: number) {
    return this.http.get<PayoutQuote>(`/api/claims/${id}/payout-quote?amount=${amount}`);
  }

  decide(id: number | string, outcome: Outcome, note: string, amount?: number) {
    return this.http.post<ClaimDetail>(`/api/claims/${id}/decision`, { outcome, note, amount });
  }
}
