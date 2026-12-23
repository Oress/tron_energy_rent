package org.ipan.nrgyrent.cron;

import org.ipan.nrgyrent.UsdtDepositConfig;
import org.ipan.nrgyrent.domain.model.*;
import org.ipan.nrgyrent.domain.model.repository.DepositTransactionRepo;
import org.ipan.nrgyrent.domain.service.UsdtExchangeSettingsService;
import org.ipan.nrgyrent.telegram.TelegramMessages;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.net.SocketTimeoutException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneOffset;
import java.util.List;
import java.util.Optional;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class UsdtDepositOrchestratorTest {
    private static final Instant NOW = Instant.parse("2026-12-08T14:00:00Z");
    private final UsdtDepositHelper helper = mock(UsdtDepositHelper.class);
    private final DepositTransactionRepo deposits = mock(DepositTransactionRepo.class);
    private final UsdtExchangeSettingsService settings = mock(UsdtExchangeSettingsService.class);
    private final UsdtExchangeStrategy bybit = mock(UsdtExchangeStrategy.class);
    private final UsdtExchangeStrategy ff = mock(UsdtExchangeStrategy.class);
    private final UsdtDepositConfig config = new UsdtDepositConfig();
    private final TelegramMessages messages = mock(TelegramMessages.class);
    private final UsdtDepositOrchestrator orchestrator = new UsdtDepositOrchestrator(helper, deposits,
            List.of(bybit, ff), config, settings, messages, 123L, Clock.fixed(NOW, ZoneOffset.UTC));
    private DepositTransaction deposit;

    @BeforeEach void setup() {
        deposit = new DepositTransaction();
        deposit.setId(42L);
        deposit.setType(DepositType.USDT);
        deposit.setStatus(DepositStatus.USDT_ACKNOWLEDGED);
        when(deposits.findById(42L)).thenReturn(Optional.of(deposit));
        when(settings.currentProvider()).thenReturn(UsdtExchangeProvider.FIXEDFLOAT);
        when(bybit.provider()).thenReturn(UsdtExchangeProvider.BYBIT);
        when(ff.provider()).thenReturn(UsdtExchangeProvider.FIXEDFLOAT);
        when(deposits.transitionStatus(42L, DepositStatus.USDT_ACKNOWLEDGED,
                DepositStatus.USDT_EXCHANGE_PREPARING)).thenReturn(1);
    }

    @Test void disabledTopupsDoNotPrepareOrTransfer() {
        config.setEnabled(false);
        orchestrator.startOrchestrateUsdtDeposit(42L);
        assertEquals(DepositStatus.USDT_TOPUP_DISABLED, deposit.getStatus());
        verify(messages).sendUsdtTopupDisabledAdmin(123L, deposit);
        verify(ff, never()).prepare(any());
        verifyNoInteractions(helper);
    }

    @Test void failedPreparationNeverActivatesWalletOrRentsEnergy() {
        when(ff.prepare(deposit)).thenThrow(new IllegalStateException("unavailable"));
        orchestrator.startOrchestrateUsdtDeposit(42L);
        assertEquals(UsdtExchangeProvider.FIXEDFLOAT, deposit.getExchangeProvider());
        assertEquals(DepositStatus.USDT_EXCHANGE_PREPARATION_FAILED, deposit.getStatus());
        verify(messages).sendUsdtExchangePreparationFailedAdmin(123L, deposit, 1, "IllegalStateException");
        verify(bybit, never()).prepare(any());
        verifyNoInteractions(helper);
    }

    @Test void duplicateStartCannotCreateAnotherOrder() {
        when(deposits.transitionStatus(42L, DepositStatus.USDT_ACKNOWLEDGED,
                DepositStatus.USDT_EXCHANGE_PREPARING)).thenReturn(0);
        orchestrator.startOrchestrateUsdtDeposit(42L);
        verify(ff, never()).prepare(any());
        verifyNoInteractions(helper);
    }

    @Test void usesPersistedAdminSelectionAndProviderDestinationForEnergy() {
        when(ff.prepare(deposit)).thenReturn("ff-destination");
        orchestrator.startOrchestrateUsdtDeposit(42L);
        assertEquals(UsdtExchangeProvider.FIXEDFLOAT, deposit.getExchangeProvider());
        verify(helper).rentEnergyForUsdtTransfer(deposit, "ff-destination");
        verify(bybit, never()).prepare(any());
    }

    @Test void transientIoFailureSchedulesExponentialBackoffRetriesThenAlertsAdminWhenExhausted() {
        when(ff.prepare(deposit)).thenThrow(
                new IllegalStateException("Could not create FixedFloat order", new SocketTimeoutException("timeout")));
        when(deposits.transitionStatus(42L, DepositStatus.USDT_EXCHANGE_PREPARATION_RETRY_PENDING,
                DepositStatus.USDT_EXCHANGE_PREPARING)).thenReturn(1);

        // Initial attempt -> retry #1 in 1 minute (no admin alert yet)
        orchestrator.startOrchestrateUsdtDeposit(42L);
        assertEquals(DepositStatus.USDT_EXCHANGE_PREPARATION_RETRY_PENDING, deposit.getStatus());
        assertEquals(1, deposit.getPreparationRetryCount());
        assertEquals(NOW.plus(Duration.ofMinutes(1)), deposit.getNextPreparationRetryAt());
        verify(messages, never()).sendUsdtExchangePreparationFailedAdmin(any(), any(), anyInt(), any());

        // Retry #1 -> retry #2 in 2 minutes
        orchestrator.retryPrepareUsdtDeposit(42L);
        assertEquals(DepositStatus.USDT_EXCHANGE_PREPARATION_RETRY_PENDING, deposit.getStatus());
        assertEquals(2, deposit.getPreparationRetryCount());
        assertEquals(NOW.plus(Duration.ofMinutes(2)), deposit.getNextPreparationRetryAt());
        verify(messages, never()).sendUsdtExchangePreparationFailedAdmin(any(), any(), anyInt(), any());

        // Retry #2 (final attempt) -> terminal failure + single admin alert
        orchestrator.retryPrepareUsdtDeposit(42L);
        assertEquals(DepositStatus.USDT_EXCHANGE_PREPARATION_FAILED, deposit.getStatus());
        assertNull(deposit.getNextPreparationRetryAt());
        verify(messages).sendUsdtExchangePreparationFailedAdmin(
                123L, deposit, 3, "IllegalStateException (SocketTimeoutException)");
        verifyNoInteractions(helper);
    }

    @Test void scheduledRetryRecoversDepositWhenProviderRecovers() {
        deposit.setStatus(DepositStatus.USDT_EXCHANGE_PREPARATION_RETRY_PENDING);
        deposit.setExchangeProvider(UsdtExchangeProvider.FIXEDFLOAT);
        deposit.setPreparationRetryCount(1);
        deposit.setNextPreparationRetryAt(NOW.minusSeconds(5));
        when(deposits.findByStatusAndNextPreparationRetryAtLessThanEqual(
                DepositStatus.USDT_EXCHANGE_PREPARATION_RETRY_PENDING, NOW)).thenReturn(List.of(deposit));
        when(deposits.transitionStatus(42L, DepositStatus.USDT_EXCHANGE_PREPARATION_RETRY_PENDING,
                DepositStatus.USDT_EXCHANGE_PREPARING)).thenReturn(1);
        when(ff.prepare(deposit)).thenReturn("ff-destination");

        orchestrator.retryFailedPreparations();

        assertNull(deposit.getNextPreparationRetryAt());
        verify(helper).tryActivateWallet(deposit);
        verify(helper).rentEnergyForUsdtTransfer(deposit, "ff-destination");
        verify(messages, never()).sendUsdtExchangePreparationFailedAdmin(any(), any(), anyInt(), any());
    }

    @Test void failureAfterOrderIsRecordedNeverRetriesAndAlertsAdminImmediately() {
        when(ff.prepare(deposit)).thenAnswer(inv -> {
            deposit.setExchangeOrderId("ORDER123");
            throw new IllegalStateException("Could not continue", new SocketTimeoutException("timeout"));
        });

        orchestrator.startOrchestrateUsdtDeposit(42L);

        assertEquals(DepositStatus.USDT_EXCHANGE_PREPARATION_FAILED, deposit.getStatus());
        assertEquals(0, deposit.getPreparationRetryCount());
        assertNull(deposit.getNextPreparationRetryAt());
        verify(messages).sendUsdtExchangePreparationFailedAdmin(
                123L, deposit, 1, "IllegalStateException (SocketTimeoutException)");
    }

    @Test void retrySkipsWhenTopupsDisabledOrClaimedConcurrently() {
        deposit.setStatus(DepositStatus.USDT_EXCHANGE_PREPARATION_RETRY_PENDING);
        deposit.setExchangeProvider(UsdtExchangeProvider.FIXEDFLOAT);
        config.setEnabled(false);

        orchestrator.retryFailedPreparations();
        verify(deposits, never()).findByStatusAndNextPreparationRetryAtLessThanEqual(any(), any());
        verify(ff, never()).prepare(any());

        config.setEnabled(true);
        when(deposits.findByStatusAndNextPreparationRetryAtLessThanEqual(
                DepositStatus.USDT_EXCHANGE_PREPARATION_RETRY_PENDING, NOW)).thenReturn(List.of(deposit));
        when(deposits.transitionStatus(42L, DepositStatus.USDT_EXCHANGE_PREPARATION_RETRY_PENDING,
                DepositStatus.USDT_EXCHANGE_PREPARING)).thenReturn(0);

        orchestrator.retryFailedPreparations();
        verify(ff, never()).prepare(any());
    }

    @Test void adminAlertFailureDoesNotPreventMarkingPreparationFailed() {
        when(ff.prepare(deposit)).thenThrow(new IllegalArgumentException("Deposit does not cover the bot fee"));
        doThrow(new RuntimeException("telegram down")).when(messages)
                .sendUsdtExchangePreparationFailedAdmin(any(), any(), anyInt(), any());

        assertDoesNotThrow(() -> orchestrator.startOrchestrateUsdtDeposit(42L));
        assertEquals(DepositStatus.USDT_EXCHANGE_PREPARATION_FAILED, deposit.getStatus());
        verify(messages).sendUsdtExchangePreparationFailedAdmin(123L, deposit, 1, "IllegalArgumentException");
    }

    @Test void manualRetryRunsWithClaimedTargetProvider() {
        deposit.setStatus(DepositStatus.USDT_EXCHANGE_PREPARING);
        deposit.setExchangeProvider(UsdtExchangeProvider.BYBIT);
        when(bybit.prepare(deposit)).thenReturn("bybit-deposit-wallet");

        orchestrator.executeClaimedManualRetryAsync(42L);

        verify(bybit).prepare(deposit);
        verify(ff, never()).prepare(any());
        verify(helper).tryActivateWallet(deposit);
        verify(helper).rentEnergyForUsdtTransfer(deposit, "bybit-deposit-wallet");
    }

    @Test void manualRetryMarksFailedImmediatelyWhenTopupsDisabledAndIoFails() {
        config.setEnabled(false);
        deposit.setStatus(DepositStatus.USDT_EXCHANGE_PREPARING);
        deposit.setExchangeProvider(UsdtExchangeProvider.FIXEDFLOAT);
        when(ff.prepare(deposit)).thenThrow(
                new IllegalStateException("Could not create FixedFloat order", new SocketTimeoutException("timeout")));

        orchestrator.executeClaimedManualRetryAsync(42L);

        assertEquals(DepositStatus.USDT_EXCHANGE_PREPARATION_FAILED, deposit.getStatus());
        assertNull(deposit.getNextPreparationRetryAt());
        verify(messages).sendUsdtExchangePreparationFailedAdmin(
                123L, deposit, 1, "IllegalStateException (SocketTimeoutException)");
    }

    @Test void manualRetryDispatchRejectionDoesNotLeaveDepositPreparing() {
        deposit.setStatus(DepositStatus.USDT_EXCHANGE_PREPARING);
        deposit.setExchangeProvider(UsdtExchangeProvider.BYBIT);
        var rejectingOrchestrator = new UsdtDepositOrchestrator(
                helper, deposits, List.of(bybit, ff), config, settings, messages, 123L,
                Clock.fixed(NOW, ZoneOffset.UTC),
                task -> { throw new java.util.concurrent.RejectedExecutionException("pool full"); }
        );

        rejectingOrchestrator.executeClaimedManualRetryAsync(42L);

        assertEquals(DepositStatus.USDT_EXCHANGE_PREPARATION_FAILED, deposit.getStatus());
        verify(messages).sendUsdtExchangePreparationFailedAdmin(
                123L, deposit, 1, "RejectedExecutionException");
    }
}
