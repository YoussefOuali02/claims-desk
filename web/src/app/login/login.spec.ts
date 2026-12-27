import { TestBed } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { Router, provideRouter } from '@angular/router';
import { vi } from 'vitest';
import { ClaimDraft } from '../customer/claim-draft';
import { LoginPage } from './login';

describe('LoginPage', () => {
  async function signIn(username: string) {
    const fixture = TestBed.createComponent(LoginPage);
    const http = TestBed.inject(HttpTestingController);
    const navigate = vi.spyOn(TestBed.inject(Router), 'navigateByUrl').mockResolvedValue(true);
    fixture.detectChanges();
    const page: HTMLElement = fixture.nativeElement;
    for (const [field, value] of [
      ['username', username],
      ['password', 'test-only'],
    ]) {
      const input = page.querySelector<HTMLInputElement>(`[formControlName="${field}"]`)!;
      input.value = value;
      input.dispatchEvent(new Event('input'));
    }
    page.querySelector('form')!.dispatchEvent(new Event('submit'));
    http.expectOne('/api/auth/me').flush('', { status: 401, statusText: 'Unauthorized' });
    http.expectOne('/api/auth/login').flush({ username, role: 'CUSTOMER' });
    await fixture.whenStable();
    return navigate;
  }

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    TestBed.inject(ClaimDraft).keep('amira', {
      values: {
        policyNumber: 'HOME-1001',
        incidentDate: '',
        description: 'A leak',
        claimedAmount: 1,
      },
      hadFiles: false,
    });
  });

  it('goes back to the claim that was being written', async () => {
    expect(await signIn('amira')).toHaveBeenCalledWith('/claims/new');
  });

  it('goes to their claims for anyone else', async () => {
    expect(await signIn('karim')).toHaveBeenCalledWith('/claims');
  });
});
