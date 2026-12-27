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

  async function open() {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const fixture = TestBed.createComponent(QueuePage);
    fixture.detectChanges();
    return { fixture, request: TestBed.inject(HttpTestingController).expectOne('/api/claims') };
  }

  it('puts claims that need the handler first and shows no waiting time for decided ones', async () => {
    const { fixture, request } = await open();
    const old = new Date(Date.now() - 30 * 86_400_000).toISOString();
    const claim = (id: number, status: string) => ({
      id,
      status,
      reference: `CD-00000${id}`,
      incidentDate: '2026-03-01',
      claimedAmount: 10,
      createdAt: old,
    });
    request.flush([
      claim(1, 'APPROVED'),
      claim(2, 'NEEDS_INFO'),
      claim(3, 'SUBMITTED'),
      claim(4, 'IN_REVIEW'),
    ]);
    await fixture.whenStable();

    const rows = Array.from((fixture.nativeElement as HTMLElement).querySelectorAll('tbody tr'));
    expect(rows.map((row) => row.querySelector('a')!.textContent)).toEqual([
      'CD-000003',
      'CD-000004',
      'CD-000002',
      'CD-000001',
    ]);
    expect(rows[0].textContent).toContain('30 days');
    expect(rows[3].textContent).not.toContain('30 days');
  });

  it('says so when the queue cannot be loaded', async () => {
    const { fixture, request } = await open();
    request.flush('', { status: 500, statusText: 'Server Error' });
    await fixture.whenStable();

    const page: HTMLElement = fixture.nativeElement;
    expect(page.querySelector('[role="alert"]')?.textContent).toContain('could not be loaded');
  });
});
