import { TestBed } from '@angular/core/testing';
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
