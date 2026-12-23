package org.ipan.nrgyrent.cron;

import org.ipan.nrgyrent.domain.model.DepositStatus;
import org.ipan.nrgyrent.domain.model.DepositTransaction;
import org.ipan.nrgyrent.domain.model.DepositType;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.EnumSource;
import org.junit.jupiter.params.provider.ValueSource;

import static org.junit.jupiter.api.Assertions.*;

class UsdtDepositRetryPolicyTest {

    private DepositTransaction baseUsdtDeposit(DepositStatus status) {
        DepositTransaction d = new DepositTransaction();
        d.setId(100L);
        d.setType(DepositType.USDT);
        d.setStatus(status);
        d.setOriginalAmount(20_000_000L); // 20 USDT
        d.setAmount(null);
        return d;
    }

    @ParameterizedTest
    @EnumSource(value = DepositStatus.class, names = {
            "USDT_ACKNOWLEDGED",
            "USDT_TOPUP_DISABLED",
            "USDT_EXCHANGE_PREPARATION_RETRY_PENDING",
            "USDT_EXCHANGE_PREPARATION_FAILED",
            "USDT_ENERGY_RENT_FAILED",
            "USDT_TRANSFERRED_TO_BYBIT_FAILED",
            "USDT_FF_REVIEW_REQUIRED"
    })
    void allowsPreTransferFailedOrHeldUsdtDeposits(DepositStatus status) {
        DepositTransaction deposit = baseUsdtDeposit(status);
        var eligibility = UsdtDepositRetryPolicy.evaluate(deposit);
        assertTrue(eligibility.retryable());
        assertNull(eligibility.reasonCode());
        assertNull(eligibility.listBlockedReason());
    }

    @ParameterizedTest
    @EnumSource(value = DepositStatus.class, names = {
            "USDT_EXCHANGE_PREPARING",
            "USDT_ENERGY_RENTED",
            "USDT_FF_TRANSFERRING",
            "USDT_FF_IN_PROGRESS"
    })
    void rejectsInProgressDepositsWithoutListClutter(DepositStatus status) {
        DepositTransaction deposit = baseUsdtDeposit(status);
        var eligibility = UsdtDepositRetryPolicy.evaluate(deposit);
        assertFalse(eligibility.retryable());
        assertEquals("STATUS_IN_PROGRESS", eligibility.reasonCode());
        assertNull(eligibility.listBlockedReason());
    }

    @ParameterizedTest
    @EnumSource(value = DepositStatus.class, names = {
            "USDT_TRANSFERRED_TO_BYBIT",
            "USDT_MOVED_TO_UTA",
            "USDT_MOVED_TO_UTA_FAILED",
            "USDT_MARKET_ORDER_PLACED",
            "USDT_MARKET_ORDER_PLACED_FAILED",
            "USDT_MARKET_ORDER_UNEXPECTED_STATUS"
    })
    void rejectsPostTransferBybitStatusesAndSurfacesReason(DepositStatus status) {
        DepositTransaction deposit = baseUsdtDeposit(status);
        var eligibility = UsdtDepositRetryPolicy.evaluate(deposit);
        assertFalse(eligibility.retryable());
        assertEquals("STATUS_NOT_RETRYABLE", eligibility.reasonCode());
        assertNotNull(eligibility.listBlockedReason());
    }

    @Test
    void rejectsTrxAndCompletedDepositsSilentlyInList() {
        DepositTransaction trx = new DepositTransaction();
        trx.setType(DepositType.TRX);
        trx.setStatus(DepositStatus.COMPLETED);
        trx.setAmount(10_000_000L);
        var trxElig = UsdtDepositRetryPolicy.evaluate(trx);
        assertFalse(trxElig.retryable());
        assertEquals("NOT_USDT_DEPOSIT", trxElig.reasonCode());
        assertNull(trxElig.listBlockedReason());

        for (DepositStatus done : new DepositStatus[]{DepositStatus.COMPLETED, DepositStatus.USDT_ORDER_COMPLETED}) {
            DepositTransaction d = baseUsdtDeposit(done);
            var elig = UsdtDepositRetryPolicy.evaluate(d);
            assertFalse(elig.retryable());
            assertEquals("ALREADY_COMPLETED", elig.reasonCode());
            assertNull(elig.listBlockedReason());
        }

        DepositTransaction credited = baseUsdtDeposit(DepositStatus.USDT_EXCHANGE_PREPARATION_FAILED);
        credited.setAmount(50_000_000L);
        var credElig = UsdtDepositRetryPolicy.evaluate(credited);
        assertFalse(credElig.retryable());
        assertEquals("ALREADY_COMPLETED", credElig.reasonCode());
    }

    @Test
    void rejectsFfReviewWhenOutboundTxExists() {
        DepositTransaction d = baseUsdtDeposit(DepositStatus.USDT_FF_REVIEW_REQUIRED);
        d.setExchangeUsdtTx("tx-sent-to-ff");
        var eligibility = UsdtDepositRetryPolicy.evaluate(d);
        assertFalse(eligibility.retryable());
        assertEquals("FUNDS_ALREADY_SENT", eligibility.reasonCode());
        assertNotNull(eligibility.listBlockedReason());
    }

    @Test
    void rejectsAnyDepositWithOutboundTransferOrOrderArtifact() {
        DepositTransaction withBybitTx = baseUsdtDeposit(DepositStatus.USDT_TRANSFERRED_TO_BYBIT_FAILED);
        withBybitTx.setBybitUsdtTx("bybit-tx");
        assertEquals("FUNDS_ALREADY_SENT", UsdtDepositRetryPolicy.evaluate(withBybitTx).reasonCode());

        DepositTransaction withTrxPayout = baseUsdtDeposit(DepositStatus.USDT_EXCHANGE_PREPARATION_FAILED);
        withTrxPayout.setExchangeTrxTx("trx-payout");
        assertEquals("FUNDS_ALREADY_SENT", UsdtDepositRetryPolicy.evaluate(withTrxPayout).reasonCode());

        DepositTransaction withBybitTransfer = baseUsdtDeposit(DepositStatus.USDT_EXCHANGE_PREPARATION_FAILED);
        withBybitTransfer.setBybitTransferId("tr-1");
        assertEquals("FUNDS_ALREADY_SENT", UsdtDepositRetryPolicy.evaluate(withBybitTransfer).reasonCode());

        DepositTransaction withBybitOrder = baseUsdtDeposit(DepositStatus.USDT_EXCHANGE_PREPARATION_FAILED);
        withBybitOrder.setBybitOrderId("ord-1");
        assertEquals("FUNDS_ALREADY_SENT", UsdtDepositRetryPolicy.evaluate(withBybitOrder).reasonCode());
    }

    @ParameterizedTest
    @ValueSource(longs = {0L, 1_000_000L, 1_500_000L})
    void rejectsAmountsNotCoveringBotFee(long originalAmount) {
        DepositTransaction d = baseUsdtDeposit(DepositStatus.USDT_EXCHANGE_PREPARATION_FAILED);
        d.setOriginalAmount(originalAmount);
        var eligibility = UsdtDepositRetryPolicy.evaluate(d);
        assertFalse(eligibility.retryable());
        assertEquals("AMOUNT_TOO_SMALL", eligibility.reasonCode());
        assertNotNull(eligibility.listBlockedReason());
    }
}
