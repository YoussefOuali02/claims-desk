import { Component, inject } from '@angular/core';
import { Router, RouterOutlet } from '@angular/router';
import { AuthService } from './core/auth.service';

@Component({
  imports: [RouterOutlet],
  selector: 'app-root',
  template: `
    <nav>
      <strong>Claims Desk</strong>
      @if (auth.user(); as user) {
        <span
          >{{ user.username }}
          <button type="button" class="quiet" (click)="signOut()">Sign out</button></span
        >
      }
    </nav>
    <main><router-outlet /></main>
  `,
})
export class App {
  protected readonly auth = inject(AuthService);
  private readonly router = inject(Router);

  protected signOut(): void {
    this.auth.logout().subscribe(() => this.router.navigateByUrl('/login'));
  }
}
