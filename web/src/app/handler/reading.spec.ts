import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { vi } from 'vitest';
import { Reading, ReadingResult } from '../core/models';
import { ReadingPanel } from './reading';

const URL = '/api/claims/7/reading';

function result(changes: Partial<ReadingResult> = {}): ReadingResult {
  return {
    verdict: 'ASK_FOR_MORE',
    reason: 'The claim is above €500 and has no quote.',
    ask: 'A written repair quote.',
    clause: { number: '4.3', text: 'Quote for larger claims. A claim above €500 needs a quote.' },
    damageType: 'WATER',
    model: 'claude-opus-5-6',
    files: [
      {
        fileId: 1,
        kind: 'DAMAGE_PHOTO',
        damageType: 'WATER',
        summary: 'A wet cabinet under a sink.',
        quoteTotal: null,
        currency: null,
        quoteDate: null,
        pagesRead: 1,
        pagesTotal: 1,
      },
      {
        fileId: 2,
        kind: 'REPAIR_QUOTE',
        damageType: 'WATER',
        summary: 'A plumber’s quote.',
        quoteTotal: 350.5,
        currency: 'GBP',
        quoteDate: '2026-03-11',
        pagesRead: 10,
        pagesTotal: 14,
      },
    ],
    flags: [{ code: 'QUOTE_NOT_EUR', detail: 'Quote is in GBP, not euros', fileId: 2 }],
    ...changes,
  };
}

const reading = (status: Reading['status'], changes: Partial<Reading> = {}): Reading => ({
  status,
  requestedAt: '2026-03-12T10:00:00Z',
  failure: null,
  result: null,
  ...changes,
});

describe('ReadingPanel', () => {
  let fixture: ComponentFixture<ReadingPanel>;
  let http: HttpTestingController;
  let page: HTMLElement;

  beforeEach(() => vi.useFakeTimers());
  afterEach(() => vi.useRealTimers());

  function open(first: Reading, decided = false) {
    TestBed.configureTestingModule({
      providers: [provideHttpClient(), provideHttpClientTesting()],
    });
    fixture = TestBed.createComponent(ReadingPanel);
    http = TestBed.inject(HttpTestingController);
    page = fixture.nativeElement;
    fixture.componentRef.setInput('claimId', '7');
    fixture.componentRef.setInput('decided', decided);
    fixture.componentRef.setInput('files', [
      { id: 1, name: 'leak.jpg' },
      { id: 2, name: 'quote.pdf' },
    ]);
    fixture.detectChanges();
    answer(first);
  }

  function answer(value: Reading) {
    vi.advanceTimersByTime(0);
    http.expectOne(URL).flush(value);
    fixture.detectChanges();
  }

  function wait(milliseconds: number) {
    vi.advanceTimersByTime(milliseconds);
    fixture.detectChanges();
  }

  const button = () => page.querySelector('button');
  const text = () => page.textContent!.replace(/\s+/g, ' ');

  it('shows that it is waiting and asks again after 3 seconds', () => {
    vi.setSystemTime(new Date('2026-03-12T10:00:00Z')); // just asked
    open(reading('WAITING'));
    expect(text()).toContain('Reading the files');
    expect(button()).toBeNull();

    wait(2999);
    http.expectNone(URL);
    wait(1);
    answer(reading('DONE', { result: result() }));

    expect(text()).toContain('Ask for more');
    wait(10_000);
    http.expectNone(URL);
  });

  it('offers to read again when a reading has waited more than 3 minutes', () => {
    vi.setSystemTime(new Date('2026-03-12T10:02:59Z'));
    open(reading('WAITING'));
    expect(button()).toBeNull();

    wait(3000);
    answer(reading('WAITING'));

    expect(text()).toContain('longer than usual');
    expect(button()!.textContent).toContain('Read again');
    button()!.click();
    http
      .expectOne({ method: 'POST', url: URL })
      .flush(null, { status: 202, statusText: 'Accepted' });
    answer(reading('WAITING', { requestedAt: new Date().toISOString() }));
    expect(button()).toBeNull();
  });

  it('shows the verdict, the facts with their file names, the flags and the clause', () => {
    open(reading('DONE', { result: result() }));

    expect(text()).toContain('Ask for more');
    expect(text()).toContain('The claim is above €500 and has no quote.');
    expect(text()).toContain('A written repair quote.');
    expect(text()).toContain('4.3');
    expect(text()).toContain('A claim above €500 needs a quote.');
    expect(text()).toContain('Quote is in GBP, not euros');
    expect(text()).toContain('leak.jpg');
    expect(text()).toContain('A wet cabinet under a sink.');
    expect(text()).toContain('350.50 GBP');
    expect(text()).toContain('Mar 11, 2026');
    expect(text()).toContain('first 10 of 14 pages');
    expect(text()).not.toContain('Sample reading');
  });

  const WARNING = 'Approval is suggested, but the checks below are still open.';

  it('warns when approval is suggested with checks still open', () => {
    open(reading('DONE', { result: result({ verdict: 'APPROVE' }) }));

    expect(text()).toContain(WARNING);
  });

  it.each([
    ['approval with every check passed', result({ verdict: 'APPROVE', flags: [] })],
    ['another suggestion with checks open', result({ verdict: 'ASK_FOR_MORE' })],
  ])('has no such warning for %s', (_, read) => {
    open(reading('DONE', { result: read }));

    expect(text()).not.toContain(WARNING);
  });

  it('shows the reason and offers to read again when the reading failed', () => {
    open(reading('FAILED', { failure: 'The model declined to read this claim.' }));
    expect(text()).toContain('The model declined to read this claim.');

    button()!.click();
    http
      .expectOne({ method: 'POST', url: URL })
      .flush(null, { status: 202, statusText: 'Accepted' });
    answer(reading('WAITING'));

    expect(text()).toContain('Reading the files');
  });

  it('says when AI reading is off', () => {
    open(reading('OFF'));

    expect(text()).toContain('AI reading is off');
  });

  it('offers to read a claim that was never read', () => {
    open(reading('NONE'));

    expect(button()!.textContent).toContain('Read this claim');
  });

  it('offers no new reading once the claim is decided', () => {
    open(reading('DONE', { result: result() }), true);

    expect(button()).toBeNull();
  });

  it('marks a reading made without a model', () => {
    open(reading('DONE', { result: result({ model: 'fake' }) }));

    expect(text()).toContain('Sample reading, no AI');
  });

  it('keeps trying when the reading cannot be loaded', () => {
    open(reading('WAITING'));
    wait(3000);
    http.expectOne(URL).flush(null, { status: 502, statusText: 'Bad Gateway' });
    fixture.detectChanges();
    expect(text()).toContain('could not be loaded');

    wait(3000);
    answer(reading('OFF'));

    expect(text()).not.toContain('could not be loaded');
  });

  it('stops asking when the page closes', () => {
    open(reading('WAITING'));

    fixture.destroy();
    wait(10_000);

    http.expectNone(URL);
  });
});
