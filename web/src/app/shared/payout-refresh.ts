import { WritableSignal, effect } from '@angular/core';
import { EMPTY, Observable, catchError, switchMap, timer } from 'rxjs';
import { ClaimDetail } from '../core/models';

const EVERY = 3000;

/**
 * The payout is recorded a moment after approval. While it is missing, the claim is fetched again every
 * few seconds; a check that fails leaves the page as it is and the next one tries again.
 */
export function refreshWhileAwaitingPayout(
  claim: WritableSignal<ClaimDetail | undefined>,
  load: () => Observable<ClaimDetail>,
): void {
  effect((onCleanup) => {
    const current = claim();
    if (current?.summary.status !== 'APPROVED' || !current.payout) {
      return;
    }
    const checking = timer(EVERY, EVERY)
      .pipe(switchMap(() => load().pipe(catchError(() => EMPTY))))
      .subscribe((latest) => claim.set(latest));
    onCleanup(() => checking.unsubscribe());
  });
}
