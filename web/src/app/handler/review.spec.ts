import { ComponentFixture, TestBed } from '@angular/core/testing';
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
