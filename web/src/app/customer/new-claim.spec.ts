import { ComponentFixture, TestBed } from '@angular/core/testing';
import { provideHttpClient, withInterceptors } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { AuthService } from '../core/auth.service';
import { sessionInterceptor } from '../core/session.interceptor';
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
    http.expectOne('/api/policies').flush([
      {
        number: 'HOME-1001',
        address: '12 Jasmine Street',
        startDate: '2026-01-01',
        endDate: '2028-01-01',
        excess: 150,
        coverLimit: 10000,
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

  it("shows the chosen policy's excess and limit", () => {
    expect(page.querySelector('[data-field="policyNumber"] .hint')?.textContent?.trim()).toBe(
      'Excess €150.00, cover up to €10,000.00',
    );
  });

  it('files against the policy number', async () => {
    fill();
    await submit();

    const body = http.expectOne('/api/claims').request.body as FormData;
    const claim = JSON.parse(await (body.get('claim') as Blob).text());
    expect(claim.policyNumber).toBe('HOME-1001');
  });

  it('does not send a claim dated in the future', async () => {
    fill({ incidentDate: '2999-01-01' });
    await submit();

    http.expectNone('/api/claims');
    expect(error('incidentDate')).toContain('future');
  });

  it('says plainly that an amount takes at most two decimals', async () => {
    fill({ claimedAmount: '850.505' });
    await submit();

    http.expectNone('/api/claims');
    expect(error('claimedAmount')).toBe('Use at most two decimals, like 850.50');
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

  function attach(files: File[]) {
    const input = page.querySelector<HTMLInputElement>('[data-field="files"] input')!;
    Object.defineProperty(input, 'files', { value: files, configurable: true });
    input.dispatchEvent(new Event('change'));
  }

  const photo = (name: string, megabytes = 0) =>
    new File([new Uint8Array(megabytes * 1024 * 1024)], name);

  it.each([
    ['six files', Array.from({ length: 6 }, (_, i) => photo(`${i}.jpg`))],
    ['a file over 10 MB', [photo('huge.jpg', 11)]],
  ])('refuses %s before uploading anything', async (_, files) => {
    fill();
    attach(files);
    await submit();

    http.expectNone('/api/claims');
    expect(error('files')).toBe('Attach at most 5 files of up to 10 MB each');
  });

  it('disables the button while the claim is being sent', async () => {
    fill();
    await submit();

    expect(page.querySelector<HTMLButtonElement>('button[type="submit"]')!.disabled).toBe(true);
    http.expectOne('/api/claims');
  });
});

describe('NewClaimPage while the policies are loading', () => {
  it('already holds the line for the excess and limit, so nothing moves when they arrive', () => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const fixture = TestBed.createComponent(NewClaimPage);
    fixture.detectChanges();
    const page: HTMLElement = fixture.nativeElement;

    expect(page.querySelector('[data-field="policyNumber"] .hint')).not.toBeNull();
  });
});

describe('NewClaimPage when the policies cannot be loaded', () => {
  it.each([500, 503])('says so and does not offer to send, after a %i', async (status) => {
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });
    const fixture = TestBed.createComponent(NewClaimPage);
    fixture.detectChanges();
    TestBed.inject(HttpTestingController)
      .expectOne('/api/policies')
      .flush('', { status, statusText: 'Server Error' });
    await fixture.whenStable();

    const page: HTMLElement = fixture.nativeElement;
    expect(page.querySelector('[role="alert"]')?.textContent).toContain('could not be loaded');
    expect(page.querySelector<HTMLButtonElement>('button[type="submit"]')!.disabled).toBe(true);
  });
});

describe('NewClaimPage when the session expires', () => {
  let http: HttpTestingController;

  const policy = (number: string) => ({
    number,
    address: '12 Jasmine Street',
    startDate: '2026-01-01',
    endDate: '2028-01-01',
    excess: 150,
    coverLimit: 10000,
  });

  beforeEach(() => {
    TestBed.configureTestingModule({
      providers: [
        // Where the interceptor sends someone whose session has ended.
        provideRouter([{ path: 'login', children: [] }]),
        provideHttpClient(withInterceptors([sessionInterceptor])),
        provideHttpClientTesting(),
      ],
    });
    http = TestBed.inject(HttpTestingController);
  });

  function signIn(username: string) {
    TestBed.inject(AuthService).current().subscribe();
    http.expectOne('/api/auth/me').flush({ username, role: 'CUSTOMER' });
  }

  async function open() {
    const fixture = TestBed.createComponent(NewClaimPage);
    fixture.detectChanges();
    http.expectOne('/api/policies').flush([policy('HOME-1001'), policy('HOME-1002')]);
    await fixture.whenStable();
    return fixture;
  }

  const field = (page: HTMLElement, name: string) =>
    page.querySelector<HTMLInputElement>(`[data-field="${name}"] :is(input, textarea, select)`)!;

  function set(page: HTMLElement, name: string, value: string, event = 'input') {
    const input = field(page, name);
    input.value = value;
    input.dispatchEvent(new Event(event));
  }

  async function sendAndBeSignedOut(files: File[] = []) {
    signIn('amira');
    const fixture = await open();
    const page: HTMLElement = fixture.nativeElement;
    const select = field(page, 'policyNumber') as unknown as HTMLSelectElement;
    select.selectedIndex = 1;
    select.dispatchEvent(new Event('change'));
    set(page, 'incidentDate', '2026-03-01');
    set(page, 'description', 'Water leak under the kitchen sink.');
    set(page, 'claimedAmount', '850.5');
    const chooser = page.querySelector<HTMLInputElement>('[data-field="files"] input')!;
    Object.defineProperty(chooser, 'files', { value: files, configurable: true });
    chooser.dispatchEvent(new Event('change'));
    page.querySelector('form')!.dispatchEvent(new Event('submit'));
    http.expectOne('/api/claims').flush('', { status: 401, statusText: 'Unauthorized' });
    await fixture.whenStable();
    fixture.destroy();
  }

  it('still has what was typed after signing in again', async () => {
    await sendAndBeSignedOut();

    signIn('amira');
    const page: HTMLElement = (await open()).nativeElement;

    expect((field(page, 'policyNumber') as unknown as HTMLSelectElement).selectedIndex).toBe(1);
    expect(field(page, 'incidentDate').value).toBe('2026-03-01');
    expect(field(page, 'description').value).toBe('Water leak under the kitchen sink.');
    expect(field(page, 'claimedAmount').value).toBe('850.5');
    expect(page.textContent).not.toContain('Choose your files again');
  });

  it('asks for the files again, which cannot be kept', async () => {
    await sendAndBeSignedOut([new File(['x'], 'leak.jpg')]);

    signIn('amira');
    const page: HTMLElement = (await open()).nativeElement;

    expect(page.textContent).toContain('Choose your files again');
  });

  it('shows none of it to someone else who signs in', async () => {
    await sendAndBeSignedOut();

    signIn('karim');
    const page: HTMLElement = (await open()).nativeElement;

    expect(field(page, 'description').value).toBe('');
  });
});
