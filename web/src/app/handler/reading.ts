import { CurrencyPipe, DatePipe, DecimalPipe } from '@angular/common';
import { HttpErrorResponse } from '@angular/common/http';
import { Component, inject, input, signal } from '@angular/core';
import { takeUntilDestroyed, toObservable } from '@angular/core/rxjs-interop';
import {
  Subject,
  combineLatest,
  repeat,
  retry,
  startWith,
  switchMap,
  takeWhile,
  tap,
  timer,
} from 'rxjs';
import { ApiService } from '../core/api.service';
import { FileFacts, Reading, ReadingResult } from '../core/models';
import { problemOf } from '../core/problem';

const AGAIN_AFTER_MS = 3000;
// A request can be lost, so after this long the handler may ask again.
const LATE_AFTER_MS = 3 * 60_000;

const VERDICTS: Record<ReadingResult['verdict'], string> = {
  APPROVE: 'Approve',
  REJECT: 'Reject',
  ASK_FOR_MORE: 'Ask for more',
};

const KINDS: Record<FileFacts['kind'], string> = {
  DAMAGE_PHOTO: 'Damage photo',
  REPAIR_QUOTE: 'Repair quote',
  OTHER: 'Other document',
  UNREADABLE: 'Unreadable',
};

/** What the AI service made of a claim. Advice for the handler; it changes nothing by itself. */
@Component({
  selector: 'app-reading',
  imports: [CurrencyPipe, DatePipe, DecimalPipe],
  template: `
    <div class="head">
      <h2>AI reading</h2>
      @if (!decided() && reading(); as reading) {
        @if (reading.status !== 'WAITING' || late()) {
          <button type="button" class="quiet" [disabled]="asking()" (click)="readAgain()">
            {{ reading.status === 'NONE' ? 'Read this claim' : 'Read again' }}
          </button>
        }
      }
    </div>

    @if (problem()) {
      <p class="error" role="alert">{{ problem() }}</p>
    }

    @if (reading(); as reading) {
      <div class="card" aria-live="polite">
        @switch (reading.status) {
          @case ('WAITING') {
            <p>Reading the files…</p>
            @if (late()) {
              <p class="source">This is taking longer than usual. You can wait, or ask again.</p>
            }
          }
          @case ('NONE') {
            <p>This claim has not been read.</p>
          }
          @case ('OFF') {
            <p>AI reading is off.</p>
          }
          @case ('FAILED') {
            <p>The claim could not be read. {{ reading.failure }}</p>
          }
          @case ('DONE') {
            @if (reading.result; as result) {
              @if (result.model === 'fake') {
                <p class="sample">Sample reading, no AI: every value below is made up.</p>
              }
              <p class="verdict">
                Suggests: <strong>{{ verdicts[result.verdict] }}</strong>
              </p>
              @if (result.verdict === 'APPROVE' && result.flags.length) {
                <p class="open-checks">
                  Approval is suggested, but the checks below are still open.
                </p>
              }
              <p>{{ result.reason }}</p>
              @if (result.ask) {
                <p><strong>Ask for:</strong> {{ result.ask }}</p>
              }
              <p>
                <strong>Policy {{ result.clause.number }}.</strong> {{ result.clause.text }}
              </p>

              @if (result.flags.length) {
                <h3>Checks</h3>
                <ul class="flags">
                  @for (flag of result.flags; track $index) {
                    <li>
                      {{ flag.detail }}
                      @if (flag.fileId !== null) {
                        <span class="source">({{ fileName(flag.fileId) }})</span>
                      }
                    </li>
                  }
                </ul>
              }

              <h3>What the files show</h3>
              <ul>
                @for (file of result.files; track file.fileId) {
                  <li>
                    <strong>{{ fileName(file.fileId) }}</strong>: {{ kinds[file.kind] }}.
                    @if (file.quoteTotal !== null) {
                      Total
                      @if (file.currency === 'EUR') {
                        {{ file.quoteTotal | currency: 'EUR' }}.
                      } @else {
                        {{ file.quoteTotal | number: '1.2-2' }} {{ file.currency }}.
                      }
                    }
                    @if (file.quoteDate) {
                      Dated {{ file.quoteDate | date: 'mediumDate' }}.
                    }
                    {{ file.summary }}
                    @if (file.pagesRead < file.pagesTotal) {
                      <span class="source"
                        >Only the first {{ file.pagesRead }} of {{ file.pagesTotal }} pages were
                        read.</span
                      >
                    }
                  </li>
                }
              </ul>

              <p class="source">
                Read by {{ result.model }}, asked {{ reading.requestedAt | date: 'medium' }}. A
                suggestion only: the decision is yours.
              </p>
            }
          }
        }
      </div>
    }
  `,
  styles: `
    h2 {
      margin: 0;
    }
    h3 {
      font-size: 1rem;
      margin: 1rem 0 0.25rem;
    }
    ul {
      margin: 0;
      padding-left: 1.25rem;
    }
    .head {
      display: flex;
      justify-content: space-between;
      align-items: center;
      gap: 1rem;
      margin: 1.5rem 0 0.5rem;
    }
    .verdict {
      font-size: 1.1rem;
    }
    .flags {
      color: #8a4b00;
    }
    .open-checks {
      color: #8a4b00;
      font-weight: 600;
    }
    .source {
      color: var(--muted);
      font-size: 0.9rem;
    }
    .sample {
      color: #8a4b00;
      font-weight: 600;
    }
  `,
})
export class ReadingPanel {
  private readonly api = inject(ApiService);
  readonly claimId = input.required<string>();
  readonly files = input.required<{ id: number; name: string }[]>();
  readonly decided = input.required<boolean>();

  protected readonly verdicts = VERDICTS;
  protected readonly kinds = KINDS;
  protected readonly reading = signal<Reading | undefined>(undefined);
  protected readonly problem = signal('');
  protected readonly asking = signal(false);
  protected readonly late = signal(false);
  private readonly refresh = new Subject<void>();

  constructor() {
    combineLatest([toObservable(this.claimId), this.refresh.pipe(startWith(undefined))])
      .pipe(
        // Ask now, then every few seconds for as long as the answer is still being worked out.
        switchMap(([id]) =>
          this.api.reading(id).pipe(
            tap({ error: () => this.problem.set('The AI reading could not be loaded.') }),
            retry({ delay: () => timer(AGAIN_AFTER_MS) }),
            repeat({ delay: AGAIN_AFTER_MS }),
            takeWhile((reading) => reading.status === 'WAITING', true),
          ),
        ),
        takeUntilDestroyed(),
      )
      .subscribe((reading) => {
        this.problem.set('');
        this.reading.set(reading);
        this.late.set(
          reading.status === 'WAITING' &&
            Date.now() - Date.parse(reading.requestedAt ?? '') > LATE_AFTER_MS,
        );
      });
  }

  protected readAgain(): void {
    this.asking.set(true);
    this.problem.set('');
    this.api.readAgain(this.claimId()).subscribe({
      next: () => {
        this.asking.set(false);
        this.refresh.next();
      },
      error: (error: HttpErrorResponse) => {
        this.asking.set(false);
        this.problem.set(problemOf(error).detail);
      },
    });
  }

  protected fileName(id: number): string {
    return this.files().find((file) => file.id === id)?.name ?? 'a file';
  }
}
