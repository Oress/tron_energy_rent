package org.ipan.nrgyrent.cron;

import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;
import org.ipan.nrgyrent.UsdtDepositConfig;
import org.ipan.nrgyrent.domain.model.DepositStatus;
import org.ipan.nrgyrent.domain.model.DepositTransaction;
import org.ipan.nrgyrent.domain.model.DepositType;
import org.ipan.nrgyrent.domain.model.UsdtExchangeProvider;
import org.ipan.nrgyrent.domain.model.repository.DepositTransactionRepo;
import org.ipan.nrgyrent.domain.service.UsdtExchangeSettingsService;
import org.ipan.nrgyrent.telegram.TelegramMessages;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.scheduling.annotation.Async;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.time.Clock;
import java.time.Duration;
import java.time.Instant;
import java.util.List;
import java.util.concurrent.Executor;

@Slf4j
@Component
public class UsdtDepositOrchestrator {
    private final UsdtDepositHelper usdtDepositHelper;
    private final DepositTransactionRepo depositTransactionRepo;
    private final List<UsdtExchangeStrategy> strategies;
    private final UsdtDepositConfig usdtDepositConfig;
    private final UsdtExchangeSettingsService exchangeSettings;
    private final TelegramMessages telegramMessages;
    private final Long tgGroupId;
    private final Clock clock;
    private final Executor usdtDepositExecutor;

    @Autowired
    public UsdtDepositOrchestrator(UsdtDepositHelper usdtDepositHelper,
                                   DepositTransactionRepo depositTransactionRepo,
                                   List<UsdtExchangeStrategy> strategies,
                                   UsdtDepositConfig usdtDepositConfig,
                                   UsdtExchangeSettingsService exchangeSettings,
                                   TelegramMessages telegramMessages,
                                   @Value("${app.notification.tggroupid}") Long tgGroupId,
                                   @Qualifier(CronJobConfig.USDT_DEPOSIT_EXECUTOR) Executor usdtDepositExecutor) {
        this(usdtDepositHelper, depositTransactionRepo, strategies, usdtDepositConfig,
                exchangeSettings, telegramMessages, tgGroupId, Clock.systemUTC(), usdtDepositExecutor);
    }

    UsdtDepositOrchestrator(UsdtDepositHelper usdtDepositHelper,
                            DepositTransactionRepo depositTransactionRepo,
                            List<UsdtExchangeStrategy> strategies,
                            UsdtDepositConfig usdtDepositConfig,
                            UsdtExchangeSettingsService exchangeSettings,
                            TelegramMessages telegramMessages,
                            Long tgGroupId,
                            Clock clock) {
        this(usdtDepositHelper, depositTransactionRepo, strategies, usdtDepositConfig,
                exchangeSettings, telegramMessages, tgGroupId, clock, Runnable::run);
    }

    UsdtDepositOrchestrator(UsdtDepositHelper usdtDepositHelper,
                            DepositTransactionRepo depositTransactionRepo,
                            List<UsdtExchangeStrategy> strategies,
                            UsdtDepositConfig usdtDepositConfig,
                            UsdtExchangeSettingsService exchangeSettings,
                            TelegramMessages telegramMessages,
                            Long tgGroupId,
                            Clock clock,
                            Executor usdtDepositExecutor) {
        this.usdtDepositHelper = usdtDepositHelper;
        this.depositTransactionRepo = depositTransactionRepo;
        this.strategies = strategies;
        this.usdtDepositConfig = usdtDepositConfig;
        this.exchangeSettings = exchangeSettings;
        this.telegramMessages = telegramMessages;
        this.tgGroupId = tgGroupId;
        this.clock = clock;
        this.usdtDepositExecutor = usdtDepositExecutor;
    }

    @SneakyThrows
    public void startOrchestrateUsdtDeposit(Long depositTransactionId) {
        DepositTransaction depositTransaction = depositTransactionRepo.findById(depositTransactionId).get();

        if (!DepositType.USDT.equals(depositTransaction.getType())) {
            logger.error("Deposit transaction type is not USDT: {}", depositTransaction.getType());
            return;
        }

        if (depositTransaction.getStatus() != DepositStatus.USDT_ACKNOWLEDGED) {
            return;
        }

        // Hold new deposits when USDT topups are disabled.
        if (!usdtDepositConfig.isEnabled()) {
            logger.warn("USDT topup is disabled. Putting deposit on hold: id: {} txId: {}",
                    depositTransaction.getId(), depositTransaction.getTxId());
            depositTransaction.setStatus(DepositStatus.USDT_TOPUP_DISABLED);
            depositTransactionRepo.save(depositTransaction);
            telegramMessages.sendUsdtTopupDisabledAdmin(tgGroupId, depositTransaction);
            return;
        }

        if (depositTransactionRepo.transitionStatus(depositTransactionId, DepositStatus.USDT_ACKNOWLEDGED,
                DepositStatus.USDT_EXCHANGE_PREPARING) != 1) {
            return;
        }
        depositTransaction.setStatus(DepositStatus.USDT_EXCHANGE_PREPARING);
        depositTransaction.setExchangeProvider(exchangeSettings.currentProvider());
        depositTransaction.setNextPreparationRetryAt(null);
        depositTransactionRepo.save(depositTransaction);
        logger.info("USDT exchange preparing: depositId={}, provider={}, originalTx={}, originalMicroUsdt={}",
                depositTransactionId, depositTransaction.getExchangeProvider(), depositTransaction.getTxId(),
                depositTransaction.getOriginalAmount());
        try {
            prepareAndRentEnergy(depositTransaction);
        } catch (Exception e) {
            handlePreparationFailure(depositTransaction, e);
        }
    }

    @Scheduled(fixedDelayString = "${app.deposit.usdt.preparation-retry-poll-ms:30000}")
    public void retryFailedPreparations() {
        if (!usdtDepositConfig.isEnabled()) {
            return;
        }
        List<DepositTransaction> due = depositTransactionRepo.findByStatusAndNextPreparationRetryAtLessThanEqual(
                DepositStatus.USDT_EXCHANGE_PREPARATION_RETRY_PENDING, clock.instant());
        for (DepositTransaction deposit : due) {
            retryPrepareUsdtDeposit(deposit.getId());
        }
    }

    public void retryPrepareUsdtDeposit(Long depositTransactionId) {
        if (!usdtDepositConfig.isEnabled()) {
            return;
        }
        if (depositTransactionRepo.transitionStatus(depositTransactionId,
                DepositStatus.USDT_EXCHANGE_PREPARATION_RETRY_PENDING,
                DepositStatus.USDT_EXCHANGE_PREPARING) != 1) {
            return;
        }
        DepositTransaction depositTransaction = depositTransactionRepo.findById(depositTransactionId).orElse(null);
        if (depositTransaction == null) {
            return;
        }
        if (!DepositType.USDT.equals(depositTransaction.getType())) {
            logger.error("Deposit transaction type is not USDT: {}", depositTransaction.getType());
            return;
        }
        depositTransaction.setStatus(DepositStatus.USDT_EXCHANGE_PREPARING);
        depositTransaction.setNextPreparationRetryAt(null);
        depositTransactionRepo.save(depositTransaction);
        if (!hasCleanPreparationState(depositTransaction)) {
            markPreparationFailed(depositTransaction,
                    new IllegalStateException("Deposit already has exchange or energy artifacts"));
            return;
        }
        int attempt = retryCount(depositTransaction) + 1;
        logger.info("USDT exchange preparation retrying: depositId={}, provider={}, attempt={}, originalTx={}, originalMicroUsdt={}",
                depositTransactionId, depositTransaction.getExchangeProvider(), attempt,
                depositTransaction.getTxId(), depositTransaction.getOriginalAmount());
        try {
            prepareAndRentEnergy(depositTransaction);
            logger.info("USDT exchange preparation recovered on retry: depositId={}, provider={}, exchangeOrderId={}, attempt={}",
                    depositTransactionId, depositTransaction.getExchangeProvider(),
                    depositTransaction.getExchangeOrderId(), attempt);
        } catch (Exception e) {
            handlePreparationFailure(depositTransaction, e);
        }
    }

    public void executeClaimedManualRetryAsync(Long depositTransactionId) {
        try {
            usdtDepositExecutor.execute(() -> executeClaimedManualRetry(depositTransactionId));
        } catch (RuntimeException e) {
            logger.error("Failed to dispatch manual USDT deposit retry task: depositId={}", depositTransactionId, e);
            depositTransactionRepo.findById(depositTransactionId).ifPresent(deposit -> {
                if (deposit.getStatus() == DepositStatus.USDT_EXCHANGE_PREPARING) {
                    markPreparationFailed(deposit, e);
                }
            });
        }
    }

    void executeClaimedManualRetry(Long depositTransactionId) {
        DepositTransaction depositTransaction = depositTransactionRepo.findById(depositTransactionId).orElse(null);
        if (depositTransaction == null) {
            logger.warn("Manual USDT deposit retry skipped; deposit not found: depositId={}", depositTransactionId);
            return;
        }
        if (!DepositType.USDT.equals(depositTransaction.getType())) {
            logger.error("Deposit transaction type is not USDT: {}", depositTransaction.getType());
            return;
        }
        if (depositTransaction.getStatus() != DepositStatus.USDT_EXCHANGE_PREPARING) {
            logger.debug("Manual USDT deposit retry skipped; unexpected status: depositId={}, status={}",
                    depositTransactionId, depositTransaction.getStatus());
            return;
        }
        logger.info("USDT exchange manual retry preparing: depositId={}, provider={}, originalTx={}, originalMicroUsdt={}",
                depositTransactionId, depositTransaction.getExchangeProvider(),
                depositTransaction.getTxId(), depositTransaction.getOriginalAmount());
        try {
            prepareAndRentEnergy(depositTransaction);
            logger.info("USDT exchange manual retry prepared: depositId={}, provider={}, exchangeOrderId={}, status={}",
                    depositTransactionId, depositTransaction.getExchangeProvider(),
                    depositTransaction.getExchangeOrderId(), depositTransaction.getStatus());
        } catch (Exception e) {
            handlePreparationFailure(depositTransaction, e);
        }
    }

    private void prepareAndRentEnergy(DepositTransaction depositTransaction) throws InterruptedException {
        String destination = strategy(depositTransaction).prepare(depositTransaction);
        usdtDepositHelper.tryActivateWallet(depositTransaction);
        Thread.sleep(2000);
        usdtDepositHelper.rentEnergyForUsdtTransfer(depositTransaction, destination);
    }

    private void handlePreparationFailure(DepositTransaction depositTransaction, Exception e) {
        if (e instanceof InterruptedException) Thread.currentThread().interrupt();
        int retriesScheduledSoFar = retryCount(depositTransaction);
        int maxRetries = Math.max(0, usdtDepositConfig.getPreparationMaxRetries());
        if (usdtDepositConfig.isEnabled()
                && isRetryablePreparationFailure(depositTransaction, e)
                && retriesScheduledSoFar < maxRetries) {
            int nextRetryNumber = retriesScheduledSoFar + 1;
            Instant nextRetryAt = clock.instant().plus(computeRetryDelay(nextRetryNumber));
            depositTransaction.setStatus(DepositStatus.USDT_EXCHANGE_PREPARATION_RETRY_PENDING);
            depositTransaction.setPreparationRetryCount(nextRetryNumber);
            depositTransaction.setNextPreparationRetryAt(nextRetryAt);
            depositTransactionRepo.save(depositTransaction);
            logger.warn("USDT exchange preparation failed transiently; scheduled retry {}/{}: depositId={}, provider={}, nextRetryAt={}",
                    nextRetryNumber, maxRetries, depositTransaction.getId(), depositTransaction.getExchangeProvider(), nextRetryAt, e);
            return;
        }
        markPreparationFailed(depositTransaction, e);
    }

    private void markPreparationFailed(DepositTransaction depositTransaction, Exception e) {
        int attempts = retryCount(depositTransaction) + 1;
        depositTransaction.setStatus(DepositStatus.USDT_EXCHANGE_PREPARATION_FAILED);
        depositTransaction.setNextPreparationRetryAt(null);
        depositTransactionRepo.save(depositTransaction);
        logger.error("USDT exchange preparation failed: depositId={}, provider={}, exchangeOrderId={}, attempts={}",
                depositTransaction.getId(), depositTransaction.getExchangeProvider(),
                depositTransaction.getExchangeOrderId(), attempts, e);
        try {
            telegramMessages.sendUsdtExchangePreparationFailedAdmin(tgGroupId, depositTransaction, attempts, summarizeError(e));
        } catch (Exception alertError) {
            logger.error("Failed to send USDT preparation failure admin alert: depositId={}",
                    depositTransaction.getId(), alertError);
        }
    }

    private boolean isRetryablePreparationFailure(DepositTransaction deposit, Exception e) {
        if (e instanceof InterruptedException || e instanceof IllegalArgumentException) {
            return false;
        }
        return hasCleanPreparationState(deposit) && hasCause(e, IOException.class);
    }

    private boolean hasCleanPreparationState(DepositTransaction deposit) {
        return deposit.getExchangeOrderId() == null
                && deposit.getExchangeDepositAddress() == null
                && deposit.getExchangeUsdtTx() == null
                && deposit.getBybitUsdtTx() == null
                && deposit.getSystemOrder() == null;
    }

    private Duration computeRetryDelay(int retryNumber) {
        Duration base = usdtDepositConfig.getPreparationRetryInitialDelay();
        if (base == null || base.isNegative() || base.isZero()) {
            base = Duration.ofMinutes(1);
        }
        int shift = Math.min(Math.max(retryNumber - 1, 0), 10);
        return base.multipliedBy(1L << shift);
    }

    private static int retryCount(DepositTransaction deposit) {
        return deposit.getPreparationRetryCount() == null ? 0 : deposit.getPreparationRetryCount();
    }

    private static boolean hasCause(Throwable error, Class<? extends Throwable> type) {
        Throwable current = error;
        while (current != null) {
            if (type.isInstance(current)) {
                return true;
            }
            Throwable next = current.getCause();
            if (next == current) {
                break;
            }
            current = next;
        }
        return false;
    }

    static String summarizeError(Throwable error) {
        if (error == null) return "Unknown error";
        Throwable root = error;
        while (root.getCause() != null && root.getCause() != root) {
            root = root.getCause();
        }
        if (root == error) {
            return error.getClass().getSimpleName();
        }
        return error.getClass().getSimpleName() + " (" + root.getClass().getSimpleName() + ")";
    }

    @Async(CronJobConfig.USDT_DEPOSIT_EXECUTOR)
    public void continueOrchestrateUsdtDepositWithOrderId(String orderCorrelationId) {
        try {
            logger.debug("USDT exchange callback received; waiting for energy: energyOrderId={}", orderCorrelationId);
            // just in case depositTransaction can be locked.
            // and wait for actual energy delegation.
            Thread.sleep(50000);

            DepositTransaction depositTransaction = depositTransactionRepo.findBySystemOrderCorrelationId(orderCorrelationId);

            if (depositTransaction == null || depositTransaction.getStatus() != DepositStatus.USDT_ENERGY_RENTED) {
                logger.debug("USDT exchange callback skipped: energyOrderId={}, depositId={}, status={}",
                        orderCorrelationId, depositTransaction == null ? null : depositTransaction.getId(),
                        depositTransaction == null ? null : depositTransaction.getStatus());
                return;
            }
            logger.info("USDT exchange continuing: depositId={}, provider={}, exchangeOrderId={}, energyOrderId={}",
                    depositTransaction.getId(), depositTransaction.getExchangeProvider(),
                    depositTransaction.getExchangeOrderId(), orderCorrelationId);
            strategy(depositTransaction).exchange(depositTransaction);
        } catch (Exception e) {
            if (e instanceof InterruptedException) Thread.currentThread().interrupt();
            logger.error("Error during USDT deposit orchestration for order: {}", orderCorrelationId, e);
        }
    }

    private UsdtExchangeStrategy strategy(DepositTransaction deposit) {
        // Rows created before provider selection was introduced belong to Bybit.
        UsdtExchangeProvider provider = deposit.getExchangeProvider() == null
                ? UsdtExchangeProvider.BYBIT : deposit.getExchangeProvider();
        return strategies.stream().filter(s -> s.provider() == provider).findFirst()
                .orElseThrow(() -> new IllegalStateException("Missing USDT exchange strategy: " + provider));
    }
}
