import { Routes } from '@angular/router';
import { authGuard } from './core/auth.guard';
import { ClaimDetailPage } from './customer/claim-detail';
import { ClaimListPage } from './customer/claim-list';
import { NewClaimPage } from './customer/new-claim';
import { QueuePage } from './handler/queue';
import { ReviewPage } from './handler/review';
import { LoginPage } from './login/login';

const customer = [authGuard('CUSTOMER')];
const handler = [authGuard('HANDLER')];

export const routes: Routes = [
  { path: 'login', component: LoginPage },
  { path: 'claims', component: ClaimListPage, canActivate: customer },
  { path: 'claims/new', component: NewClaimPage, canActivate: customer },
  { path: 'claims/:id', component: ClaimDetailPage, canActivate: customer },
  { path: 'queue', component: QueuePage, canActivate: handler },
  { path: 'queue/:id', component: ReviewPage, canActivate: handler },
  { path: '**', redirectTo: 'claims' },
];
