package org.ipan.nrgyrent.cron;

import lombok.RequiredArgsConstructor;
import lombok.extern.slf4j.Slf4j;
import org.ipan.nrgyrent.BybitConfig;
import org.ipan.nrgyrent.domain.model.CollectionWallet;
import org.ipan.nrgyrent.domain.model.DepositStatus;
import org.ipan.nrgyrent.domain.model.DepositTransaction;
import org.ipan.nrgyrent.domain.model.UsdtExchangeProvider;
import org.ipan.nrgyrent.domain.model.repository.CollectionWalletRepo;
import org.ipan.nrgyrent.domain.model.repository.DepositTransactionRepo;
import org.ipan.nrgyrent.domain.model.repository.FixedFloatReviewNotificationRepo;
import org.ipan.nrgyrent.domain.service.UsdtExchangeSettingsService;
import org.ipan.nrgyrent.telegram.utils.WalletTools;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

@Service
@RequiredArgsConstructor
@Slf4j
public class UsdtDepositRetryClaimService {
    private final DepositTransactionRepo deposits;
    private final FixedFloatReviewNotificationRepo reviewNotifications;
    private final CollectionWalletRepo collectionWallets;
    private final UsdtExchangeSettingsService exchangeSettings;
    private final BybitConfig bybitConfig;

    public record ClaimResult(
            Long depositId,
            UsdtExchangeProvider previousProvider,
            DepositStatus previousStatus,
            UsdtExchangeProvider targetProvider,
            String previousExchangeOrderId
    ) {
    }

    public static class DepositNotFoundException extends RuntimeException {
        public DepositNotFoundException(Long depositId) {
            super("Депозит #" + depositId + " не найден");
        }
    }

    public static class DepositRetryRejectedException extends RuntimeException {
        private final String errorCode;

        public DepositRetryRejectedException(String errorCode, String message) {
            super(message);
            this.errorCode = errorCode;
        }

        public String getErrorCode() {
            return errorCode;
        }
    }

    public String getProviderUnavailableReason(UsdtExchangeProvider provider) {
        if (provider == null) {
            return "Не указан провайдер обмена";
        }
        return switch (provider) {
            case BYBIT -> {
                if (!hasText(bybitConfig.getUsdtDepositAddress())
                        || !WalletTools.isValidTronAddress(bybitConfig.getUsdtDepositAddress().trim())) {
                    yield "Не настроен корректный USDT-адрес депозита Bybit";
                }
                if (!hasText(bybitConfig.getApiKey()) || !hasText(bybitConfig.getApiSecret())) {
                    yield "Не настроены API-ключи Bybit";
                }
                yield null;
            }
            case FIXEDFLOAT -> {
                if (!exchangeSettings.isFixedFloatConfigured()) {
                    yield "Не настроены API-ключи FixedFloat";
                }
                CollectionWallet collection = collectionWallets.findFirstByIsActive(true);
                if (collection == null
                        || !hasText(collection.getWalletAddress())
                        || collection.getWalletAddress().length() != 34
                        || !WalletTools.isValidTronAddress(collection.getWalletAddress())) {
                    yield "Не найден активный кошелёк сбора для выплат FixedFloat";
                }
                yield null;
            }
        };
    }

    public boolean isProviderConfigured(UsdtExchangeProvider provider) {
        return getProviderUnavailableReason(provider) == null;
    }

    @Transactional
    public ClaimResult claimForManualRetry(
            Long depositId,
            UsdtExchangeProvider targetProvider,
            Long adminTelegramId,
            String adminUsername
    ) {
        String unavailableReason = getProviderUnavailableReason(targetProvider);
        if (unavailableReason != null) {
            throw new DepositRetryRejectedException("PROVIDER_UNAVAILABLE", unavailableReason);
        }

        DepositTransaction deposit = deposits.findLockedById(depositId);
        if (deposit == null) {
            throw new DepositNotFoundException(depositId);
        }

        UsdtDepositRetryPolicy.Eligibility eligibility = UsdtDepositRetryPolicy.evaluate(deposit);
        if (!eligibility.retryable()) {
            throw new DepositRetryRejectedException(eligibility.reasonCode(), eligibility.reasonMessage());
        }

        if (targetProvider == UsdtExchangeProvider.FIXEDFLOAT) {
            CollectionWallet collection = collectionWallets.findFirstByIsActive(true);
            if (collection == null || collection.getWalletAddress() == null
                    || collection.getWalletAddress().equals(deposit.getWalletTo())) {
                throw new DepositRetryRejectedException(
                        "PROVIDER_UNAVAILABLE",
                        "Активный кошелёк сбора совпадает с кошельком депозита или не настроен"
                );
            }
        }

        UsdtExchangeProvider previousProvider = deposit.getExchangeProvider();
        DepositStatus previousStatus = deposit.getStatus();
        String previousExchangeOrderId = deposit.getExchangeOrderId();
        Long previousSystemOrderId = deposit.getSystemOrder() == null ? null : deposit.getSystemOrder().getId();

        // Clear stale pre-transfer exchange attempt fields so the target provider starts cleanly.
        deposit.setExchangeProvider(targetProvider);
        deposit.setStatus(DepositStatus.USDT_EXCHANGE_PREPARING);
        deposit.setExchangeOrderId(null);
        deposit.setExchangeOrderToken(null);
        deposit.setExchangeDepositAddress(null);
        deposit.setExchangePayoutAddress(null);
        deposit.setExchangeSendAmount(null);
        deposit.setExchangeUsdtTx(null);
        deposit.setBybitUsdtTx(null);
        deposit.setSystemOrder(null);
        deposit.setPreparationRetryCount(0);
        deposit.setNextPreparationRetryAt(null);

        deposits.saveAndFlush(deposit);
        reviewNotifications.deleteByIdDepositId(depositId);

        logger.info(
                "Admin manually retrying USDT deposit: depositId={}, adminTelegramId={}, adminUsername={}, "
                        + "previousStatus={}, previousProvider={}, previousExchangeOrderId={}, "
                        + "previousSystemOrderId={}, targetProvider={}",
                depositId,
                adminTelegramId,
                adminUsername,
                previousStatus,
                previousProvider,
                previousExchangeOrderId,
                previousSystemOrderId,
                targetProvider
        );

        return new ClaimResult(
                depositId,
                previousProvider,
                previousStatus,
                targetProvider,
                previousExchangeOrderId
        );
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}
