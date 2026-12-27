import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { ClaimListPage } from './claim-list';

describe('ClaimListPage', () => {
  it('says so when the claims cannot be loaded', async () => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const fixture = TestBed.createComponent(ClaimListPage);
    fixture.detectChanges();
    TestBed.inject(HttpTestingController)
      .expectOne('/api/claims')
      .flush('', { status: 500, statusText: 'Server Error' });
    await fixture.whenStable();

    const page: HTMLElement = fixture.nativeElement;
    expect(page.querySelector('[role="alert"]')?.textContent).toContain('could not be loaded');
    expect(page.textContent).not.toContain('Loading');
  });
});
