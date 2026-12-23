import { TestBed, fakeAsync, tick } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter, Router } from '@angular/router';
import { App } from './app';
import { TrxPipe } from './core/pipes/trx.pipe';
import { ShortHashPipe } from './core/pipes/short-hash.pipe';
import { BROWSER_STORAGE } from './core/services/browser-storage.service';
import { ClipboardService } from './core/services/clipboard.service';
import {
  computePresetRange,
  FilterStateService,
  GLOBAL_FILTER_STORAGE_KEY,
  parseStoredGlobalFilter,
} from './core/services/filter-state.service';
import { SORTINGS_STORAGE_KEY, SortStateService } from './core/services/sort-state.service';
import { ToastService } from './core/services/toast.service';
import { AmlPageComponent } from './features/aml/aml.page';
import { CashflowPageComponent } from './features/cashflow/cashflow.page';
import { LoginPageComponent } from './features/login/login.page';
import { OrderInspectorPageComponent } from './features/order-inspector/order-inspector.page';
import { OrdersPageComponent } from './features/orders/orders.page';
import { OverviewPageComponent } from './features/overview/overview.page';
import { USERS_PROFIT_SORT_KEY, UsersPageComponent } from './features/users/users.page';
import { NrgCopyChipComponent, NrgFilterSheetComponent, NrgSegmentedTabsComponent } from './ui';

describe('NRGYRent Ops Dashboard', () => {
  const clearPersistedState = () => {
    window.localStorage.removeItem(GLOBAL_FILTER_STORAGE_KEY);
    window.localStorage.removeItem(SORTINGS_STORAGE_KEY);
  };

  beforeEach(async () => {
    clearPersistedState();
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
  });

  afterEach(() => {
    clearPersistedState();
  });

  it('creates the root app component', () => {
    const fixture = TestBed.createComponent(App);
    expect(fixture.componentInstance).toBeTruthy();
  });

  it('formats SUN to TRX with optional sign', () => {
    const pipe = new TrxPipe();
    expect(pipe.transform(85_014_754_000, true)).toBe('+85,014.754');
    expect(pipe.transform(-10_000_000, true)).toBe('-10.000');
    expect(pipe.transform(1_365_000, false)).toBe('1.365');
    expect(pipe.transform(null)).toBe('0.000');
  });

  it('truncates TRON addresses and tx hashes cleanly', () => {
    const pipe = new ShortHashPipe();
    expect(pipe.transform('TQXb8f92kL1p9aQPxM', 4, 4)).toBe('TQXb...QPxM');
    expect(pipe.transform('short', 4, 4)).toBe('short');
    expect(pipe.transform(null)).toBe('—');
  });

  it('computes local period ranges and updates global filter summary', () => {
    const allRange = computePresetRange('all');
    expect(allRange.fromLocal).toBe('');
    expect(allRange.toLocal).toBe('');

    const service = TestBed.inject(FilterStateService);
    expect(service.criteria().preset).toBe('this_month');
    expect(service.activeFilterCount()).toBe(0);
    service.setProvider('NETTS');
    expect(service.summaryPillLabel()).toContain('NETTS');
    service.reset();
    expect(service.criteria().preset).toBe('this_month');
    expect(service.criteria().provider).toBe('');
  });

  it('emits tab selection from NrgSegmentedTabsComponent', () => {
    const fixture = TestBed.createComponent(NrgSegmentedTabsComponent);
    fixture.componentRef.setInput('tabs', [
      { id: 'all', label: 'Все', count: 10 },
      { id: 'refunded', label: 'Возмещенные', count: 2 },
    ]);
    fixture.componentRef.setInput('activeId', 'all');
    fixture.detectChanges();

    const emitted: string[] = [];
    fixture.componentInstance.activeChange.subscribe((id) => emitted.push(id));

    const buttons = fixture.nativeElement.querySelectorAll('button');
    expect(buttons.length).toBe(2);
    buttons[1].click();
    expect(emitted).toEqual(['refunded']);
  });

  it('renders a minimal login form without app branding or service hints', () => {
    const fixture = TestBed.createComponent(LoginPageComponent);
    fixture.detectChanges();

    const text = (fixture.nativeElement.textContent as string).toLowerCase();
    expect(text).toContain('логин');
    expect(text).toContain('пароль');
    expect(text).not.toContain('nrgyrent');
    expect(text).not.toContain('tron');
    expect(text).not.toContain('telegram');
    expect(text).not.toContain('администратор');
  });

  it('renders totalProfitSun in overview hero and omits demand charts', () => {
    const httpMock = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(OverviewPageComponent);
    fixture.detectChanges();

    const req = httpMock.expectOne((r) => r.url === '/api/dashboard/overview');
    expect(req.request.params.has('tz')).toBeFalse();
    req.flush({
      ordersProfitSun: 3_470_632_100,
      amlProfitSun: 57_821_414,
      totalProfitSun: 3_528_453_514,
      netLiquiditySun: 2_114_909_485,
      providerFeeSun: 6_003_689_000,
      refPayoutsSun: 777_436_500,
      refProfitRemainderSun: 0,
      depositsPeriodSun: 10_796_578_437,
      depositsAllTimeSun: 309_785_079_858,
      userBalancesTotalSun: 5_763_970_380,
      pendingRefPayoutsSun: 23_977_000,
      lowLiquidityThresholdSun: 800_000_000,
      providers: [],
    });
    fixture.detectChanges();

    const text = fixture.nativeElement.textContent as string;
    expect(text).toContain('+3,528.454');
    expect(text).toContain('AML: +57.821 TRX');
    expect(text).not.toContain('Сред. кол-во заказов в сутки');
    expect(text).not.toContain('Активность по часам и дням недели');
    httpMock.verify();
  });

  it('queries server-side filter options when searching in NrgFilterSheetComponent', fakeAsync(() => {
    const httpMock = TestBed.inject(HttpTestingController);
    const filterState = TestBed.inject(FilterStateService);
    const fixture = TestBed.createComponent(NrgFilterSheetComponent);

    filterState.openSheet();
    fixture.detectChanges();

    const initReq = httpMock.expectOne('/api/dashboard/filters/options?limit=500');
    initReq.flush([
      { value: 'INEX', displayName: 'INEX', firstName: null, balanceType: 'GROUP' },
    ]);
    fixture.detectChanges();

    fixture.componentInstance.onUserQueryChange('@Opexyz');
    tick(250);

    const searchReq = httpMock.expectOne('/api/dashboard/filters/options?limit=100&q=@Opexyz');
    searchReq.flush([
      { value: 'Opexyz', displayName: '@Opexyz', firstName: 'Дмитрий', balanceType: 'INDIVIDUAL' },
    ]);
    fixture.detectChanges();

    expect(fixture.componentInstance.filteredOptions().map((o) => o.value)).toEqual(['Opexyz']);
    httpMock.verify();
  }));

  it('computes this_month and last_month ranges including year rollover and leap February', () => {
    const dec = new Date(2026, 11, 17, 15, 30, 0);
    expect(computePresetRange('this_month', dec)).toEqual({
      fromLocal: '2026-12-01T00:00',
      toLocal: '2026-12-31T23:59',
    });
    expect(computePresetRange('last_month', dec)).toEqual({
      fromLocal: '2026-11-01T00:00',
      toLocal: '2026-11-30T23:59',
    });

    const jan = new Date(2026, 0, 15, 10, 0, 0);
    expect(computePresetRange('last_month', jan)).toEqual({
      fromLocal: '2025-12-01T00:00',
      toLocal: '2025-12-31T23:59',
    });

    const march31Leap = new Date(2024, 2, 31, 12, 0, 0);
    expect(computePresetRange('last_month', march31Leap)).toEqual({
      fromLocal: '2024-02-01T00:00',
      toLocal: '2024-02-29T23:59',
    });

    const service = TestBed.inject(FilterStateService);
    const thisMonth = computePresetRange('this_month', dec);
    service.apply({
      ...service.criteria(),
      preset: 'this_month',
      fromLocal: thisMonth.fromLocal,
      toLocal: thisMonth.toLocal,
    });
    expect(service.periodLabel()).toBe('Этот месяц');
    expect(service.summaryPillLabel()).toContain('Этот месяц');

    const lastMonth = computePresetRange('last_month', dec);
    service.apply({
      ...service.criteria(),
      preset: 'last_month',
      fromLocal: lastMonth.fromLocal,
      toLocal: lastMonth.toLocal,
    });
    expect(service.periodLabel()).toBe('Прошлый месяц');
    expect(service.summaryPillLabel()).toContain('Прошлый месяц');
  });

  it('exports filtered orders to Excel with active tab status and server filename', () => {
    const httpMock = TestBed.inject(HttpTestingController);
    const filterState = TestBed.inject(FilterStateService);
    filterState.apply({
      ...filterState.criteria(),
      preset: 'this_month',
      fromLocal: '2026-12-01T00:00',
      toLocal: '2026-12-31T23:59',
      loginsOrGroups: ['INEX'],
      provider: 'NETTS',
      balanceType: 'GROUP',
    });

    const fixture = TestBed.createComponent(OrdersPageComponent);
    const downloadSpy = spyOn(fixture.componentInstance, 'triggerFileDownload');
    fixture.detectChanges();

    httpMock.expectOne('/api/dashboard/autodelegation/sessions').flush([]);
    httpMock.expectOne((r) => r.url === '/api/dashboard/orders').flush({
      page: { items: [], page: 0, size: 25, totalElements: 0, totalPages: 0 },
      counts: { all: 0, refunded: 0, activeAutoDelegation: 0 },
    });

    fixture.componentInstance.onTabChange('refunded');
    fixture.componentInstance.searchInput.set('tx123');
    fixture.detectChanges();

    httpMock.expectOne((r) => r.url === '/api/dashboard/orders').flush({
      page: { items: [], page: 0, size: 25, totalElements: 0, totalPages: 0 },
      counts: { all: 0, refunded: 0, activeAutoDelegation: 0 },
    });

    fixture.componentInstance.exportExcel();
    expect(fixture.componentInstance.exporting()).toBeTrue();

    const exportReq = httpMock.expectOne((r) => r.url === '/api/dashboard/orders/export');
    expect(exportReq.request.params.get('status')).toBe('REFUNDED');
    expect(exportReq.request.params.get('provider')).toBe('NETTS');
    expect(exportReq.request.params.get('balanceType')).toBe('GROUP');
    expect(exportReq.request.params.get('loginOrGroup')).toBe('INEX');
    expect(exportReq.request.params.get('q')).toBe('tx123');
    expect(exportReq.request.params.has('tz')).toBeTrue();
    expect(exportReq.request.responseType).toBe('blob');

    const fakeBlob = new Blob(['xlsx'], {
      type: 'application/vnd.openxmlformats-officedocument.spreadsheetml.sheet',
    });
    exportReq.flush(fakeBlob, {
      headers: {
        'Content-Disposition': 'attachment; filename="orders_refunded_2026-12-01_2026-12-31.xlsx"',
      },
    });

    expect(fixture.componentInstance.exporting()).toBeFalse();
    expect(downloadSpy).toHaveBeenCalledWith(
      fakeBlob,
      'orders_refunded_2026-12-01_2026-12-31.xlsx',
    );
    httpMock.verify();
  });

  it('displays copyable deposit wallet address in order cards and order inspector', () => {
    const httpMock = TestBed.inject(HttpTestingController);
    const sampleOrder = {
      id: 552,
      createdAt: '2026-12-06T11:00:00Z',
      username: 'referrer1',
      firstName: 'Alex',
      balanceType: 'INDIVIDUAL' as const,
      balanceLabel: null,
      txAmount: 1,
      energyAmount: 65_000,
      energyProvider: 'NETTS',
      tariffLabel: 'Стандартный',
      sunAmount: 3_500_000,
      refCommissionSun: 500_000,
      refProfitRemainderSun: 100_000,
      profitSun: 1_635_000,
      providerFeeSun: 1_365_000,
      orderStatus: 'COMPLETED',
      receiveAddress: 'TREC111111111111111111111111111111',
      serial: '3bfa8a51serial',
      txId: 'txhash1',
      correlationId: 'corr-1',
      messageToUpdate: 9001,
      activationFeeSun: 0,
      autodelegateSessionId: null,
      depositAddress: 'TDEP99999999999999999999999999ABCD',
    };

    const inspFixture = TestBed.createComponent(OrderInspectorPageComponent);
    inspFixture.detectChanges();
    inspFixture.componentInstance.query.set('552');
    inspFixture.componentInstance.runLookup();
    httpMock.expectOne('/api/dashboard/orders/inspect?q=552').flush([sampleOrder]);
    inspFixture.detectChanges();

    const inspEl: HTMLElement = inspFixture.nativeElement;
    expect(inspEl.textContent).toContain('Кошелёк пополнения');
    expect(inspEl.querySelector('button.nrg-copy-chip[title="TDEP99999999999999999999999999ABCD"]')).toBeTruthy();

    const ordFixture = TestBed.createComponent(OrdersPageComponent);
    ordFixture.detectChanges();
    httpMock.expectOne('/api/dashboard/autodelegation/sessions').flush([]);
    httpMock.expectOne((r) => r.url === '/api/dashboard/orders').flush({
      page: { items: [sampleOrder], page: 0, size: 25, totalElements: 1, totalPages: 1 },
      counts: { all: 1, refunded: 0, activeAutoDelegation: 0 },
    });
    ordFixture.detectChanges();

    const ordEl: HTMLElement = ordFixture.nativeElement;
    expect(ordEl.textContent).toContain('Кошелёк пополнения');
    expect(ordEl.querySelectorAll('button.nrg-copy-chip[title="TDEP99999999999999999999999999ABCD"]').length).toBe(2);
    httpMock.verify();
  });

  it('does not show the unassigned referral warning banner on Users profit tab and loads unassigned users only on its tab', () => {
    const httpMock = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(UsersPageComponent);
    fixture.detectChanges();

    httpMock.expectOne((r) => r.url === '/api/dashboard/users/counts').flush({
      balances: 10,
      referrers: 2,
      referralsTotal: 4,
      payouts: 3,
      withoutReferral: 5,
    });
    httpMock.expectOne((r) => r.url === '/api/dashboard/users/profitability').flush({
      items: [],
      page: 0,
      size: 25,
      totalElements: 0,
      totalPages: 0,
    });
    httpMock.expectNone('/api/dashboard/users/without-referral');
    fixture.detectChanges();

    const el: HTMLElement = fixture.nativeElement;
    expect(el.textContent).not.toContain('без реф. программы');
    expect(el.textContent).not.toContain('Показать всех');
    expect(el.querySelector('.usr-alert')).toBeNull();

    fixture.componentInstance.onTabChange('unassigned');
    fixture.detectChanges();

    httpMock.expectOne('/api/dashboard/users/without-referral').flush([
      {
        telegramId: 123456,
        username: 'noref_user',
        firstName: 'Ivan',
        balanceId: 42,
        groupBalanceId: null,
      },
    ]);
    fixture.detectChanges();

    expect(el.textContent).toContain('@noref_user');
    httpMock.verify();
  });

  it('supports sorting Users profitability via table headers and sort bar across all fields', () => {
    const httpMock = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(UsersPageComponent);
    fixture.detectChanges();

    httpMock.expectOne((r) => r.url === '/api/dashboard/users/counts').flush({
      balances: 2,
      referrers: 1,
      referralsTotal: 1,
      payouts: 0,
      withoutReferral: 0,
    });

    const sampleProfitPage = {
      items: [
        {
          balanceId: 100,
          joinedAt: '2026-12-01T10:00:00Z',
          balanceType: 'INDIVIDUAL' as const,
          loginOrGroup: 'referrer1',
          username: 'referrer1',
          firstName: 'Alex',
          profitSun: 1_635_000,
          availableBalanceSun: 50_000_000,
          incomeSun: 3_500_000,
          providerFeeSun: 1_365_000,
          refCommissionSun: 500_000,
          manualChangesSun: 0,
          referrerUsername: null,
          tariffLabel: 'Стандартный',
        },
        {
          balanceId: 101,
          joinedAt: '2026-12-02T10:00:00Z',
          balanceType: 'GROUP' as const,
          loginOrGroup: 'INEX',
          username: null,
          firstName: null,
          profitSun: -6_199_000,
          availableBalanceSun: 20_000_000,
          incomeSun: 0,
          providerFeeSun: 0,
          refCommissionSun: 0,
          manualChangesSun: -6_199_000,
          referrerUsername: 'referrer1',
          tariffLabel: 'Стандартный',
        },
      ],
      page: 0,
      size: 25,
      totalElements: 2,
      totalPages: 1,
    };

    const initialReq = httpMock.expectOne((r) => r.url === '/api/dashboard/users/profitability');
    expect(initialReq.request.params.get('sortBy')).toBe('profit');
    expect(initialReq.request.params.get('sortDir')).toBe('desc');
    expect(initialReq.request.params.get('page')).toBe('0');
    initialReq.flush(sampleProfitPage);
    fixture.detectChanges();

    const el: HTMLElement = fixture.nativeElement;
    // Only the active column header carries aria-sort
    const sortedHeaders = el.querySelectorAll('thead th[aria-sort]');
    expect(sortedHeaders.length).toBe(1);
    expect(sortedHeaders[0].getAttribute('aria-sort')).toBe('descending');
    expect(sortedHeaders[0].textContent).toContain('Прибыль');

    // Separate Login/Group and Name columns in desktop table
    const firstRowCells = el.querySelectorAll('tbody tr:first-child td');
    expect(firstRowCells[0].textContent?.trim()).toBe('@referrer1');
    expect(firstRowCells[1].textContent?.trim()).toBe('Alex');

    // Move to page 1, then click Прибыль header to toggle to ascending and reset to page 0
    fixture.componentInstance.page.set(1);
    fixture.detectChanges();
    httpMock.expectOne((r) => r.url === '/api/dashboard/users/profitability').flush({
      ...sampleProfitPage,
      page: 1,
    });
    fixture.detectChanges();

    const profitBtn = sortedHeaders[0].querySelector('button') as HTMLButtonElement;
    profitBtn.click();
    fixture.detectChanges();

    const toggleReq = httpMock.expectOne((r) => r.url === '/api/dashboard/users/profitability');
    expect(toggleReq.request.params.get('sortBy')).toBe('profit');
    expect(toggleReq.request.params.get('sortDir')).toBe('asc');
    expect(toggleReq.request.params.get('page')).toBe('0');
    toggleReq.flush(sampleProfitPage);
    fixture.detectChanges();

    expect(el.querySelector('thead th[aria-sort]')?.getAttribute('aria-sort')).toBe('ascending');
    expect(el.querySelector('[role="status"]')?.textContent).toContain('Прибыль');

    // Select groupName from the sort dropdown and toggle direction
    fixture.componentInstance.onSortSelect('groupName');
    fixture.detectChanges();
    const groupReq = httpMock.expectOne((r) => r.url === '/api/dashboard/users/profitability');
    expect(groupReq.request.params.get('sortBy')).toBe('groupName');
    expect(groupReq.request.params.get('sortDir')).toBe('asc');
    groupReq.flush(sampleProfitPage);
    fixture.detectChanges();

    // No misleading aria-sort on table headers when sorting by groupName specifically
    expect(el.querySelectorAll('thead th[aria-sort]').length).toBe(0);

    // Toggle direction button flips asc -> desc
    const dirBtn = el.querySelector('button.usr-sort-dir-btn') as HTMLButtonElement;
    dirBtn.click();
    fixture.detectChanges();
    const groupDescReq = httpMock.expectOne((r) => r.url === '/api/dashboard/users/profitability');
    expect(groupDescReq.request.params.get('sortBy')).toBe('groupName');
    expect(groupDescReq.request.params.get('sortDir')).toBe('desc');
    groupDescReq.flush(sampleProfitPage);
    fixture.detectChanges();

    // Verify all requested sort options exist in the sort select
    const selectOptions = Array.from(el.querySelectorAll<HTMLOptionElement>('#usr-sort-by option')).map(
      (opt) => opt.value,
    );
    for (const required of [
      'joinedAt',
      'referrer',
      'login',
      'groupName',
      'name',
      'profit',
      'tariff',
      'availableBalance',
      'income',
      'providerFee',
      'refCommission',
    ]) {
      expect(selectOptions).toContain(required);
    }

    httpMock.verify();
  });

  it('persists global filter criteria across sessions and recomputes relative presets dynamically', () => {
    const firstSession = TestBed.inject(FilterStateService);
    firstSession.apply({
      preset: 'custom',
      fromLocal: '2026-11-05T00:00',
      toLocal: '2026-11-12T23:59',
      loginsOrGroups: ['INEX', 'Opexyz'],
      firstName: 'Alex',
      balanceType: 'GROUP',
      provider: 'NETTS',
    });

    const storedCustom = window.localStorage.getItem(GLOBAL_FILTER_STORAGE_KEY);
    expect(storedCustom).toBeTruthy();

    // Simulate a fresh browser session / page reload
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });

    const restoredCustom = TestBed.inject(FilterStateService);
    expect(restoredCustom.criteria()).toEqual({
      preset: 'custom',
      fromLocal: '2026-11-05T00:00',
      toLocal: '2026-11-12T23:59',
      loginsOrGroups: ['INEX', 'Opexyz'],
      firstName: 'Alex',
      balanceType: 'GROUP',
      provider: 'NETTS',
    });

    // Relative presets omit stale timestamps in storage and recompute for the current date
    restoredCustom.apply({
      ...restoredCustom.criteria(),
      preset: 'today',
      fromLocal: '2026-12-20T00:00',
      toLocal: '2026-12-20T23:59',
    });
    const storedRelative = JSON.parse(
      window.localStorage.getItem(GLOBAL_FILTER_STORAGE_KEY) as string,
    );
    expect(storedRelative.preset).toBe('today');
    expect(storedRelative.fromLocal).toBeUndefined();
    expect(storedRelative.toLocal).toBeUndefined();

    const nextDay = new Date(2026, 11, 25, 10, 0, 0);
    const hydratedNextDay = parseStoredGlobalFilter(storedRelative, nextDay);
    expect(hydratedNextDay.preset).toBe('today');
    expect(hydratedNextDay.fromLocal).toBe('2026-12-25T00:00');
    expect(hydratedNextDay.toLocal).toBe('2026-12-25T23:59');
    expect(hydratedNextDay.loginsOrGroups).toEqual(['INEX', 'Opexyz']);

    // Quick mutators persist and reset clears storage
    restoredCustom.setProvider('ITRX');
    expect(
      JSON.parse(window.localStorage.getItem(GLOBAL_FILTER_STORAGE_KEY) as string).provider,
    ).toBe('ITRX');

    restoredCustom.reset();
    expect(window.localStorage.getItem(GLOBAL_FILTER_STORAGE_KEY)).toBeNull();
  });

  it('persists Users sorting across sessions and hydrates on the first API request without double-fetch', () => {
    const httpMock = TestBed.inject(HttpTestingController);
    const fixture = TestBed.createComponent(UsersPageComponent);
    fixture.detectChanges();

    httpMock.expectOne((r) => r.url === '/api/dashboard/users/counts').flush({
      balances: 1,
      referrers: 0,
      referralsTotal: 0,
      payouts: 0,
      withoutReferral: 0,
    });
    httpMock.expectOne((r) => r.url === '/api/dashboard/users/profitability').flush({
      items: [],
      page: 0,
      size: 25,
      totalElements: 0,
      totalPages: 0,
    });

    // Change sorting to joinedAt asc
    fixture.componentInstance.onSortColumn('joinedAt');
    fixture.detectChanges();
    httpMock.expectOne((r) => r.url === '/api/dashboard/users/profitability').flush({
      items: [],
      page: 0,
      size: 25,
      totalElements: 0,
      totalPages: 0,
    });
    fixture.componentInstance.toggleSortDir();
    fixture.detectChanges();
    httpMock.expectOne((r) => r.url === '/api/dashboard/users/profitability').flush({
      items: [],
      page: 0,
      size: 25,
      totalElements: 0,
      totalPages: 0,
    });
    httpMock.verify();

    const storedSort = JSON.parse(window.localStorage.getItem(SORTINGS_STORAGE_KEY) as string);
    expect(storedSort.entries[USERS_PROFIT_SORT_KEY]).toEqual({
      sortBy: 'joinedAt',
      sortDir: 'asc',
    });

    // Simulate a new browser session / reload
    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });

    const reloadedHttpMock = TestBed.inject(HttpTestingController);
    const reloadedFixture = TestBed.createComponent(UsersPageComponent);
    reloadedFixture.detectChanges();

    reloadedHttpMock.expectOne((r) => r.url === '/api/dashboard/users/counts').flush({
      balances: 1,
      referrers: 0,
      referralsTotal: 0,
      payouts: 0,
      withoutReferral: 0,
    });
    const firstReq = reloadedHttpMock.expectOne(
      (r) => r.url === '/api/dashboard/users/profitability',
    );
    expect(firstReq.request.params.get('sortBy')).toBe('joinedAt');
    expect(firstReq.request.params.get('sortDir')).toBe('asc');
    firstReq.flush({
      items: [],
      page: 0,
      size: 25,
      totalElements: 0,
      totalPages: 0,
    });
    reloadedFixture.detectChanges();

    expect(reloadedFixture.componentInstance.sortBy()).toBe('joinedAt');
    expect(reloadedFixture.componentInstance.sortDir()).toBe('asc');
    reloadedHttpMock.verify();
  });

  it('handles corrupt, invalid, and unavailable browser storage gracefully for filters and sortings', () => {
    window.localStorage.setItem(GLOBAL_FILTER_STORAGE_KEY, '{corrupt-json');
    window.localStorage.setItem(
      SORTINGS_STORAGE_KEY,
      JSON.stringify({
        version: 1,
        entries: {
          [USERS_PROFIT_SORT_KEY]: { sortBy: 'unknownField', sortDir: 'asc' },
          'orders.list': { sortBy: 'createdAt', sortDir: 'desc' },
        },
      }),
    );

    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });

    const filterState = TestBed.inject(FilterStateService);
    expect(filterState.criteria().preset).toBe('this_month');
    expect(filterState.criteria().loginsOrGroups).toEqual([]);

    const sortState = TestBed.inject(SortStateService);
    // Invalid field for users.profit falls back to default
    expect(
      sortState.get({
        key: USERS_PROFIT_SORT_KEY,
        defaultSortBy: 'profit',
        defaultSortDir: 'desc',
        allowedFields: ['profit', 'joinedAt'] as const,
      }),
    ).toEqual({ sortBy: 'profit', sortDir: 'desc' });
    // Valid entry for another key remains intact
    expect(
      sortState.get({
        key: 'orders.list',
        defaultSortBy: 'id',
        defaultSortDir: 'asc',
        allowedFields: ['id', 'createdAt'] as const,
      }),
    ).toEqual({ sortBy: 'createdAt', sortDir: 'desc' });

    // Corrupted custom dates fall back to default preset
    const sanitized = parseStoredGlobalFilter({
      version: 1,
      preset: 'custom',
      fromLocal: 'not-a-date',
      toLocal: 'still-bad',
      loginsOrGroups: ['validUser', 123, '', 'validUser'],
      firstName: 42,
      balanceType: 'BOGUS',
      provider: 'HACK',
    });
    expect(sanitized.preset).toBe('this_month');
    expect(sanitized.loginsOrGroups).toEqual(['validUser']);
    expect(sanitized.firstName).toBe('');
    expect(sanitized.balanceType).toBe('');
    expect(sanitized.provider).toBe('');

    // Throwing Storage (e.g. restricted private browsing / quota exceeded) does not crash
    const throwingStorage: Storage = {
      length: 0,
      clear: () => {
        throw new Error('blocked');
      },
      getItem: () => {
        throw new Error('blocked');
      },
      key: () => null,
      removeItem: () => {
        throw new Error('blocked');
      },
      setItem: () => {
        throw new Error('quota');
      },
    };

    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [
        provideRouter([]),
        provideHttpClient(),
        provideHttpClientTesting(),
        { provide: BROWSER_STORAGE, useValue: throwingStorage },
      ],
    });

    const memFilter = TestBed.inject(FilterStateService);
    memFilter.setProvider('CATFEE');
    expect(memFilter.criteria().provider).toBe('CATFEE');

    const memSort = TestBed.inject(SortStateService);
    memSort.set(USERS_PROFIT_SORT_KEY, 'income', 'asc');
    expect(
      memSort.get({
        key: USERS_PROFIT_SORT_KEY,
        defaultSortBy: 'profit',
        defaultSortDir: 'desc',
        allowedFields: ['profit', 'income'] as const,
      }),
    ).toEqual({ sortBy: 'income', sortDir: 'asc' });
  });

  it('displays restored loginsOrGroups in NrgFilterSheetComponent even if outside initial options list', () => {
    window.localStorage.setItem(
      GLOBAL_FILTER_STORAGE_KEY,
      JSON.stringify({
        version: 1,
        preset: 'this_month',
        loginsOrGroups: ['z_restored_user'],
        firstName: '',
        balanceType: '',
        provider: '',
      }),
    );

    TestBed.resetTestingModule();
    TestBed.configureTestingModule({
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    });

    const httpMock = TestBed.inject(HttpTestingController);
    const filterState = TestBed.inject(FilterStateService);
    const fixture = TestBed.createComponent(NrgFilterSheetComponent);

    filterState.openSheet();
    fixture.detectChanges();

    httpMock
      .expectOne('/api/dashboard/filters/options?limit=500')
      .flush([{ value: 'INEX', displayName: 'INEX', firstName: null, balanceType: 'GROUP' }]);
    fixture.detectChanges();

    expect(fixture.componentInstance.filteredOptions().map((o) => o.value)).toContain(
      'z_restored_user',
    );
    expect(fixture.componentInstance.isSelected('z_restored_user')).toBeTrue();
    httpMock.verify();
  });

  it('ClipboardService falls back to execCommand when Clipboard API rejects or is unavailable', async () => {
    const clipboardService = TestBed.inject(ClipboardService);
    const execSpy = spyOn(document, 'execCommand').and.returnValue(true);

    // 1. Empty string returns false without invoking copy
    expect(await clipboardService.copy('')).toBeFalse();
    expect(execSpy).not.toHaveBeenCalled();

    // 2. When navigator.clipboard.writeText rejects, legacyCopy fallback succeeds and cleans up DOM
    const writeSpy = spyOn(navigator.clipboard, 'writeText').and.returnValue(
      Promise.reject(new DOMException('Denied', 'NotAllowedError')),
    );
    const okFallback = await clipboardService.copy('TADDR1234567890ABCDEF');
    expect(writeSpy).toHaveBeenCalledWith('TADDR1234567890ABCDEF');
    expect(execSpy).toHaveBeenCalledWith('copy');
    expect(okFallback).toBeTrue();
    expect(document.querySelectorAll('textarea[aria-hidden="true"]').length).toBe(0);

    // 3. In insecure HTTP context (when async Clipboard API is unavailable), runs legacyCopy synchronously
    writeSpy.calls.reset();
    execSpy.calls.reset();
    execSpy.and.returnValue(true);
    spyOn(
      clipboardService as unknown as { canUseAsyncClipboardWrite: () => boolean },
      'canUseAsyncClipboardWrite',
    ).and.returnValue(false);
    const okInsecure = await clipboardService.copy('TADDR_HTTP_ONLY');
    expect(writeSpy).not.toHaveBeenCalled();
    expect(execSpy).toHaveBeenCalledWith('copy');
    expect(okInsecure).toBeTrue();

    // 4. When both Clipboard API and execCommand fail, returns false
    execSpy.and.returnValue(false);
    expect(await clipboardService.copy('TADDR_FAIL')).toBeFalse();
  });

  it('NrgCopyChipComponent reports real copy outcome with icon feedback and honest error toast', fakeAsync(() => {
    const clipboard = TestBed.inject(ClipboardService);
    const toast = TestBed.inject(ToastService);
    const copySpy = spyOn(clipboard, 'copy').and.resolveTo(true);

    const fixture = TestBed.createComponent(NrgCopyChipComponent);
    fixture.componentRef.setInput('value', 'TQXb8f92kL1p9aQPxM9999');
    fixture.componentRef.setInput('toastLabel', 'Адрес скопирован');
    fixture.detectChanges();

    const btn = fixture.nativeElement.querySelector('button.nrg-copy-chip') as HTMLButtonElement;
    btn.click();
    tick();
    fixture.detectChanges();

    expect(copySpy).toHaveBeenCalledWith('TQXb8f92kL1p9aQPxM9999');
    expect(btn.hasAttribute('data-copied')).toBeTrue();
    expect(btn.querySelector('.nrg-copy-chip__icon')?.textContent?.trim()).toBe('check');
    expect(toast.messages().at(-1)).toEqual(
      jasmine.objectContaining({ text: 'Адрес скопирован', tone: 'success' }),
    );

    // Feedback resets cleanly after timeout
    tick(1800);
    fixture.detectChanges();
    expect(btn.hasAttribute('data-copied')).toBeFalse();
    expect(btn.querySelector('.nrg-copy-chip__icon')?.textContent?.trim()).toBe('content_copy');

    // Failed copy shows error state and error toast (never false success)
    copySpy.and.resolveTo(false);
    btn.click();
    tick();
    fixture.detectChanges();

    expect(btn.hasAttribute('data-failed')).toBeTrue();
    expect(btn.hasAttribute('data-copied')).toBeFalse();
    expect(btn.querySelector('.nrg-copy-chip__icon')?.textContent?.trim()).toBe('error_outline');
    expect(toast.messages().at(-1)).toEqual(
      jasmine.objectContaining({ text: 'Не удалось скопировать', tone: 'error' }),
    );

    tick(2100);
  }));

  it('validates copy buttons on Orders, Order Inspector, Cashflow, Users, and AML screens', fakeAsync(() => {
    const httpMock = TestBed.inject(HttpTestingController);
    const clipboard = TestBed.inject(ClipboardService);
    const toast = TestBed.inject(ToastService);
    const router = TestBed.inject(Router);
    const copied: string[] = [];
    spyOn(clipboard, 'copy').and.callFake(async (text: string) => {
      copied.push(text);
      return true;
    });
    const navSpy = spyOn(router, 'navigate').and.resolveTo(true);

    const clickCopyChip = (root: HTMLElement, fullValue: string) => {
      const btn = root.querySelector<HTMLButtonElement>(
        `button.nrg-copy-chip[title="${fullValue}"]`,
      );
      expect(btn).withContext(`Expected copy chip for ${fullValue}`).toBeTruthy();
      btn!.click();
      tick();
    };

    // 1. Orders screen (mobile card + desktop table + auto-delegation)
    const sampleOrder = {
      id: 701,
      createdAt: '2026-12-10T10:00:00Z',
      username: 'buyer1',
      firstName: 'Max',
      balanceType: 'INDIVIDUAL' as const,
      balanceLabel: null,
      txAmount: 1,
      energyAmount: 65_000,
      energyProvider: 'NETTS',
      tariffLabel: 'Стандартный',
      sunAmount: 3_500_000,
      refCommissionSun: 0,
      refProfitRemainderSun: 0,
      profitSun: 1_500_000,
      providerFeeSun: 2_000_000,
      orderStatus: 'COMPLETED',
      receiveAddress: 'TREC_ORDERS_1111111111111111111111',
      serial: 'ord-serial-701',
      txId: 'tx-orders-701-abcdef123456',
      correlationId: 'corr-orders-701',
      messageToUpdate: 101,
      activationFeeSun: 0,
      autodelegateSessionId: null,
      depositAddress: 'TDEP_ORDERS_2222222222222222222222',
    };

    const ordFixture = TestBed.createComponent(OrdersPageComponent);
    ordFixture.detectChanges();
    httpMock.expectOne('/api/dashboard/autodelegation/sessions').flush([
      {
        id: 11,
        userDisplay: '@auto_user',
        username: 'auto_user',
        firstName: 'Auto',
        address: 'TAUTO_DELEGATE_3333333333333333333',
        energyProvider: 'NETTS',
        status: 'ACTIVE',
        createdAt: '2026-12-10T09:00:00Z',
      },
    ]);
    httpMock.expectOne((r) => r.url === '/api/dashboard/orders').flush({
      page: { items: [sampleOrder], page: 0, size: 25, totalElements: 1, totalPages: 1 },
      counts: { all: 1, refunded: 0, activeAutoDelegation: 1 },
    });
    ordFixture.detectChanges();

    const ordEl = ordFixture.nativeElement as HTMLElement;
    const depositChips = ordEl.querySelectorAll<HTMLButtonElement>(
      `button.nrg-copy-chip[title="${sampleOrder.depositAddress}"]`,
    );
    expect(depositChips.length).toBe(2); // mobile card + desktop table
    depositChips[0].click(); // mobile card inside interactive nrg-card
    depositChips[1].click(); // desktop table inside clickable tr
    clickCopyChip(ordEl, sampleOrder.receiveAddress);
    clickCopyChip(ordEl, 'TAUTO_DELEGATE_3333333333333333333');
    tick();
    expect(navSpy).not.toHaveBeenCalled(); // copy clicks must not navigate away to inspector

    // 2. Order Inspector screen (all 5 copy chips + paste fallback toast)
    const inspFixture = TestBed.createComponent(OrderInspectorPageComponent);
    inspFixture.detectChanges();
    inspFixture.componentInstance.query.set('701');
    inspFixture.componentInstance.runLookup();
    httpMock.expectOne('/api/dashboard/orders/inspect?q=701').flush([sampleOrder]);
    inspFixture.detectChanges();

    const inspEl = inspFixture.nativeElement as HTMLElement;
    clickCopyChip(inspEl, sampleOrder.receiveAddress);
    clickCopyChip(inspEl, sampleOrder.depositAddress);
    clickCopyChip(inspEl, sampleOrder.serial);
    clickCopyChip(inspEl, sampleOrder.txId);
    clickCopyChip(inspEl, sampleOrder.correlationId);

    spyOn(clipboard, 'readText').and.resolveTo(null);
    inspFixture.componentInstance.paste();
    tick();
    expect(toast.messages().at(-1)?.text).toContain('Вставьте вручную');

    // 3. Cashflow screen (Deposits 7 chips + Withdrawals 2 chips)
    const cfFixture = TestBed.createComponent(CashflowPageComponent);
    cfFixture.detectChanges();
    httpMock.expectOne((r) => r.url === '/api/dashboard/cashflow/counts').flush({
      deposits: 1,
      withdrawals: 1,
      manualAdjustments: 0,
    });
    httpMock.expectOne((r) => r.url === '/api/dashboard/cashflow/deposits').flush({
      items: [
        {
          id: 901,
          createdAt: '2026-12-10T10:00:00Z',
          balanceType: 'INDIVIDUAL',
          balanceLabel: null,
          username: 'dep_user',
          firstName: 'Dep',
          activationFeeSun: 0,
          status: 'COMPLETED',
          depositType: 'USDT',
          amountSun: 100_000_000,
          originalAmountSun: 25_000_000,
          exchangeProvider: 'BYBIT',
          exchangeOrderId: 'EX-901',
          exchangeSendAmountSun: 25_000_000,
          usdtToTrxRate: 4.0,
          walletTo: 'TWALLET_TO_11111111111111111111111',
          walletFrom: 'TWALLET_FROM_222222222222222222222',
          exchangeDepositAddress: 'TEXCH_DEP_333333333333333333333333',
          exchangePayoutAddress: 'TEXCH_PAY_444444444444444444444444',
          txId: 'tx_dep_main_55555555555555555555',
          exchangeUsdtTx: 'tx_dep_usdt_66666666666666666666',
          exchangeTrxTx: 'tx_dep_trx_777777777777777777777',
          retryable: false,
          retryBlockedReason: null,
        },
      ],
      page: 0,
      size: 25,
      totalElements: 1,
      totalPages: 1,
    });
    cfFixture.detectChanges();

    const cfEl = cfFixture.nativeElement as HTMLElement;
    expect(cfFixture.componentInstance.isExpanded(901)).toBeTrue();
    clickCopyChip(cfEl, 'TWALLET_FROM_222222222222222222222');
    clickCopyChip(cfEl, 'TWALLET_TO_11111111111111111111111');
    clickCopyChip(cfEl, 'tx_dep_main_55555555555555555555');
    clickCopyChip(cfEl, 'TEXCH_DEP_333333333333333333333333');
    clickCopyChip(cfEl, 'tx_dep_usdt_66666666666666666666');
    clickCopyChip(cfEl, 'TEXCH_PAY_444444444444444444444444');
    clickCopyChip(cfEl, 'tx_dep_trx_777777777777777777777');
    expect(cfFixture.componentInstance.isExpanded(901)).toBeTrue(); // copy does not collapse card

    cfFixture.componentInstance.onTabChange('withdrawals');
    cfFixture.detectChanges();
    httpMock.expectOne((r) => r.url === '/api/dashboard/cashflow/withdrawals').flush({
      items: [
        {
          id: 902,
          createdAt: '2026-12-10T11:00:00Z',
          username: 'w_user',
          firstName: 'W',
          balanceType: 'INDIVIDUAL',
          balanceLabel: null,
          sunAmount: 50_000_000,
          feeSunAmount: 1_000_000,
          status: 'COMPLETED',
          receiveAddress: 'TWITHDRAW_REC_88888888888888888888',
          txId: 'tx_withdraw_99999999999999999999',
        },
      ],
      page: 0,
      size: 25,
      totalElements: 1,
      totalPages: 1,
    });
    cfFixture.detectChanges();

    clickCopyChip(cfEl, 'TWITHDRAW_REC_88888888888888888888');
    clickCopyChip(cfEl, 'tx_withdraw_99999999999999999999');

    // 4. Users screen (unassigned tab Telegram ID copy chip)
    const usrFixture = TestBed.createComponent(UsersPageComponent);
    usrFixture.detectChanges();
    httpMock.expectOne((r) => r.url === '/api/dashboard/users/counts').flush({
      balances: 0,
      referrers: 0,
      referralsTotal: 0,
      payouts: 0,
      withoutReferral: 1,
    });
    httpMock.expectOne((r) => r.url === '/api/dashboard/users/profitability').flush({
      items: [],
      page: 0,
      size: 25,
      totalElements: 0,
      totalPages: 0,
    });
    usrFixture.componentInstance.onTabChange('unassigned');
    usrFixture.detectChanges();
    httpMock.expectOne('/api/dashboard/users/without-referral').flush([
      {
        telegramId: 987654321,
        username: 'tg_copy_user',
        firstName: 'Ivan',
        balanceId: 10,
        groupBalanceId: null,
      },
    ]);
    usrFixture.detectChanges();

    clickCopyChip(usrFixture.nativeElement as HTMLElement, '987654321');
    expect(toast.messages().at(-1)?.text).toBe('Telegram ID скопирован');

    // 5. AML screen (checks wallet address + auto-AML watched address)
    const amlFixture = TestBed.createComponent(AmlPageComponent);
    amlFixture.detectChanges();
    httpMock.expectOne('/api/dashboard/aml/auto-sessions').flush([
      {
        sessionId: 50,
        watchedAddress: 'TAML_WATCHED_111111111111111111111',
        thresholdUsdt: 1000,
        userTelegramId: 555,
        username: 'aml_watch',
        firstName: 'Watch',
        amlProvider: 'BITOK',
        balanceTrx: 12.5,
        sessionCreatedAt: '2026-12-01T10:00:00Z',
        amlChecksLast24h: 2,
        lastAmlCheckAt: '2026-12-10T09:00:00Z',
      },
    ]);
    httpMock.expectOne((r) => r.url === '/api/dashboard/aml/checks').flush({
      page: {
        items: [
          {
            id: 601,
            createdAt: '2026-12-10T10:00:00Z',
            username: 'aml_user',
            firstName: 'Aml',
            balanceType: 'INDIVIDUAL',
            balanceLabel: null,
            provider: 'ELLIPTIC',
            tariffLabel: 'Standard',
            walletAddress: 'TAML_CHECK_22222222222222222222222',
            paidSun: 5_000_000,
            profitSun: 2_000_000,
            feeSun: 3_000_000,
            status: 'COMPLETED',
            paymentStatus: 'PAID',
            clientOrderId: 'AML-601',
            riskScore: 10,
            riskLevel: 'LOW',
            sanctioned: false,
          },
        ],
        page: 0,
        size: 25,
        totalElements: 1,
        totalPages: 1,
      },
      periodProfitSun: 2_000_000,
      totalChecks: 1,
      activeAutoAmlCount: 1,
    });
    amlFixture.detectChanges();

    const amlEl = amlFixture.nativeElement as HTMLElement;
    clickCopyChip(amlEl, 'TAML_CHECK_22222222222222222222222');
    clickCopyChip(amlEl, 'TAML_WATCHED_111111111111111111111');

    expect(copied).toEqual([
      sampleOrder.depositAddress,
      sampleOrder.depositAddress,
      sampleOrder.receiveAddress,
      'TAUTO_DELEGATE_3333333333333333333',
      sampleOrder.receiveAddress,
      sampleOrder.depositAddress,
      sampleOrder.serial,
      sampleOrder.txId,
      sampleOrder.correlationId,
      'TWALLET_FROM_222222222222222222222',
      'TWALLET_TO_11111111111111111111111',
      'tx_dep_main_55555555555555555555',
      'TEXCH_DEP_333333333333333333333333',
      'tx_dep_usdt_66666666666666666666',
      'TEXCH_PAY_444444444444444444444444',
      'tx_dep_trx_777777777777777777777',
      'TWITHDRAW_REC_88888888888888888888',
      'tx_withdraw_99999999999999999999',
      '987654321',
      'TAML_CHECK_22222222222222222222222',
      'TAML_WATCHED_111111111111111111111',
    ]);

    tick(2100);
    httpMock.verify();
  }));

  it('allows admins to retry a failed FixedFloat deposit with Bybit from Cashflow and handles conflicts', fakeAsync(() => {
    const httpMock = TestBed.inject(HttpTestingController);
    const toast = TestBed.inject(ToastService);

    const failedFfDeposit = {
      id: 1201,
      createdAt: '2026-12-23T10:00:00Z',
      balanceType: 'INDIVIDUAL' as const,
      balanceLabel: null,
      username: 'ff_user',
      firstName: 'Ivan',
      activationFeeSun: 0,
      status: 'USDT_EXCHANGE_PREPARATION_FAILED',
      depositType: 'USDT',
      amountSun: 0,
      originalAmountSun: 50_000_000,
      exchangeProvider: 'FIXEDFLOAT',
      exchangeOrderId: 'FF-OLD',
      exchangeSendAmountSun: 50_000_000,
      usdtToTrxRate: null,
      walletTo: 'TUSERWALLET11111111111111111111111',
      walletFrom: 'TSENDER111111111111111111111111111',
      exchangeDepositAddress: null,
      exchangePayoutAddress: null,
      txId: 'tx_ff_failed_1201',
      exchangeUsdtTx: null,
      exchangeTrxTx: null,
      retryable: true,
      retryBlockedReason: null,
    };

    const blockedReviewDeposit = {
      ...failedFfDeposit,
      id: 1202,
      status: 'USDT_FF_REVIEW_REQUIRED',
      exchangeUsdtTx: 'tx_sent_to_ff_1202',
      retryable: false,
      retryBlockedReason:
        'USDT уже отправлены в обменник — автоматический перезапуск заблокирован во избежание двойной отправки',
    };

    const completedDeposit = {
      ...failedFfDeposit,
      id: 1203,
      status: 'COMPLETED',
      amountSun: 180_000_000,
      retryable: false,
      retryBlockedReason: null,
    };

    const fixture = TestBed.createComponent(CashflowPageComponent);
    fixture.detectChanges();

    httpMock.expectOne((r) => r.url === '/api/dashboard/cashflow/counts').flush({
      deposits: 3,
      withdrawals: 0,
      manualAdjustments: 0,
    });
    httpMock.expectOne((r) => r.url === '/api/dashboard/cashflow/deposits').flush({
      items: [failedFfDeposit, blockedReviewDeposit, completedDeposit],
      page: 0,
      size: 25,
      totalElements: 3,
      totalPages: 1,
    });
    fixture.detectChanges();

    const el = fixture.nativeElement as HTMLElement;
    // Only the retryable failed deposit renders the retry button
    const retryButtons = Array.from(el.querySelectorAll<HTMLButtonElement>('.cf-action-row button'));
    expect(retryButtons.length).toBe(1);
    // Blocked FF review deposit displays honest blocked reason notice
    expect(el.textContent).toContain('автоматический перезапуск заблокирован');

    // Open retry dialog -> loads provider options and pre-selects alternative provider BYBIT
    retryButtons[0].click();
    fixture.detectChanges();

    const optionsReq = httpMock.expectOne('/api/dashboard/cashflow/deposits/retry-options');
    optionsReq.flush({
      defaultProvider: 'FIXEDFLOAT',
      providers: [
        { id: 'BYBIT', label: 'Bybit', configured: true, unavailableReason: null },
        { id: 'FIXEDFLOAT', label: 'FixedFloat (ff.io)', configured: true, unavailableReason: null },
      ],
    });
    fixture.detectChanges();

    const dialog = el.querySelector('dialog.cf-retry-dialog') as HTMLDialogElement;
    expect(dialog.open).toBeTrue();
    const bybitRadio = el.querySelector('#cf-retry-provider-BYBIT') as HTMLInputElement;
    const ffRadio = el.querySelector('#cf-retry-provider-FIXEDFLOAT') as HTMLInputElement;
    expect(bybitRadio.checked).toBeTrue();
    expect(ffRadio.checked).toBeFalse();

    // Admin can also switch to FIXEDFLOAT and back to BYBIT
    ffRadio.click();
    fixture.detectChanges();
    expect(ffRadio.checked).toBeTrue();
    bybitRadio.click();
    fixture.detectChanges();
    expect(bybitRadio.checked).toBeTrue();

    // Submit retry with BYBIT
    const submitBtn = dialog.querySelector('button[type="submit"]') as HTMLButtonElement;
    expect(submitBtn.textContent).toContain('Запустить через Bybit');
    submitBtn.click();
    fixture.detectChanges();

    const retryReq = httpMock.expectOne('/api/dashboard/cashflow/deposits/1201/retry');
    expect(retryReq.request.method).toBe('POST');
    expect(retryReq.request.body).toEqual({ provider: 'BYBIT' });
    retryReq.flush({
      deposit: {
        ...failedFfDeposit,
        status: 'USDT_EXCHANGE_PREPARING',
        exchangeProvider: 'BYBIT',
        exchangeOrderId: null,
        exchangeSendAmountSun: null,
        retryable: false,
        retryBlockedReason: null,
      },
      previousProvider: 'FIXEDFLOAT',
      previousStatus: 'USDT_EXCHANGE_PREPARATION_FAILED',
      targetProvider: 'BYBIT',
      message: 'Депозит #1201 перезапущен через Bybit',
    });
    fixture.detectChanges();

    expect(dialog.open).toBeFalse();
    expect(fixture.componentInstance.depositsPage()?.items[0].status).toBe(
      'USDT_EXCHANGE_PREPARING',
    );
    expect(fixture.componentInstance.depositsPage()?.items[0].exchangeProvider).toBe('BYBIT');
    expect(el.querySelectorAll('.cf-action-row button').length).toBe(0);
    expect(toast.messages().at(-1)).toEqual(
      jasmine.objectContaining({
        text: 'Депозит #1201 перезапущен через Bybit',
        tone: 'success',
      }),
    );

    // Follow-up background refresh fires after 4s
    tick(4000);
    fixture.detectChanges();
    httpMock.expectOne((r) => r.url === '/api/dashboard/cashflow/deposits').flush({
      items: [
        {
          ...failedFfDeposit,
          status: 'USDT_ENERGY_RENTED',
          exchangeProvider: 'BYBIT',
          retryable: false,
          retryBlockedReason: null,
        },
        blockedReviewDeposit,
        completedDeposit,
      ],
      page: 0,
      size: 25,
      totalElements: 3,
      totalPages: 1,
    });
    fixture.detectChanges();
    expect(fixture.componentInstance.depositsPage()?.items[0].status).toBe('USDT_ENERGY_RENTED');

    // Conflict (409) stays in dialog with inline error alert and triggers list refresh
    fixture.componentInstance.openRetryDialog(failedFfDeposit);
    fixture.detectChanges();
    httpMock.expectOne('/api/dashboard/cashflow/deposits/retry-options').flush({
      defaultProvider: 'FIXEDFLOAT',
      providers: [
        { id: 'BYBIT', label: 'Bybit', configured: true, unavailableReason: null },
        { id: 'FIXEDFLOAT', label: 'FixedFloat (ff.io)', configured: true, unavailableReason: null },
      ],
    });
    fixture.detectChanges();

    fixture.componentInstance.onConfirmRetry({ depositId: 1201, provider: 'BYBIT' });
    const conflictReq = httpMock.expectOne('/api/dashboard/cashflow/deposits/1201/retry');
    conflictReq.flush(
      { error: 'STATUS_IN_PROGRESS', message: 'Депозит находится в обработке — перезапуск недоступен' },
      { status: 409, statusText: 'Conflict' },
    );
    fixture.detectChanges();

    expect(dialog.open).toBeTrue();
    expect(el.querySelector('[role="alert"]')?.textContent).toContain('Депозит находится в обработке');
    httpMock.expectOne((r) => r.url === '/api/dashboard/cashflow/deposits').flush({
      items: [completedDeposit],
      page: 0,
      size: 25,
      totalElements: 1,
      totalPages: 1,
    });

    tick(3500);
    httpMock.verify();
  }));
});
