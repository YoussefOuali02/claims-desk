import { ComponentFixture, TestBed } from '@angular/core/testing';
import { vi } from 'vitest';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { ClaimDetail, ClaimStatus } from '../core/models';
import { ReviewPage } from './review';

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

describe('ReviewPage', () => {
  let fixture: ComponentFixture<ReviewPage>;
  let http: HttpTestingController;
  let page: HTMLElement;

  async function open(status: ClaimStatus) {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    fixture = TestBed.createComponent(ReviewPage);
    http = TestBed.inject(HttpTestingController);
    page = fixture.nativeElement;
    fixture.componentRef.setInput('id', '7');
    fixture.detectChanges();
    http.expectOne('/api/claims/7').flush(claim(status));
    await fixture.whenStable();
  }

  const button = (name: string) =>
    Array.from(page.querySelectorAll('button')).find((b) => b.textContent!.trim() === name);

  async function click(name: string) {
    button(name)!.click();
    await fixture.whenStable();
  }

  it('offers only "Start review" for a submitted claim', async () => {
    await open('SUBMITTED');

    expect(button('Start review')).toBeDefined();
    expect(button('Approve')).toBeUndefined();
  });

  it('offers the three decisions for a claim in review', async () => {
    await open('IN_REVIEW');

    expect(button('Approve')).toBeDefined();
    expect(button('Reject')).toBeDefined();
    expect(button('Ask for more')).toBeDefined();
    expect(button('Start review')).toBeUndefined();
  });

  it('offers no action once decided', async () => {
    await open('APPROVED');

    expect(page.textContent).toContain('CD-000007');
    expect(page.querySelectorAll('button').length).toBe(0);
  });

  it('shows the AI reading of the claim, with no new reading once decided', async () => {
    await open('APPROVED');

    http
      .expectOne('/api/claims/7/reading')
      .flush({ status: 'OFF', requestedAt: null, failure: null, result: null });
    await fixture.whenStable();

    expect(page.textContent).toContain('AI reading is off');
    expect(button('Read again')).toBeUndefined();
  });

  it.each(['Reject', 'Ask for more'])('requires a note to %s', async (name) => {
    await open('IN_REVIEW');

    await click(name);

    http.expectNone('/api/claims/7/decision');
    expect(page.querySelector('.error')?.textContent).toContain('note');
  });

  it('reloads and explains when someone else decided first', async () => {
    await open('IN_REVIEW');

    await click('Approve');
    http
      .expectOne('/api/claims/7/decision')
      .flush({ detail: 'conflict' }, { status: 409, statusText: 'Conflict' });
    fixture.detectChanges();
    http.expectOne('/api/claims/7').flush(claim('REJECTED'));
    await fixture.whenStable();

    expect(page.textContent).toContain('already');
    expect(page.textContent).toContain('Rejected');
    expect(button('Approve')).toBeUndefined();
  });
});

describe('ReviewPage approving an amount', () => {
  let fixture: ComponentFixture<ReviewPage>;
  let http: HttpTestingController;
  let page: HTMLElement;

  beforeEach(async () => {
    vi.useFakeTimers();
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    fixture = TestBed.createComponent(ReviewPage);
    http = TestBed.inject(HttpTestingController);
    page = fixture.nativeElement;
    fixture.componentRef.setInput('id', '7');
    fixture.detectChanges();
    http.expectOne('/api/claims/7').flush(claim('IN_REVIEW'));
    await settle();
  });

  afterEach(() => vi.useRealTimers());

  async function settle(milliseconds = 0) {
    await vi.advanceTimersByTimeAsync(milliseconds);
    fixture.detectChanges();
  }

  const input = () => page.querySelector<HTMLInputElement>('[data-field="amount"] input')!;
  const preview = () => page.querySelector('[data-testid="preview"]')?.textContent?.trim();

  async function type(value: string) {
    input().value = value;
    input().dispatchEvent(new Event('input'));
    await settle();
  }

  const quoteFor = (amount: string) => http.expectOne(`/api/claims/7/payout-quote?amount=${amount}`);

  const quote = (payable: number) => ({
    approved: 850.5,
    excess: 150,
    coverLimit: 10000,
    payable,
  });

  async function approve() {
    Array.from(page.querySelectorAll('button'))
      .find((button) => button.textContent!.trim() === 'Approve')!
      .click();
    await settle();
  }

  it('starts with the amount claimed and shows what it would pay', async () => {
    expect(input().value).toBe('850.5');

    await settle(300);
    quoteFor('850.5').flush(quote(700.5));
    await settle();

    expect(preview()).toBe('Excess €150.00, limit €10,000.00, customer receives €700.50');
  });

  it('asks again once the handler stops typing, and only for the last amount', async () => {
    await settle(300);
    quoteFor('850.5').flush(quote(700.5));

    await type('600');
    await settle(200);
    http.expectNone((request) => request.url.includes('payout-quote'));
    await settle(100);
    const stale = quoteFor('600');
    await type('700');

    expect(stale.cancelled).toBe(true);
    expect(preview()).toBe('');
    await settle(300);
    quoteFor('700').flush(quote(550));
    await settle();
    expect(preview()).toContain('€550.00');
  });

  it('says when an amount is within the excess', async () => {
    await type('100');
    await settle(300);
    quoteFor('100').flush(quote(0));
    await settle();

    expect(preview()).toBe('The amount is within the excess: there is nothing to pay.');
  });

  it('still lets the handler approve when the payout cannot be shown', async () => {
    await settle(300);
    quoteFor('850.5').flush('', { status: 503, statusText: 'Service Unavailable' });
    await settle();

    expect(preview()).toBe("The payout can't be shown right now. You can still approve.");
    await approve();
    http.expectOne('/api/claims/7/decision');
  });

  it('tries again while the payout cannot be shown, until it can', async () => {
    await settle(300);
    quoteFor('850.5').flush('', { status: 503, statusText: 'Service Unavailable' });

    await settle(5000);
    quoteFor('850.5').flush(quote(700.5));
    await settle();

    expect(preview()).toContain('€700.50');
    await settle(30_000);
    http.expectNone((request) => request.url.includes('payout-quote'));
  });

  it('stops asking once the claim is decided', async () => {
    await settle(300);
    quoteFor('850.5').flush('', { status: 503, statusText: 'Service Unavailable' });
    await approve();
    http.expectOne('/api/claims/7/decision').flush(claim('APPROVED'));

    await settle(30_000);

    http.expectNone((request) => request.url.includes('payout-quote'));
  });

  it('approves the amount in the box', async () => {
    await type('600');
    await approve();

    const request = http.expectOne('/api/claims/7/decision').request;
    expect(request.body).toEqual({ outcome: 'APPROVED', note: '', amount: 600 });
  });

  it.each(['850.51', '0', '600.005', ''])('does not approve "%s"', async (amount) => {
    await type(amount);
    await approve();
    await settle(300);

    http.expectNone('/api/claims/7/decision');
    http.expectNone((request) => request.url.includes('payout-quote'));
    expect(page.querySelector('[data-field="amount"] .error')?.textContent).toContain(
      'no more than the €850.50 claimed',
    );
  });
});

describe('ReviewPage and claims that are not in review', () => {
  let fixture: ComponentFixture<ReviewPage>;
  let http: HttpTestingController;

  async function settle(milliseconds = 0) {
    await vi.advanceTimersByTimeAsync(milliseconds);
    fixture.detectChanges();
  }

  async function open(status: ClaimStatus) {
    vi.useFakeTimers();
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    fixture = TestBed.createComponent(ReviewPage);
    http = TestBed.inject(HttpTestingController);
    fixture.componentRef.setInput('id', '7');
    fixture.detectChanges();
    http.expectOne('/api/claims/7').flush(claim(status));
    await settle(1000);
  }

  afterEach(() => vi.useRealTimers());

  const quotes = () => http.match((request) => request.url.includes('payout-quote'));

  it.each<ClaimStatus>(['SUBMITTED', 'NEEDS_INFO', 'REJECTED', 'PAID'])(
    'asks for no payout when %s',
    async (status) => {
      await open(status);

      expect(quotes()).toHaveLength(0);
    },
  );

  it('asks once the review starts', async () => {
    await open('SUBMITTED');
    const page = fixture.nativeElement as HTMLElement;

    Array.from(page.querySelectorAll('button'))
      .find((button) => button.textContent!.trim() === 'Start review')!
      .click();
    http.expectOne('/api/claims/7/start-review').flush(claim('IN_REVIEW'));
    await settle();
    await settle(300);

    expect(quotes()).toHaveLength(1);
  });
});
