package org.ipan.nrgyrent.fixedfloat;

import jakarta.persistence.EntityManager;
import org.ipan.nrgyrent.domain.model.*;
import org.ipan.nrgyrent.domain.model.repository.*;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.jdbc.AutoConfigureTestDatabase;
import org.springframework.boot.test.autoconfigure.orm.jpa.DataJpaTest;
import org.springframework.context.annotation.Import;
import org.springframework.boot.test.mock.mockito.MockBean;
import org.ipan.nrgyrent.telegram.TelegramMessages;
import org.ipan.nrgyrent.telegram.state.TelegramState;
import org.ipan.nrgyrent.telegram.state.UserState;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

@DataJpaTest(properties = {
        "spring.liquibase.enabled=false",
        "spring.jpa.hibernate.ddl-auto=create-drop",
        "spring.jpa.properties.hibernate.dialect=org.hibernate.dialect.H2Dialect",
        "spring.datasource.url=jdbc:h2:mem:fixedfloat;MODE=PostgreSQL;NON_KEYWORDS=VALUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa", "spring.datasource.password="
})
@AutoConfigureTestDatabase(replace = AutoConfigureTestDatabase.Replace.NONE)
@Import({FixedFloatSettlementService.class, FixedFloatReviewNotificationService.class})
class FixedFloatPersistenceTest {
    @Autowired DepositTransactionRepo deposits;
    @Autowired BalanceRepo balances;
    @Autowired FixedFloatSettlementService settlement;
    @Autowired EntityManager em;
    @Autowired FixedFloatReviewNotificationService reviewNotifications;
    @Autowired FixedFloatReviewNotificationRepo notificationReceipts;
    @MockBean TelegramMessages messages;
    @MockBean TelegramState state;

    @Test void reviewDeliveryReceiptsSurviveReloadAndAreSeparateForEachRecipient() {
        DepositTransaction deposit = FixedFloatSettlementServiceTest.deposit();
        deposit.setId(null);
        deposit.setWalletFrom("sender");
        deposit.setTxId("review-usdt-tx");
        deposit.setAmount(0L);
        deposit.setStatus(DepositStatus.USDT_FF_REVIEW_REQUIRED);
        deposits.saveAndFlush(deposit);
        Long id = deposit.getId();
        UserState first = mock(UserState.class);
        UserState second = mock(UserState.class);
        when(state.getOrCreateUserState(99L)).thenReturn(first);
        when(state.getOrCreateUserState(100L)).thenReturn(second);

        reviewNotifications.notifyOnce(id, 99L);
        em.clear();
        reviewNotifications.notifyOnce(id, 99L);
        reviewNotifications.notifyOnce(id, 100L);
        em.clear();

        verify(messages).sendFixedFloatReviewNotification(eq(first), any());
        verify(messages).sendFixedFloatReviewNotification(eq(second), any());
        assertNotNull(notificationReceipts.findById(new FixedFloatReviewNotification.Id(id, 99L)).orElseThrow().getSentAt());
        assertNotNull(notificationReceipts.findById(new FixedFloatReviewNotification.Id(id, 100L)).orElseThrow().getSentAt());

        notificationReceipts.deleteByIdDepositId(id);
        em.flush();
        em.clear();
        assertTrue(notificationReceipts.findById(new FixedFloatReviewNotification.Id(id, 99L)).isEmpty());
        assertTrue(notificationReceipts.findById(new FixedFloatReviewNotification.Id(id, 100L)).isEmpty());
    }

    @Test void settlementPersistsOnceAndIncrementsBalanceVersion() {
        Balance balance = new Balance();
        balance.setDepositAddress("user-wallet");
        balance.setSunBalance(1_000_000L);
        balances.saveAndFlush(balance);
        Long oldVersion = balance.getVersion();
        Long balanceId = balance.getId();

        DepositTransaction d = FixedFloatSettlementServiceTest.deposit();
        d.setId(null);
        d.setWalletFrom("sender");
        d.setTxId("original-usdt-tx");
        d.setAmount(0L);
        deposits.saveAndFlush(d);
        Long id = d.getId();
        em.clear();

        settlement.settle(id, FixedFloatSettlementServiceTest.order("DONE"));
        em.flush();
        em.clear();
        assertNull(settlement.settle(id, FixedFloatSettlementServiceTest.order("DONE")));
        assertEquals(24_904_938L, balances.findById(balanceId).orElseThrow().getSunBalance());
        assertEquals(oldVersion + 1, balances.findById(balanceId).orElseThrow().getVersion());
        assertEquals(DepositStatus.COMPLETED, deposits.findById(id).orElseThrow().getStatus());
    }

    @Test void transferClaimSucceedsOnlyOnce() {
        DepositTransaction d = FixedFloatSettlementServiceTest.deposit();
        d.setId(null);
        d.setWalletFrom("sender");
        d.setTxId("claim-usdt-tx");
        d.setAmount(0L);
        d.setStatus(DepositStatus.USDT_ENERGY_RENTED);
        deposits.saveAndFlush(d);
        assertEquals(1, deposits.transitionStatus(d.getId(), DepositStatus.USDT_ENERGY_RENTED, DepositStatus.USDT_FF_TRANSFERRING));
        assertEquals(0, deposits.transitionStatus(d.getId(), DepositStatus.USDT_ENERGY_RENTED, DepositStatus.USDT_FF_TRANSFERRING));
    }

    @Test void findsOnlyDuePreparationRetriesAndIgnoresTerminalFailures() {
        var now = java.time.Instant.parse("2026-12-08T14:00:00Z");

        DepositTransaction due = new DepositTransaction();
        due.setWalletTo("user-wallet");
        due.setWalletFrom("sender");
        due.setTxId("due-retry-tx");
        due.setAmount(0L);
        due.setType(DepositType.USDT);
        due.setExchangeProvider(UsdtExchangeProvider.FIXEDFLOAT);
        due.setStatus(DepositStatus.USDT_EXCHANGE_PREPARATION_RETRY_PENDING);
        due.setPreparationRetryCount(1);
        due.setNextPreparationRetryAt(now.minusSeconds(1));
        deposits.saveAndFlush(due);

        DepositTransaction future = new DepositTransaction();
        future.setWalletTo("user-wallet");
        future.setWalletFrom("sender");
        future.setTxId("future-retry-tx");
        future.setAmount(0L);
        future.setType(DepositType.USDT);
        future.setExchangeProvider(UsdtExchangeProvider.FIXEDFLOAT);
        future.setStatus(DepositStatus.USDT_EXCHANGE_PREPARATION_RETRY_PENDING);
        future.setPreparationRetryCount(1);
        future.setNextPreparationRetryAt(now.plusSeconds(60));
        deposits.saveAndFlush(future);

        DepositTransaction terminalFailed = new DepositTransaction();
        terminalFailed.setWalletTo("user-wallet");
        terminalFailed.setWalletFrom("sender");
        terminalFailed.setTxId("terminal-failed-tx");
        terminalFailed.setAmount(0L);
        terminalFailed.setType(DepositType.USDT);
        terminalFailed.setExchangeProvider(UsdtExchangeProvider.FIXEDFLOAT);
        terminalFailed.setStatus(DepositStatus.USDT_EXCHANGE_PREPARATION_FAILED);
        terminalFailed.setNextPreparationRetryAt(null);
        deposits.saveAndFlush(terminalFailed);

        em.clear();

        var found = deposits.findByStatusAndNextPreparationRetryAtLessThanEqual(
                DepositStatus.USDT_EXCHANGE_PREPARATION_RETRY_PENDING, now);
        assertEquals(1, found.size());
        assertEquals(due.getId(), found.get(0).getId());
    }
}
