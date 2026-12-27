import { CurrencyPipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, signal } from '@angular/core';
import { rxResource } from '@angular/core/rxjs-interop';
import {
  AbstractControl,
  FormBuilder,
  ReactiveFormsModule,
  ValidationErrors,
  Validators,
} from '@angular/forms';
import { Router, RouterLink } from '@angular/router';
import { tap } from 'rxjs';
import { ApiService } from '../core/api.service';
import { AuthService } from '../core/auth.service';
import { FILE_LIMITS, overLimits } from '../core/files';
import { Policy } from '../core/models';
import { Problem, problemOf } from '../core/problem';
import { ClaimDraft } from './claim-draft';

/** Today as the date input writes it, in the visitor's own time zone. */
function today(): string {
  const now = new Date();
  return new Date(now.getTime() - now.getTimezoneOffset() * 60_000).toISOString().slice(0, 10);
}

function notInFuture(control: AbstractControl<string>): ValidationErrors | null {
  return control.value > today() ? { future: true } : null;
}

function wholeCents(control: AbstractControl<number | null>): ValidationErrors | null {
  const amount = control.value;
  return amount !== null && amount > 0 && !/^\d+(\.\d{1,2})?$/.test(String(amount))
    ? { cents: true }
    : null;
}

type Field = 'policyNumber' | 'incidentDate' | 'description' | 'claimedAmount';

@Component({
  selector: 'app-new-claim',
  imports: [CurrencyPipe, ReactiveFormsModule, RouterLink],
  template: `
    <h1>File a claim</h1>
    <form class="card" [formGroup]="form" (ngSubmit)="submit()" novalidate>
      @if (draft) {
        <p role="status">
          You were signed out, so your claim was not sent. What you typed is still here.
          @if (draft.hadFiles) {
            Choose your files again.
          }
        </p>
      }
      <label data-field="policyNumber"
        >Policy
        <select formControlName="policyNumber">
          @for (policy of policies.hasValue() ? policies.value() : []; track policy.number) {
            <option [ngValue]="policy.number">{{ policy.number }} · {{ policy.address }}</option>
          }
        </select>
        <!-- Always there, so the form does not move under the pointer when the policy arrives. -->
        <span class="hint">
          @if (chosen(); as policy) {
            Excess {{ policy.excess | currency: 'EUR' }}, cover up to
            {{ policy.coverLimit | currency: 'EUR' }}
          }
        </span>
        @if (errorFor('policyNumber'); as message) {
          <span class="error">{{ message }}</span>
        }
      </label>

      <label data-field="incidentDate"
        >When did it happen?
        <input type="date" formControlName="incidentDate" [max]="maxDate" />
        @if (errorFor('incidentDate'); as message) {
          <span class="error">{{ message }}</span>
        }
      </label>

      <label data-field="description"
        >What happened?
        <textarea formControlName="description" rows="4"></textarea>
        @if (errorFor('description'); as message) {
          <span class="error">{{ message }}</span>
        }
      </label>

      <label data-field="claimedAmount"
        >Amount claimed (EUR)
        <input type="number" step="0.01" formControlName="claimedAmount" />
        @if (errorFor('claimedAmount'); as message) {
          <span class="error">{{ message }}</span>
        }
      </label>

      <label data-field="files"
        >Photos or repair quote (JPEG, PNG or PDF, up to 5 files of 10 MB)
        <input
          type="file"
          multiple
          accept="image/jpeg,image/png,application/pdf"
          (change)="choose($event)"
        />
        @if (errorFor('files'); as message) {
          <span class="error">{{ message }}</span>
        }
      </label>

      @if (policies.error()) {
        <p class="error" role="alert">Your policies could not be loaded. Reload the page.</p>
      }
      @if (failure() && !failure()!.field) {
        <p class="error" role="alert">{{ failure()!.detail }}</p>
      }
      <div class="actions">
        <button type="submit" [disabled]="sending() || !!policies.error()">
          {{ sending() ? 'Sending…' : 'Send claim' }}
        </button>
        <a routerLink="/claims">Cancel</a>
      </div>
    </form>
  `,
})
export class NewClaimPage {
  private readonly api = inject(ApiService);
  private readonly router = inject(Router);
  private readonly auth = inject(AuthService);
  private readonly drafts = inject(ClaimDraft);
  protected readonly draft = this.drafts.take(this.auth.user()?.username);
  protected readonly maxDate = today();
  protected readonly form = inject(FormBuilder).group({
    policyNumber: [null as string | null, Validators.required],
    incidentDate: ['', [Validators.required, notInFuture]],
    description: ['', [Validators.required, Validators.minLength(10), Validators.maxLength(2000)]],
    claimedAmount: [null as number | null, [Validators.required, Validators.min(0.01), wholeCents]],
  });
  // Most people have one policy, so it is chosen for them.
  protected readonly policies = rxResource({
    stream: () =>
      this.api
        .policies()
        .pipe(
          tap((list) =>
            this.form.controls.policyNumber.setValue(
              this.draft?.values.policyNumber ?? list[0]?.number ?? null,
            ),
          ),
        ),
  });
  protected readonly sending = signal(false);
  protected readonly failure = signal<Problem | null>(null);
  private readonly submitted = signal(false);
  private files: File[] = [];

  constructor() {
    if (this.draft) {
      this.form.patchValue(this.draft.values);
    }
  }

  protected chosen(): Policy | undefined {
    const number = this.form.controls.policyNumber.value;
    return this.policies.hasValue()
      ? this.policies.value().find((policy) => policy.number === number)
      : undefined;
  }

  protected choose(event: Event): void {
    this.files = Array.from((event.target as HTMLInputElement).files ?? []);
    this.failure.set(overLimits(this.files) ? { detail: FILE_LIMITS, field: 'files' } : null);
  }

  protected errorFor(field: Field | 'files'): string | null {
    const server = this.failure();
    if (server?.field === field) {
      return server.detail;
    }
    if (field === 'files' || !this.submitted()) {
      return null;
    }
    const errors = this.form.controls[field].errors;
    if (!errors) return null;
    if (errors['future']) return 'The date cannot be in the future';
    if (errors['minlength']) return 'Write at least 10 characters';
    if (errors['maxlength']) return 'Keep it under 2000 characters';
    if (errors['min']) return 'The amount must be more than zero';
    if (errors['cents']) return 'Use at most two decimals, like 850.50';
    return 'This field is required';
  }

  protected submit(): void {
    this.submitted.set(true);
    const tooBig = overLimits(this.files);
    this.failure.set(tooBig ? { detail: FILE_LIMITS, field: 'files' } : null);
    if (tooBig || this.form.invalid || this.sending()) {
      return;
    }
    const value = this.form.getRawValue();
    // Read now: by the time a refusal for an expired session arrives, nobody is signed in.
    const owner = this.auth.user()?.username;
    this.sending.set(true);
    this.api
      .fileClaim(
        {
          policyNumber: value.policyNumber!,
          incidentDate: value.incidentDate!,
          description: value.description!,
          claimedAmount: value.claimedAmount!,
        },
        this.files,
      )
      .subscribe({
        next: (claim) => this.router.navigate(['/claims', claim.summary.id]),
        error: (error: HttpErrorResponse) => {
          if (error.status === 401 && owner) {
            this.drafts.keep(owner, { values: value, hadFiles: this.files.length > 0 });
          }
          this.failure.set(problemOf(error));
          this.sending.set(false);
        },
      });
  }
}
