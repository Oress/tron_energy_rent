import { TestBed, fakeAsync, tick } from '@angular/core/testing';
import { provideHttpClient } from '@angular/common/http';
import { HttpTestingController, provideHttpClientTesting } from '@angular/common/http/testing';
import { provideRouter } from '@angular/router';
import { App } from './app';
import { TrxPipe } from './core/pipes/trx.pipe';
import { ShortHashPipe } from './core/pipes/short-hash.pipe';
import { computePresetRange, FilterStateService } from './core/services/filter-state.service';
import { LoginPageComponent } from './features/login/login.page';
import { OverviewPageComponent } from './features/overview/overview.page';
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
    expect(service.criteria().preset).toBe('30d');
    service.setProvider('NETTS');
    expect(service.summaryPillLabel()).toContain('NETTS');
    service.reset();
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
});
