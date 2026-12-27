import { TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { ClaimDetail, ClaimStatus } from '../core/models';
import { ClaimDetailPage } from './claim-detail';

function claim(status: ClaimStatus): ClaimDetail {
  return {
    summary: {
      id: 7,
      reference: 'CD-000007',
      status,
      incidentDate: '2026-03-01',
      claimedAmount: 850.5,
      createdAt: '2026-03-02T10:00:00Z',
    },
    policy: {
      number: 'HOME-1001',
      address: '12 Jasmine Street',
      startDate: '2026-01-01',
      endDate: '2028-01-01',
      excess: null,
      coverLimit: null,
    },
    description: 'Water leak under the kitchen sink.',
    files: [],
    history: [],
    payout: null,
  };
}

async function open(status: ClaimStatus) {
  TestBed.configureTestingModule({
    providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
  });
  const fixture = TestBed.createComponent(ClaimDetailPage);
  fixture.componentRef.setInput('id', '7');
  fixture.detectChanges();
  TestBed.inject(HttpTestingController).expectOne('/api/claims/7').flush(claim(status));
  await fixture.whenStable();
  return fixture.nativeElement as HTMLElement;
}

describe('ClaimDetailPage', () => {
  it('offers an answer form when the handler asked for information', async () => {
    const page = await open('NEEDS_INFO');

    expect(page.textContent).toContain('CD-000007');
    expect(page.querySelector('[data-testid="answer-form"]')).not.toBeNull();
  });

  it('has no answer form in any other state', async () => {
    const page = await open('IN_REVIEW');

    expect(page.textContent).toContain('CD-000007');
    expect(page.querySelector('[data-testid="answer-form"]')).toBeNull();
  });

  it('refuses six attachments before uploading the answer', async () => {
    const page = await open('NEEDS_INFO');
    const message = page.querySelector('textarea')!;
    message.value = 'Here are the photos.';
    message.dispatchEvent(new Event('input'));
    const input = page.querySelector<HTMLInputElement>('input[type="file"]')!;
    Object.defineProperty(input, 'files', {
      value: Array.from({ length: 6 }, (_, i) => new File([], `${i}.jpg`)),
    });
    input.dispatchEvent(new Event('change'));

    page.querySelector('form')!.dispatchEvent(new Event('submit'));
    TestBed.tick();

    TestBed.inject(HttpTestingController).expectNone('/api/claims/7/answer');
    expect(page.textContent).toContain('Attach at most 5 files of up to 10 MB each');
  });
});

describe('ClaimDetailPage and the payout', () => {
  const approved = () => ({
    ...claim('APPROVED'),
    payout: { approvedAmount: 600, excess: null, coverLimit: null, amountPaid: null },
  });
  const paid = () => ({
    ...claim('PAID'),
    payout: { approvedAmount: 600, excess: 150, coverLimit: 10000, amountPaid: 450 },
  });

  async function show(detail: ClaimDetail) {
    vi.useFakeTimers();
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const fixture = TestBed.createComponent(ClaimDetailPage);
    const http = TestBed.inject(HttpTestingController);
    const settle = async (milliseconds = 0) => {
      await vi.advanceTimersByTimeAsync(milliseconds);
      fixture.detectChanges();
    };
    fixture.componentRef.setInput('id', '7');
    fixture.detectChanges();
    http.expectOne('/api/claims/7').flush(detail);
    await settle();
    const page = fixture.nativeElement as HTMLElement;
    const facts = () =>
      Array.from(page.querySelectorAll('.facts div')).map(
        (row) =>
          `${row.querySelector('dt')!.textContent!.trim()}: ${row.querySelector('dd')!.textContent!.trim()}`,
      );
    return { page, http, settle, facts };
  }

  afterEach(() => vi.useRealTimers());

  it('shows what was approved, taken off and paid', async () => {
    const { facts } = await show(paid());

    expect(facts()).toEqual(
      expect.arrayContaining([
        'Approved amount: €600.00',
        'Excess: €150.00',
        'Cover limit: €10,000.00',
        'Amount paid: €450.00',
      ]),
    );
  });

  it('checks again until the payout is recorded, even if one check fails', async () => {
    const { page, http, settle, facts } = await show(approved());
    expect(facts()).toContain('Amount paid: Payout not recorded yet');

    await settle(3000);
    http.expectOne('/api/claims/7').flush('', { status: 502, statusText: 'Bad Gateway' });
    await settle();
    expect(page.textContent).toContain('CD-000007');

    await settle(3000);
    http.expectOne('/api/claims/7').flush(paid());
    await settle();
    expect(facts()).toContain('Amount paid: €450.00');

    await settle(10_000);
    http.expectNone('/api/claims/7');
  });

  it('waits for a slow check instead of starting another', async () => {
    const { http, settle, facts } = await show(approved());

    await settle(3000);
    const slow = http.expectOne('/api/claims/7');
    await settle(7000);
    http.expectNone('/api/claims/7');
    expect(slow.cancelled).toBe(false);

    slow.flush(paid());
    await settle();
    expect(facts()).toContain('Amount paid: €450.00');
  });

  it('shows no payout for a claim approved before amounts were recorded', async () => {
    const { page, http, settle } = await show(claim('APPROVED'));

    await settle(10_000);

    expect(page.textContent).not.toContain('Approved amount');
    expect(page.textContent).not.toContain('Payout not recorded yet');
    http.expectNone('/api/claims/7');
  });
});
