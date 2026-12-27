import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { QueuePage } from './queue';

describe('QueuePage', () => {
  it('shows each claim with its status and how long it has been waiting', async () => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const fixture = TestBed.createComponent(QueuePage);
    fixture.detectChanges();
    const threeDaysAgo = new Date(Date.now() - 3 * 86_400_000 - 60_000).toISOString();
    TestBed.inject(HttpTestingController)
      .expectOne('/api/claims')
      .flush([
        {
          id: 7,
          reference: 'CD-000007',
          status: 'SUBMITTED',
          incidentDate: '2026-03-01',
          claimedAmount: 850.5,
          createdAt: threeDaysAgo,
        },
      ]);
    await fixture.whenStable();

    const row = (fixture.nativeElement as HTMLElement).querySelector('tbody tr')!;
    expect(row.textContent).toContain('CD-000007');
    expect(row.textContent).toContain('Submitted');
    expect(row.textContent).toContain('3 days');
  });
});
