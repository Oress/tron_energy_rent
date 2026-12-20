import { TestBed, fakeAsync, tick } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { App } from './app';
import { TrxPipe } from './core/pipes/trx.pipe';
import { ShortHashPipe } from './core/pipes/short-hash.pipe';
import { computePresetRange, FilterStateService } from './core/services/filter-state.service';
import { LoginPageComponent } from './features/login/login.page';
import { OrderInspectorPageComponent } from './features/order-inspector/order-inspector.page';
import { OrdersPageComponent } from './features/orders/orders.page';
import { OverviewPageComponent } from './features/overview/overview.page';
import { UsersPageComponent } from './features/users/users.page';
import { NrgFilterSheetComponent, NrgSegmentedTabsComponent } from './ui';

describe('NRGYRent Ops Dashboard', () => {
  beforeEach(async () => {
    await TestBed.configureTestingModule({
      imports: [App],
      providers: [provideRouter([]), provideHttpClient(), provideHttpClientTesting()],
    }).compileComponents();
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
});
