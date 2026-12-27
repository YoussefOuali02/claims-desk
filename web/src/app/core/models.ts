// Mirrors what the claims service sends. Dates are ISO strings.
export type Role = 'CUSTOMER' | 'HANDLER';
export type ClaimStatus =
  'SUBMITTED' | 'IN_REVIEW' | 'NEEDS_INFO' | 'APPROVED' | 'REJECTED' | 'PAID';
export type Outcome = 'APPROVED' | 'REJECTED' | 'NEEDS_INFO';

export interface User {
  username: string;
  role: Role;
}

export interface Policy {
  number: string;
  address: string;
  startDate: string;
  endDate: string;
  // Not part of the copy a claim keeps.
  excess: number | null;
  coverLimit: number | null;
}

export interface NewClaim {
  policyNumber: string;
  incidentDate: string;
  description: string;
  claimedAmount: number;
}

export interface ClaimSummary {
  id: number;
  reference: string;
  status: ClaimStatus;
  incidentDate: string;
  claimedAmount: number;
  createdAt: string;
}

export interface ClaimDetail {
  summary: ClaimSummary;
  policy: Policy;
  description: string;
  files: { id: number; name: string; contentType: string; size: number }[];
  history: { status: ClaimStatus; note: string | null; by: string; at: string }[];
  // Null unless an amount was approved. The figures stay null until the payout is recorded.
  payout: {
    approvedAmount: number;
    excess: number | null;
    coverLimit: number | null;
    amountPaid: number | null;
  } | null;
}

/** What approving an amount would pay. */
export interface PayoutQuote {
  approved: number;
  excess: number;
  coverLimit: number;
  payable: number;
}

export interface FileFacts {
  fileId: number;
  kind: 'DAMAGE_PHOTO' | 'REPAIR_QUOTE' | 'OTHER' | 'UNREADABLE';
  damageType: string;
  summary: string;
  quoteTotal: number | null;
  currency: string | null;
  quoteDate: string | null;
  pagesRead: number;
  pagesTotal: number;
}

export interface ReadingResult {
  verdict: 'APPROVE' | 'REJECT' | 'ASK_FOR_MORE';
  reason: string;
  ask: string | null;
  clause: { number: string; text: string };
  damageType: string;
  model: string;
  files: FileFacts[];
  flags: { code: string; detail: string; fileId: number | null }[];
}

export interface Reading {
  status: 'NONE' | 'WAITING' | 'DONE' | 'FAILED' | 'OFF';
  requestedAt: string | null;
  failure: string | null;
  result: ReadingResult | null;
}
