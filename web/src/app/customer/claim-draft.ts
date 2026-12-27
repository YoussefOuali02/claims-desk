import { Injectable } from '@angular/core';

export interface TypedClaim {
  values: {
    policyNumber: string | null;
    incidentDate: string | null;
    description: string | null;
    claimedAmount: number | null;
  };
  // Chosen files cannot be put back into a file input, so the page asks for them again.
  hadFiles: boolean;
}

/** What a customer had typed into a new claim when their session expired. Held only in memory. */
@Injectable({ providedIn: 'root' })
export class ClaimDraft {
  private kept?: { owner: string; claim: TypedClaim };

  keep(owner: string, claim: TypedClaim): void {
    this.kept = { owner, claim };
  }

  waitingFor(owner: string): boolean {
    return this.kept?.owner === owner;
  }

  /** The draft, once, and only to whoever typed it. */
  take(owner: string | undefined): TypedClaim | undefined {
    if (!this.kept || this.kept.owner !== owner) {
      return undefined;
    }
    const { claim } = this.kept;
    this.kept = undefined;
    return claim;
  }
}
