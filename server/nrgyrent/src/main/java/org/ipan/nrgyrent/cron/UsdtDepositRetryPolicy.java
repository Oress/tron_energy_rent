package org.ipan.nrgyrent.cron;

import org.ipan.nrgyrent.UsdtDepositConfig;
import org.ipan.nrgyrent.domain.model.DepositStatus;
import org.ipan.nrgyrent.domain.model.DepositTransaction;
import org.ipan.nrgyrent.domain.model.DepositType;

import java.util.EnumSet;
import java.util.Set;

/**
 * Single source of truth for whether a USDT deposit can be safely restarted
 * from the beginning with an arbitrary exchange provider.
 */
public final class UsdtDepositRetryPolicy {
    private static final long BOT_FEE_MICRO_USDT =
            UsdtDepositConfig.BOT_FEE_USDT.movePointRight(6).longValueExact();

    public static final Set<DepositStatus> ALLOWED_RETRY_STATUSES = EnumSet.of(
            DepositStatus.USDT_ACKNOWLEDGED,
            DepositStatus.USDT_TOPUP_DISABLED,
            DepositStatus.USDT_EXCHANGE_PREPARATION_RETRY_PENDING,
            DepositStatus.USDT_EXCHANGE_PREPARATION_FAILED,
            DepositStatus.USDT_ENERGY_RENT_FAILED,
            DepositStatus.USDT_TRANSFERRED_TO_BYBIT_FAILED,
            DepositStatus.USDT_FF_REVIEW_REQUIRED
    );

    public static final Set<DepositStatus> IN_PROGRESS_STATUSES = EnumSet.of(
            DepositStatus.USDT_EXCHANGE_PREPARING,
            DepositStatus.USDT_ENERGY_RENTED,
            DepositStatus.USDT_FF_TRANSFERRING,
            DepositStatus.USDT_FF_IN_PROGRESS
    );

    private UsdtDepositRetryPolicy() {
    }

    public record Eligibility(
            boolean retryable,
            String reasonCode,
            String reasonMessage,
            boolean surfaceReasonInList
    ) {
        public static Eligibility allowed() {
            return new Eligibility(true, null, null, false);
        }

        public static Eligibility blocked(String reasonCode, String reasonMessage, boolean surfaceReasonInList) {
            return new Eligibility(false, reasonCode, reasonMessage, surfaceReasonInList);
        }

        public String listBlockedReason() {
            return surfaceReasonInList ? reasonMessage : null;
        }
    }

    public static Eligibility evaluate(DepositTransaction deposit) {
        if (deposit == null) {
            return Eligibility.blocked("DEPOSIT_NOT_FOUND", "Депозит не найден", false);
        }
        return evaluate(
                deposit.getType(),
                deposit.getStatus(),
                deposit.getAmount(),
                deposit.getOriginalAmount(),
                deposit.getExchangeUsdtTx(),
                deposit.getBybitUsdtTx(),
                deposit.getExchangeTrxTx(),
                deposit.getBybitTransferId(),
                deposit.getBybitOrderId()
        );
    }

    public static Eligibility evaluateRaw(
            String depositType,
            String status,
            Long amount,
            Long originalAmount,
            String exchangeUsdtTx,
            String bybitUsdtTx,
            String exchangeTrxTx,
            String bybitTransferId,
            String bybitOrderId
    ) {
        DepositType parsedType = parseEnum(DepositType.class, depositType);
        DepositStatus parsedStatus = parseEnum(DepositStatus.class, status);
        return evaluate(
                parsedType,
                parsedStatus,
                amount,
                originalAmount,
                exchangeUsdtTx,
                bybitUsdtTx,
                exchangeTrxTx,
                bybitTransferId,
                bybitOrderId
        );
    }

    public static Eligibility evaluate(
            DepositType type,
            DepositStatus status,
            Long amount,
            Long originalAmount,
            String exchangeUsdtTx,
            String bybitUsdtTx,
            String exchangeTrxTx,
            String bybitTransferId,
            String bybitOrderId
    ) {
        if (type != DepositType.USDT) {
            return Eligibility.blocked(
                    "NOT_USDT_DEPOSIT",
                    "Перезапуск доступен только для USDT-депозитов",
                    false
            );
        }

        if (status == DepositStatus.COMPLETED
                || status == DepositStatus.USDT_ORDER_COMPLETED
                || (amount != null && amount > 0L)) {
            return Eligibility.blocked(
                    "ALREADY_COMPLETED",
                    "Депозит уже завершён и зачислен на баланс",
                    false
            );
        }

        if (hasText(exchangeUsdtTx)
                || hasText(bybitUsdtTx)
                || hasText(exchangeTrxTx)
                || hasText(bybitTransferId)
                || hasText(bybitOrderId)) {
            return Eligibility.blocked(
                    "FUNDS_ALREADY_SENT",
                    "USDT уже отправлены в обменник — автоматический перезапуск заблокирован во избежание двойной отправки",
                    true
            );
        }

        if (originalAmount == null || originalAmount <= BOT_FEE_MICRO_USDT) {
            return Eligibility.blocked(
                    "AMOUNT_TOO_SMALL",
                    "Сумма депозита не покрывает комиссию бота (1.50 USDT)",
                    true
            );
        }

        if (status != null && IN_PROGRESS_STATUSES.contains(status)) {
            return Eligibility.blocked(
                    "STATUS_IN_PROGRESS",
                    "Депозит находится в обработке — перезапуск недоступен",
                    false
            );
        }

        if (status == null || !ALLOWED_RETRY_STATUSES.contains(status)) {
            return Eligibility.blocked(
                    "STATUS_NOT_RETRYABLE",
                    "Текущий статус депозита не поддерживает автоматический перезапуск",
                    true
            );
        }

        return Eligibility.allowed();
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static <E extends Enum<E>> E parseEnum(Class<E> enumType, String raw) {
        if (!hasText(raw)) {
            return null;
        }
        try {
            return Enum.valueOf(enumType, raw.trim());
        } catch (IllegalArgumentException e) {
            return null;
        }
    }
}
