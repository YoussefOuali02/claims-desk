import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { NewClaimPage } from './new-claim';

describe('NewClaimPage', () => {
  let fixture: ComponentFixture<NewClaimPage>;
  let http: HttpTestingController;
  let page: HTMLElement;

  beforeEach(async () => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    fixture = TestBed.createComponent(NewClaimPage);
    http = TestBed.inject(HttpTestingController);
    page = fixture.nativeElement;
    fixture.detectChanges();
    http
      .expectOne('/api/policies')
      .flush([
        {
          id: 1,
          number: 'HOME-1001',
          address: '12 Jasmine Street',
          startDate: '2026-01-01',
          endDate: '2028-01-01',
        },
      ]);
    await fixture.whenStable();
  });

  function type(field: string, value: string) {
    const input = page.querySelector<HTMLInputElement>(
      `[data-field="${field}"] input, [data-field="${field}"] textarea`,
    )!;
    input.value = value;
    input.dispatchEvent(new Event('input'));
  }

  function fill(
    values: Partial<Record<'incidentDate' | 'description' | 'claimedAmount', string>> = {},
  ) {
    type('incidentDate', values.incidentDate ?? '2026-03-01');
    type('description', values.description ?? 'Water leak under the kitchen sink.');
    type('claimedAmount', values.claimedAmount ?? '850.5');
  }

  async function submit() {
    page.querySelector('form')!.dispatchEvent(new Event('submit'));
    await fixture.whenStable();
  }

  const error = (field: string) =>
    page.querySelector(`[data-field="${field}"] .error`)?.textContent?.trim();

  it('does not send a claim dated in the future', async () => {
    fill({ incidentDate: '2999-01-01' });
    await submit();

    http.expectNone('/api/claims');
    expect(error('incidentDate')).toContain('future');
  });

  it('does not send a description of 9 characters', async () => {
    fill({ description: '123456789' });
    await submit();

    http.expectNone('/api/claims');
    expect(error('description')).toContain('10');
  });

  it("shows the server's message under the field it names", async () => {
    fill();
    await submit();
    http
      .expectOne('/api/claims')
      .flush(
        { detail: 'The incident date is outside the policy period', field: 'incidentDate' },
        { status: 400, statusText: 'Bad Request' },
      );
    await fixture.whenStable();

    expect(error('incidentDate')).toBe('The incident date is outside the policy period');
  });

  it('disables the button while the claim is being sent', async () => {
    fill();
    await submit();

    expect(page.querySelector<HTMLButtonElement>('button[type="submit"]')!.disabled).toBe(true);
    http.expectOne('/api/claims');
  });
});
