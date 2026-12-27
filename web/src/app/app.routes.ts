import { Routes } from '@angular/router';
import { authGuard } from './core/auth.guard';
import { ClaimDetailPage } from './customer/claim-detail';
import { ClaimListPage } from './customer/claim-list';
import { NewClaimPage } from './customer/new-claim';
import { LoginPage } from './login/login';

const customer = [authGuard('CUSTOMER')];

export const routes: Routes = [
  { path: 'login', component: LoginPage },
  { path: 'claims', component: ClaimListPage, canActivate: customer },
  { path: 'claims/new', component: NewClaimPage, canActivate: customer },
  { path: 'claims/:id', component: ClaimDetailPage, canActivate: customer },
  { path: '**', redirectTo: 'claims' },
];
