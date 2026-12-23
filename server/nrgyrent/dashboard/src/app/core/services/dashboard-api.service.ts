import { Injectable, inject } from '@angular/core';
import { HttpClient, HttpParams, HttpResponse } from '@angular/common/http';
import { Observable } from 'rxjs';
import {
  AmlChecksResponse,
  AutoAmlSession,
  AutoDelegationSession,
  CashflowCounts,
  DepositItem,
  DepositRetryOptionsResponse,
  FilterOption,
  ManualAdjustmentItem,
  OrderItem,
  OrdersPageResponse,
  OverviewResponse,
  PageResponse,
  ReferralPayoutItem,
  ReferralTreeNode,
  RetryDepositResponse,
  UserProfitItem,
  UsersCounts,
  UserWithoutReferral,
  WithdrawalItem,
} from '../models/dashboard.models';

export interface QueryWindow {
  fromUtc?: string | null;
  toUtc?: string | null;
  loginsOrGroups?: string[];
  firstName?: string;
  provider?: string;
  balanceType?: string;
  status?: string;
  exchangeProvider?: string;
  q?: string;
  sortBy?: string;
  sortDir?: 'asc' | 'desc';
  page?: number;
  size?: number;
}

@Injectable({ providedIn: 'root' })
export class DashboardApiService {
  private readonly http = inject(HttpClient);
  private readonly base = '/api/dashboard';

  getFilterOptions(q = '', limit = 500): Observable<FilterOption[]> {
    let params = new HttpParams().set('limit', String(limit));
    if (q.trim()) {
      params = params.set('q', q.trim());
    }
    return this.http.get<FilterOption[]>(`${this.base}/filters/options`, {
      params,
      withCredentials: true,
    });
  }

  getOverview(fromUtc?: string | null, toUtc?: string | null): Observable<OverviewResponse> {
    let params = new HttpParams();
    if (fromUtc) params = params.set('from', fromUtc);
    if (toUtc) params = params.set('to', toUtc);
    return this.http.get<OverviewResponse>(`${this.base}/overview`, {
      params,
      withCredentials: true,
    });
  }

  getOrders(window: QueryWindow): Observable<OrdersPageResponse> {
    return this.http.get<OrdersPageResponse>(`${this.base}/orders`, {
      params: this.buildParams(window),
      withCredentials: true,
    });
  }

  exportOrdersExcel(window: QueryWindow, tz?: string): Observable<HttpResponse<Blob>> {
    const resolvedTz = tz || Intl.DateTimeFormat().resolvedOptions().timeZone || 'UTC';
    const params = this.buildParams(window).set('tz', resolvedTz);
    return this.http.get(`${this.base}/orders/export`, {
      params,
      withCredentials: true,
      responseType: 'blob',
      observe: 'response',
    });
  }

  inspectOrder(q: string): Observable<OrderItem[]> {
    const params = new HttpParams().set('q', q.trim());
    return this.http.get<OrderItem[]>(`${this.base}/orders/inspect`, {
      params,
      withCredentials: true,
    });
  }

  getAutoDelegationSessions(): Observable<AutoDelegationSession[]> {
    return this.http.get<AutoDelegationSession[]>(`${this.base}/autodelegation/sessions`, {
      withCredentials: true,
    });
  }

  getCashflowCounts(window: QueryWindow): Observable<CashflowCounts> {
    return this.http.get<CashflowCounts>(`${this.base}/cashflow/counts`, {
      params: this.buildParams(window),
      withCredentials: true,
    });
  }

  getDeposits(window: QueryWindow): Observable<PageResponse<DepositItem>> {
    return this.http.get<PageResponse<DepositItem>>(`${this.base}/cashflow/deposits`, {
      params: this.buildParams(window),
      withCredentials: true,
    });
  }

  getDepositRetryOptions(): Observable<DepositRetryOptionsResponse> {
    return this.http.get<DepositRetryOptionsResponse>(
      `${this.base}/cashflow/deposits/retry-options`,
      { withCredentials: true },
    );
  }

  retryDeposit(depositId: number, provider: string): Observable<RetryDepositResponse> {
    return this.http.post<RetryDepositResponse>(
      `${this.base}/cashflow/deposits/${depositId}/retry`,
      { provider },
      { withCredentials: true },
    );
  }

  getWithdrawals(window: QueryWindow): Observable<PageResponse<WithdrawalItem>> {
    return this.http.get<PageResponse<WithdrawalItem>>(`${this.base}/cashflow/withdrawals`, {
      params: this.buildParams(window),
      withCredentials: true,
    });
  }

  getManualAdjustments(window: QueryWindow): Observable<PageResponse<ManualAdjustmentItem>> {
    return this.http.get<PageResponse<ManualAdjustmentItem>>(
      `${this.base}/cashflow/manual-adjustments`,
      { params: this.buildParams(window), withCredentials: true },
    );
  }

  getUsersCounts(fromUtc?: string | null, toUtc?: string | null): Observable<UsersCounts> {
    return this.http.get<UsersCounts>(`${this.base}/users/counts`, {
      params: this.buildParams({ fromUtc, toUtc }),
      withCredentials: true,
    });
  }

  getUserProfitability(window: QueryWindow): Observable<PageResponse<UserProfitItem>> {
    return this.http.get<PageResponse<UserProfitItem>>(`${this.base}/users/profitability`, {
      params: this.buildParams(window),
      withCredentials: true,
    });
  }

  getReferralTree(window: QueryWindow): Observable<ReferralTreeNode[]> {
    return this.http.get<ReferralTreeNode[]>(`${this.base}/users/referrals`, {
      params: this.buildParams(window),
      withCredentials: true,
    });
  }

  getReferralPayouts(window: QueryWindow): Observable<PageResponse<ReferralPayoutItem>> {
    return this.http.get<PageResponse<ReferralPayoutItem>>(`${this.base}/users/referral-payouts`, {
      params: this.buildParams(window),
      withCredentials: true,
    });
  }

  getUsersWithoutReferral(): Observable<UserWithoutReferral[]> {
    return this.http.get<UserWithoutReferral[]>(`${this.base}/users/without-referral`, {
      withCredentials: true,
    });
  }

  getAmlChecks(window: QueryWindow): Observable<AmlChecksResponse> {
    return this.http.get<AmlChecksResponse>(`${this.base}/aml/checks`, {
      params: this.buildParams(window),
      withCredentials: true,
    });
  }

  getAutoAmlSessions(): Observable<AutoAmlSession[]> {
    return this.http.get<AutoAmlSession[]>(`${this.base}/aml/auto-sessions`, {
      withCredentials: true,
    });
  }

  private buildParams(window: QueryWindow): HttpParams {
    let params = new HttpParams();
    if (window.fromUtc) params = params.set('from', window.fromUtc);
    if (window.toUtc) params = params.set('to', window.toUtc);
    if (window.loginsOrGroups?.length) {
      for (const item of window.loginsOrGroups) {
        if (item.trim()) {
          params = params.append('loginOrGroup', item.trim());
        }
      }
    }
    if (window.firstName?.trim()) params = params.set('firstName', window.firstName.trim());
    if (window.provider?.trim()) params = params.set('provider', window.provider.trim());
    if (window.balanceType?.trim()) params = params.set('balanceType', window.balanceType.trim());
    if (window.status?.trim()) params = params.set('status', window.status.trim());
    if (window.exchangeProvider?.trim()) {
      params = params.set('exchangeProvider', window.exchangeProvider.trim());
    }
    if (window.q?.trim()) params = params.set('q', window.q.trim());
    if (window.sortBy?.trim()) params = params.set('sortBy', window.sortBy.trim());
    if (window.sortDir) params = params.set('sortDir', window.sortDir);
    if (window.page !== undefined) params = params.set('page', String(window.page));
    if (window.size !== undefined) params = params.set('size', String(window.size));
    return params;
  }
}
