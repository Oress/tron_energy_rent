package org.ipan.nrgyrent.dashboard;

import org.ipan.nrgyrent.cron.UsdtDepositOrchestrator;
import org.ipan.nrgyrent.cron.UsdtDepositRetryClaimService;
import org.ipan.nrgyrent.dashboard.api.DashboardAnalyticsRepository;
import org.ipan.nrgyrent.dashboard.api.DashboardDepositActionsService;
import org.ipan.nrgyrent.dashboard.api.dto.DashboardDtos.DepositDto;
import org.ipan.nrgyrent.dashboard.auth.DashboardAdminPrincipal;
import org.ipan.nrgyrent.domain.model.DepositStatus;
import org.ipan.nrgyrent.domain.model.UsdtExchangeProvider;
import org.ipan.nrgyrent.domain.service.UsdtExchangeSettingsService;
import org.junit.jupiter.api.Test;
import org.mockito.InOrder;

import java.time.Instant;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class DashboardDepositActionsServiceTest {
    private final UsdtDepositRetryClaimService claimService = mock(UsdtDepositRetryClaimService.class);
    private final UsdtDepositOrchestrator orchestrator = mock(UsdtDepositOrchestrator.class);
    private final UsdtExchangeSettingsService exchangeSettings = mock(UsdtExchangeSettingsService.class);
    private final DashboardAnalyticsRepository analyticsRepository = mock(DashboardAnalyticsRepository.class);

    private final DashboardDepositActionsService service = new DashboardDepositActionsService(
            claimService, orchestrator, exchangeSettings, analyticsRepository
    );

    @Test
    void returnsAllEnumProvidersWithAvailabilityStatus() {
        when(exchangeSettings.currentProvider()).thenReturn(UsdtExchangeProvider.FIXEDFLOAT);
        when(claimService.getProviderUnavailableReason(UsdtExchangeProvider.BYBIT)).thenReturn(null);
        when(claimService.getProviderUnavailableReason(UsdtExchangeProvider.FIXEDFLOAT))
                .thenReturn("Не настроены API-ключи FixedFloat");

        var options = service.getRetryOptions();
        assertEquals("FIXEDFLOAT", options.defaultProvider());
        assertEquals(UsdtExchangeProvider.values().length, options.providers().size());

        var bybit = options.providers().stream().filter(p -> "BYBIT".equals(p.id())).findFirst().orElseThrow();
        assertTrue(bybit.configured());
        assertNull(bybit.unavailableReason());

        var ff = options.providers().stream().filter(p -> "FIXEDFLOAT".equals(p.id())).findFirst().orElseThrow();
        assertFalse(ff.configured());
        assertEquals("Не настроены API-ключи FixedFloat", ff.unavailableReason());
    }

    @Test
    void claimsBeforeAsyncDispatchAndReturnsUpdatedDeposit() {
        DashboardAdminPrincipal admin = new DashboardAdminPrincipal(
                1001L, "ops_admin", "Ops", Instant.now().plusSeconds(3600));
        when(claimService.claimForManualRetry(42L, UsdtExchangeProvider.BYBIT, 1001L, "ops_admin"))
                .thenReturn(new UsdtDepositRetryClaimService.ClaimResult(
                        42L, UsdtExchangeProvider.FIXEDFLOAT, DepositStatus.USDT_EXCHANGE_PREPARATION_FAILED,
                        UsdtExchangeProvider.BYBIT, "FF-1"
                ));
        DepositDto dto = new DepositDto(
                42L, Instant.parse("2026-12-23T10:00:00Z"), "INDIVIDUAL", null, "alice", "Alice",
                0L, "USDT_EXCHANGE_PREPARING", "USDT", 0L, 50_000_000L, "BYBIT", null, null, null,
                "TTO", "TFROM", null, null, "tx1", null, null, false, null
        );
        when(analyticsRepository.findDepositById(42L)).thenReturn(Optional.of(dto));

        var response = service.retryDeposit(42L, " bybit ", admin);

        assertEquals("BYBIT", response.targetProvider());
        assertEquals("FIXEDFLOAT", response.previousProvider());
        assertEquals("USDT_EXCHANGE_PREPARATION_FAILED", response.previousStatus());
        assertEquals(dto, response.deposit());
        assertTrue(response.message().contains("#42"));

        InOrder order = inOrder(claimService, orchestrator, analyticsRepository);
        order.verify(claimService).claimForManualRetry(42L, UsdtExchangeProvider.BYBIT, 1001L, "ops_admin");
        order.verify(orchestrator).executeClaimedManualRetryAsync(42L);
        order.verify(analyticsRepository).findDepositById(42L);
    }

    @Test
    void rejectsBlankOrUnknownProviderBeforeTouchingDb() {
        DashboardAdminPrincipal admin = new DashboardAdminPrincipal(
                1001L, "ops_admin", "Ops", Instant.now().plusSeconds(3600));

        assertThrows(DashboardDepositActionsService.InvalidProviderException.class,
                () -> service.retryDeposit(42L, "   ", admin));
        assertThrows(DashboardDepositActionsService.InvalidProviderException.class,
                () -> service.retryDeposit(42L, "BINANCE", admin));

        verifyNoInteractions(claimService, orchestrator, analyticsRepository);
    }
}
