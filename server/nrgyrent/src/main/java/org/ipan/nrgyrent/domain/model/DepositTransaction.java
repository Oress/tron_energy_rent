package org.ipan.nrgyrent.domain.model;

import jakarta.persistence.*;
import lombok.Getter;
import lombok.Setter;

import java.math.BigDecimal;
import java.time.Instant;

@Entity
@Getter
@Setter
@Table(name = "nrg_deposit_transactions")
public class DepositTransaction {
    @Id
    @GeneratedValue(strategy = GenerationType.SEQUENCE, generator = "nrg_deposit_transactions_seq")
    @SequenceGenerator(name = "nrg_deposit_transactions_seq", sequenceName = "nrg_deposit_transactions_seq", allocationSize = 1)
    private Long id;

    @Column(name = "wallet_to", nullable = false)
    private String walletTo;

    @Column(name = "wallet_from", nullable = false)
    private String walletFrom;

    @Column(nullable = false)
    private Long amount;

    @OneToOne
    @JoinColumn(name = "order_id")
    private Order systemOrder;

    @Column(name = "tx_id", nullable = false, unique = true)
    private String txId;

    @Enumerated(EnumType.STRING)
    private DepositType type;

    @Column(name = "original_amount")
    private Long originalAmount;

    // for usdt deposits, because it involves multiple steps
    @Enumerated(EnumType.STRING)
    private DepositStatus status;

    @Enumerated(EnumType.STRING)
    @Column(name = "exchange_provider")
    private UsdtExchangeProvider exchangeProvider;

    @Column(name = "exchange_order_id")
    private String exchangeOrderId;

    @Column(name = "exchange_order_token")
    private String exchangeOrderToken;

    @Column(name = "exchange_deposit_address")
    private String exchangeDepositAddress;

    @Column(name = "exchange_payout_address")
    private String exchangePayoutAddress;

    @Column(name = "exchange_send_amount")
    private Long exchangeSendAmount;

    @Column(name = "exchange_usdt_tx")
    private String exchangeUsdtTx;

    @Column(name = "exchange_trx_tx")
    private String exchangeTrxTx;

    @Column(name = "usdt_to_trx_rate", precision = 20, scale = 6)
    private BigDecimal trxToUsdtRate;

    @Column(name = "activation_fee_sun") // 1.1 TRX in case of inactive wallet
    private Long activationFeeSun;

    @Column(name = "bybit_usdt_tx")
    private String bybitUsdtTx;

    @Column(name = "bybit_fee_sun") // 0.15 % ?
    private Long bybitFeeSun;

    @Column(name = "bybit_transfer_id")
    private String bybitTransferId;

    @Column(name = "bybit_order_id")
    private String bybitOrderId;

    @Column
    private Long timestamp;

    @Column(name = "preparation_retry_count", nullable = false)
    private Integer preparationRetryCount = 0;

    @Column(name = "next_preparation_retry_at")
    private Instant nextPreparationRetryAt;

    public boolean includeWalletActivationFee() {
        return DepositType.USDT.equals(type) && activationFeeSun != null && activationFeeSun > 0;
    }

    public Long getActivationFeeSun() {
        return activationFeeSun == null ? 0L : activationFeeSun;
    }
}
