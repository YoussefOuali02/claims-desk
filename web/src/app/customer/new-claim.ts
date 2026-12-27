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
import { FILE_LIMITS, overLimits } from '../core/files';
import { Problem, problemOf } from '../core/problem';

/** Today as the date input writes it, in the visitor's own time zone. */
function today(): string {
  const now = new Date();
  return new Date(now.getTime() - now.getTimezoneOffset() * 60_000).toISOString().slice(0, 10);
}

function notInFuture(control: AbstractControl<string>): ValidationErrors | null {
  return control.value > today() ? { future: true } : null;
}

type Field = 'policyId' | 'incidentDate' | 'description' | 'claimedAmount';

@Component({
  selector: 'app-new-claim',
  imports: [ReactiveFormsModule, RouterLink],
  template: `
    <h1>File a claim</h1>
    <form class="card" [formGroup]="form" (ngSubmit)="submit()" novalidate>
      <label data-field="policyId"
        >Policy
        <select formControlName="policyId">
          @for (policy of policies.hasValue() ? policies.value() : []; track policy.id) {
            <option [ngValue]="policy.id">{{ policy.number }} · {{ policy.address }}</option>
          }
        </select>
        @if (errorFor('policyId'); as message) {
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
  protected readonly maxDate = today();
  protected readonly form = inject(FormBuilder).group({
    policyId: [null as number | null, Validators.required],
    incidentDate: ['', [Validators.required, notInFuture]],
    description: ['', [Validators.required, Validators.minLength(10), Validators.maxLength(2000)]],
    claimedAmount: [null as number | null, [Validators.required, Validators.min(0.01)]],
  });
  // Most people have one policy, so it is chosen for them.
  protected readonly policies = rxResource({
    stream: () =>
      this.api
        .policies()
        .pipe(tap((list) => this.form.controls.policyId.setValue(list[0]?.id ?? null))),
  });
  protected readonly sending = signal(false);
  protected readonly failure = signal<Problem | null>(null);
  private readonly submitted = signal(false);
  private files: File[] = [];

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
    this.sending.set(true);
    this.api
      .fileClaim(
        {
          policyId: value.policyId!,
          incidentDate: value.incidentDate!,
          description: value.description!,
          claimedAmount: value.claimedAmount!,
        },
        this.files,
      )
      .subscribe({
        next: (claim) => this.router.navigate(['/claims', claim.summary.id]),
        error: (error: HttpErrorResponse) => {
          this.failure.set(problemOf(error));
          this.sending.set(false);
        },
      });
  }
}
