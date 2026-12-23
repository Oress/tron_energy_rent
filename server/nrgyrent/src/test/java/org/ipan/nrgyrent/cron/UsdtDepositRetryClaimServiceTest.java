package org.ipan.nrgyrent.cron;

import org.ipan.nrgyrent.BybitConfig;
import org.ipan.nrgyrent.domain.model.*;
import org.ipan.nrgyrent.domain.model.repository.CollectionWalletRepo;
import org.ipan.nrgyrent.domain.model.repository.DepositTransactionRepo;
import org.ipan.nrgyrent.domain.model.repository.FixedFloatReviewNotificationRepo;
import org.ipan.nrgyrent.domain.service.UsdtExchangeSettingsService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

import java.time.Instant;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

class UsdtDepositRetryClaimServiceTest {
    private static final String VALID_BYBIT_WALLET = "THfnc8XaHUSaEZRPmGLP7qQCS8xn2EWVSE";
    private static final String VALID_COLLECTION_WALLET = "TXYZopYRdj2D9XRtbG411XZZ3kM5VkAeBf";
    private static final String VALID_USER_WALLET = "TNPeeaaFB7K9cmo4uQpcU32zGK8G1NYqeL";

    private final DepositTransactionRepo deposits = mock(DepositTransactionRepo.class);
    private final FixedFloatReviewNotificationRepo reviewNotifications = mock(FixedFloatReviewNotificationRepo.class);
    private final CollectionWalletRepo collectionWallets = mock(CollectionWalletRepo.class);
    private final UsdtExchangeSettingsService exchangeSettings = mock(UsdtExchangeSettingsService.class);
    private final BybitConfig bybitConfig = new BybitConfig();
    private UsdtDepositRetryClaimService service;

    @BeforeEach
    void setUp() {
        bybitConfig.setApiKey("bybit-key");
        bybitConfig.setApiSecret("bybit-secret");
        bybitConfig.setUsdtDepositAddress(VALID_BYBIT_WALLET);
        when(exchangeSettings.isFixedFloatConfigured()).thenReturn(true);

        CollectionWallet activeCollection = new CollectionWallet();
        activeCollection.setWalletAddress(VALID_COLLECTION_WALLET);
        activeCollection.setIsActive(true);
        when(collectionWallets.findFirstByIsActive(true)).thenReturn(activeCollection);

        service = new UsdtDepositRetryClaimService(
                deposits, reviewNotifications, collectionWallets, exchangeSettings, bybitConfig
        );
    }

    @Test
    void claimsFailedFixedFloatDepositForBybitAndClearsStaleAttemptFields() {
        DepositTransaction deposit = new DepositTransaction();
        deposit.setId(42L);
        deposit.setType(DepositType.USDT);
        deposit.setStatus(DepositStatus.USDT_EXCHANGE_PREPARATION_FAILED);
        deposit.setWalletTo(VALID_USER_WALLET);
        deposit.setWalletFrom("TSender");
        deposit.setTxId("incoming-tx");
        deposit.setOriginalAmount(50_000_000L);
        deposit.setActivationFeeSun(1_100_000L);
        deposit.setExchangeProvider(UsdtExchangeProvider.FIXEDFLOAT);
        deposit.setExchangeOrderId("FF-OLD-1");
        deposit.setExchangeOrderToken("old-token");
        deposit.setExchangeDepositAddress("TFFOldDeposit");
        deposit.setExchangePayoutAddress(VALID_COLLECTION_WALLET);
        deposit.setExchangeSendAmount(50_000_000L);
        Order failedOrder = new Order();
        failedOrder.setId(999L);
        deposit.setSystemOrder(failedOrder);
        deposit.setPreparationRetryCount(2);
        deposit.setNextPreparationRetryAt(Instant.parse("2026-12-23T12:00:00Z"));

        when(deposits.findLockedById(42L)).thenReturn(deposit);

        var result = service.claimForManualRetry(42L, UsdtExchangeProvider.BYBIT, 1001L, "ops_admin");

        assertEquals(42L, result.depositId());
        assertEquals(UsdtExchangeProvider.FIXEDFLOAT, result.previousProvider());
        assertEquals(DepositStatus.USDT_EXCHANGE_PREPARATION_FAILED, result.previousStatus());
        assertEquals(UsdtExchangeProvider.BYBIT, result.targetProvider());
        assertEquals("FF-OLD-1", result.previousExchangeOrderId());

        assertEquals(UsdtExchangeProvider.BYBIT, deposit.getExchangeProvider());
        assertEquals(DepositStatus.USDT_EXCHANGE_PREPARING, deposit.getStatus());
        assertNull(deposit.getExchangeOrderId());
        assertNull(deposit.getExchangeOrderToken());
        assertNull(deposit.getExchangeDepositAddress());
        assertNull(deposit.getExchangePayoutAddress());
        assertNull(deposit.getExchangeSendAmount());
        assertNull(deposit.getExchangeUsdtTx());
        assertNull(deposit.getBybitUsdtTx());
        assertNull(deposit.getSystemOrder());
        assertEquals(0, deposit.getPreparationRetryCount());
        assertNull(deposit.getNextPreparationRetryAt());
        // Preserve immutable deposit facts & prior activation fee
        assertEquals(1_100_000L, deposit.getActivationFeeSun());
        assertEquals(50_000_000L, deposit.getOriginalAmount());
        assertEquals("incoming-tx", deposit.getTxId());

        verify(deposits).saveAndFlush(deposit);
        verify(reviewNotifications).deleteByIdDepositId(42L);
    }

    @Test
    void claimsPreTransferFfReviewDepositAndSwitchesToFixedFloatOrBybit() {
        DepositTransaction deposit = new DepositTransaction();
        deposit.setId(43L);
        deposit.setType(DepositType.USDT);
        deposit.setStatus(DepositStatus.USDT_FF_REVIEW_REQUIRED);
        deposit.setWalletTo(VALID_USER_WALLET);
        deposit.setOriginalAmount(25_000_000L);
        deposit.setExchangeProvider(UsdtExchangeProvider.FIXEDFLOAT);
        deposit.setExchangeOrderId("FF-EXPIRED");
        deposit.setExchangeUsdtTx(null);

        when(deposits.findLockedById(43L)).thenReturn(deposit);

        var result = service.claimForManualRetry(43L, UsdtExchangeProvider.FIXEDFLOAT, 1001L, "ops_admin");
        assertEquals(UsdtExchangeProvider.FIXEDFLOAT, result.targetProvider());
        assertEquals(DepositStatus.USDT_EXCHANGE_PREPARING, deposit.getStatus());
        assertNull(deposit.getExchangeOrderId());
        verify(reviewNotifications).deleteByIdDepositId(43L);
    }

    @Test
    void rejectsDepositWhenOutboundTxWasAlreadyRecorded() {
        DepositTransaction deposit = new DepositTransaction();
        deposit.setId(44L);
        deposit.setType(DepositType.USDT);
        deposit.setStatus(DepositStatus.USDT_FF_REVIEW_REQUIRED);
        deposit.setWalletTo(VALID_USER_WALLET);
        deposit.setOriginalAmount(25_000_000L);
        deposit.setExchangeProvider(UsdtExchangeProvider.FIXEDFLOAT);
        deposit.setExchangeOrderId("FF-FUNDED");
        deposit.setExchangeUsdtTx("already-sent-tx");

        when(deposits.findLockedById(44L)).thenReturn(deposit);

        var ex = assertThrows(
                UsdtDepositRetryClaimService.DepositRetryRejectedException.class,
                () -> service.claimForManualRetry(44L, UsdtExchangeProvider.BYBIT, 1001L, "ops_admin")
        );
        assertEquals("FUNDS_ALREADY_SENT", ex.getErrorCode());
        assertEquals("FF-FUNDED", deposit.getExchangeOrderId());
        assertEquals(DepositStatus.USDT_FF_REVIEW_REQUIRED, deposit.getStatus());
        verify(deposits, never()).saveAndFlush(any());
        verifyNoInteractions(reviewNotifications);
    }

    @Test
    void rejectsMissingDepositAndUnconfiguredProviders() {
        when(deposits.findLockedById(999L)).thenReturn(null);
        assertThrows(
                UsdtDepositRetryClaimService.DepositNotFoundException.class,
                () -> service.claimForManualRetry(999L, UsdtExchangeProvider.BYBIT, 1001L, "ops_admin")
        );

        when(exchangeSettings.isFixedFloatConfigured()).thenReturn(false);
        assertFalse(service.isProviderConfigured(UsdtExchangeProvider.FIXEDFLOAT));
        var ffEx = assertThrows(
                UsdtDepositRetryClaimService.DepositRetryRejectedException.class,
                () -> service.claimForManualRetry(42L, UsdtExchangeProvider.FIXEDFLOAT, 1001L, "ops_admin")
        );
        assertEquals("PROVIDER_UNAVAILABLE", ffEx.getErrorCode());

        bybitConfig.setApiKey("");
        assertFalse(service.isProviderConfigured(UsdtExchangeProvider.BYBIT));
        var bybitEx = assertThrows(
                UsdtDepositRetryClaimService.DepositRetryRejectedException.class,
                () -> service.claimForManualRetry(42L, UsdtExchangeProvider.BYBIT, 1001L, "ops_admin")
        );
        assertEquals("PROVIDER_UNAVAILABLE", bybitEx.getErrorCode());
    }

    @Test
    void rejectsFixedFloatWhenCollectionWalletMatchesDepositWallet() {
        DepositTransaction deposit = new DepositTransaction();
        deposit.setId(45L);
        deposit.setType(DepositType.USDT);
        deposit.setStatus(DepositStatus.USDT_EXCHANGE_PREPARATION_FAILED);
        deposit.setWalletTo(VALID_COLLECTION_WALLET);
        deposit.setOriginalAmount(20_000_000L);
        when(deposits.findLockedById(45L)).thenReturn(deposit);

        var ex = assertThrows(
                UsdtDepositRetryClaimService.DepositRetryRejectedException.class,
                () -> service.claimForManualRetry(45L, UsdtExchangeProvider.FIXEDFLOAT, 1001L, "ops_admin")
        );
        assertEquals("PROVIDER_UNAVAILABLE", ex.getErrorCode());
        verify(deposits, never()).saveAndFlush(any());
    }
}
