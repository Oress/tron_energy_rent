package org.ipan.nrgyrent.dashboard;

import org.ipan.nrgyrent.dashboard.api.DashboardAnalyticsRepository;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import java.sql.Connection;
import java.sql.DriverManager;
import java.time.Instant;
import java.util.List;

import static org.junit.jupiter.api.Assertions.*;

class DashboardAnalyticsRepositoryTest {
    private Connection connection;
    private DashboardAnalyticsRepository repository;

    @BeforeEach
    void setUp() throws Exception {
        connection = DriverManager.getConnection(
                "jdbc:h2:mem:dashanalytics_" + System.nanoTime() + ";MODE=PostgreSQL;NON_KEYWORDS=VALUE",
                "sa",
                ""
        );
        var st = connection.createStatement();
        st.execute("""
                CREATE TABLE nrg_tariffs (id BIGINT PRIMARY KEY, label VARCHAR(255));
                CREATE TABLE nrg_referral_programs (id BIGINT PRIMARY KEY, label VARCHAR(255));
                CREATE TABLE nrg_balances (
                    id BIGINT PRIMARY KEY,
                    deposit_address VARCHAR(255),
                    label VARCHAR(255),
                    bal_ref_prog_id BIGINT,
                    tariff_id BIGINT,
                    type VARCHAR(32),
                    sun_balance BIGINT,
                    is_active BOOLEAN,
                    created_at TIMESTAMP
                );
                CREATE TABLE nrg_balance_referral_programs (
                    id BIGINT PRIMARY KEY,
                    balance_id BIGINT,
                    ref_prog_id BIGINT
                );
                CREATE TABLE nrg_users (
                    telegram_id BIGINT PRIMARY KEY,
                    telegram_username VARCHAR(255),
                    telegram_first_name VARCHAR(255),
                    balance_id BIGINT,
                    group_balance_id BIGINT,
                    aml_provider VARCHAR(32)
                );
                CREATE TABLE nrg_orders (
                    id BIGINT PRIMARY KEY,
                    user_id BIGINT,
                    balance_id BIGINT,
                    tariff_id BIGINT,
                    autodelegate_session_id BIGINT,
                    itrx_fee_sun_amount BIGINT,
                    sun_amount BIGINT,
                    ref_program_profit_remainder BIGINT,
                    tx_amount INT,
                    energy_amount INT,
                    receive_address VARCHAR(255),
                    correlation_id VARCHAR(255),
                    activation_fee BIGINT,
                    energy_provider VARCHAR(32),
                    serial VARCHAR(255),
                    order_status VARCHAR(32),
                    tx_id VARCHAR(255),
                    message_to_update INT,
                    created_at TIMESTAMP
                );
                CREATE TABLE nrg_referral_commissions (
                    id BIGINT PRIMARY KEY,
                    order_id BIGINT,
                    bal_ref_prog_id BIGINT,
                    amount_sun BIGINT,
                    status VARCHAR(32)
                );
                CREATE TABLE nrg_referral_commission_deposits (
                    id BIGINT PRIMARY KEY,
                    to_balance_id BIGINT,
                    amount_sun BIGINT,
                    created_at TIMESTAMP
                );
                CREATE TABLE nrg_manual_balance_changes (
                    id BIGINT PRIMARY KEY,
                    balance_id BIGINT,
                    changed_by BIGINT,
                    amount_from BIGINT,
                    amount_to BIGINT,
                    created_at TIMESTAMP
                );
                CREATE TABLE nrg_deposit_transactions (
                    id BIGINT PRIMARY KEY,
                    wallet_to VARCHAR(255),
                    wallet_from VARCHAR(255),
                    amount BIGINT,
                    tx_id VARCHAR(255),
                    type VARCHAR(32),
                    original_amount BIGINT,
                    status VARCHAR(64),
                    exchange_provider VARCHAR(32),
                    exchange_order_id VARCHAR(255),
                    exchange_deposit_address VARCHAR(255),
                    exchange_payout_address VARCHAR(255),
                    exchange_send_amount BIGINT,
                    exchange_usdt_tx VARCHAR(255),
                    exchange_trx_tx VARCHAR(255),
                    bybit_order_id VARCHAR(255),
                    bybit_usdt_tx VARCHAR(255),
                    bybit_transfer_id VARCHAR(255),
                    usdt_to_trx_rate DECIMAL(20, 6),
                    activation_fee_sun BIGINT,
                    timestamp BIGINT
                );
                CREATE TABLE nrg_withdrawal_orders (
                    id BIGINT PRIMARY KEY,
                    user_id BIGINT,
                    balance_id BIGINT,
                    sun_amount BIGINT,
                    fee_sun_amount BIGINT,
                    receive_address VARCHAR(255),
                    status VARCHAR(32),
                    tx_id VARCHAR(255),
                    created_at TIMESTAMP
                );
                CREATE TABLE nrg_autodelegation_sessions (
                    id BIGINT PRIMARY KEY,
                    user_id BIGINT,
                    address VARCHAR(255),
                    energy_provider VARCHAR(32),
                    status VARCHAR(32),
                    is_active BOOLEAN,
                    created_at TIMESTAMP
                );
                CREATE TABLE nrg_aml_verifications (
                    id BIGINT PRIMARY KEY,
                    user_id BIGINT,
                    balance_id BIGINT,
                    tariff_id BIGINT,
                    provider VARCHAR(32),
                    wallet_address VARCHAR(255),
                    paid_sun BIGINT,
                    fee_sun BIGINT,
                    status VARCHAR(32),
                    payment_status VARCHAR(32),
                    client_order_id VARCHAR(255),
                    risk_score DOUBLE,
                    risk_level VARCHAR(32),
                    is_sanctioned BOOLEAN,
                    created_at TIMESTAMP
                );
                CREATE TABLE nrg_auto_aml_sessions (
                    id BIGINT PRIMARY KEY,
                    user_id BIGINT,
                    address VARCHAR(255),
                    threshold_sun BIGINT,
                    is_active BOOLEAN,
                    created_at TIMESTAMP
                );
                CREATE TABLE nrg_collection_wallets (
                    id BIGINT PRIMARY KEY,
                    balance_on_chain BIGINT,
                    balance_last_checked TIMESTAMP
                );
                CREATE TABLE nrg_bybit_balance (
                    coin VARCHAR(32) PRIMARY KEY,
                    balance DECIMAL(20, 6),
                    updated_at TIMESTAMP
                );
                CREATE TABLE nrg_itrx_balance (
                    id VARCHAR(32) PRIMARY KEY,
                    balance BIGINT,
                    updated_at TIMESTAMP
                );
                """);

        st.execute("""
                INSERT INTO nrg_tariffs VALUES (1, 'Стандартный');
                INSERT INTO nrg_referral_programs VALUES (10, '30% (себес)');
                INSERT INTO nrg_balances VALUES (100, 'TDEP1', NULL, NULL, 1, 'INDIVIDUAL', 50000000, TRUE, TIMESTAMP '2026-12-01 10:00:00');
                INSERT INTO nrg_balances VALUES (101, 'TDEP2', 'INEX', 500, 1, 'GROUP', 20000000, TRUE, TIMESTAMP '2026-12-02 10:00:00');
                INSERT INTO nrg_balance_referral_programs VALUES (500, 100, 10);
                INSERT INTO nrg_users VALUES (1, 'referrer1', 'Alex', 100, NULL, 'ELLIPTIC');
                INSERT INTO nrg_users VALUES (2, 'noref_user', 'Derit', 102, 101, 'BITOK');
                INSERT INTO nrg_orders VALUES (552, 1, 100, 1, NULL, 1365000, 3500000, 100000, 1, 65000, 'TREC1', 'corr-1', 0, 'NETTS', '3bfa8a51serial', 'COMPLETED', 'txhash1', 9001, TIMESTAMP '2026-12-06 11:00:00');
                INSERT INTO nrg_orders VALUES (553, 1, 101, 1, NULL, 1430000, 3500000, 0, 1, 65000, 'TREC2', 'corr-2', 0, 'ITRX', 'refserial', 'REFUNDED', 'txhash2', 9002, TIMESTAMP '2026-12-06 12:00:00');
                INSERT INTO nrg_referral_commissions VALUES (1, 552, 500, 500000, 'PENDING');
                INSERT INTO nrg_referral_commission_deposits VALUES (1, 100, 14165000, TIMESTAMP '2026-12-06 02:00:00');
                INSERT INTO nrg_manual_balance_changes VALUES (1, 101, 1, 10000000, 16199000, TIMESTAMP '2026-12-05 10:00:00');
                INSERT INTO nrg_deposit_transactions VALUES (1103, 'TDEP1', 'TFROM1', 186474000, 'deptx1', 'USDT', 50000000, 'USDT_ORDER_COMPLETED', 'BYBIT', 'BYB-1', 'TEXDEP', 'TEXPAY', 50000000, 'usdttx1', 'trxtx1', NULL, NULL, NULL, 0.268100, 0, 1796550000000);
                INSERT INTO nrg_deposit_transactions VALUES (1102, 'TDEP1', 'TFROM1', 90000000, 'deptx0', 'USDT', 25000000, 'USDT_ORDER_COMPLETED', NULL, NULL, NULL, NULL, NULL, NULL, NULL, 'LEGACY-BYB-1', 'legacyusdttx', NULL, 0.270000, 0, 1796540000000);
                INSERT INTO nrg_withdrawal_orders VALUES (356, 1, 100, 10000000, 1000000, 'TWREC1', 'COMPLETED', 'wtx1', TIMESTAMP '2026-12-06 10:00:00');
                INSERT INTO nrg_autodelegation_sessions VALUES (312, 1, 'TAUTO1', 'ITRX', 'ACTIVE', TRUE, TIMESTAMP '2026-12-01 08:00:00');
                INSERT INTO nrg_aml_verifications VALUES (481, 1, 100, 1, 'ELLIPTIC', 'TAML1', 5800000, 3814000, 'COMPLETED', 'COMPLETED', 'AML-1', 0.12, 'LOW', FALSE, TIMESTAMP '2026-12-06 13:00:00');
                INSERT INTO nrg_auto_aml_sessions VALUES (14, 1, 'TAMLWATCH1', 1000000000, TRUE, TIMESTAMP '2026-11-22 10:00:00');
                INSERT INTO nrg_collection_wallets VALUES (1, 2605371000, TIMESTAMP '2026-12-06 13:00:00');
                INSERT INTO nrg_bybit_balance VALUES ('TRX', 778.660000, TIMESTAMP '2026-12-06 13:00:00');
                INSERT INTO nrg_itrx_balance VALUES ('ITRX', 1304145000, TIMESTAMP '2026-12-06 13:00:00');
                INSERT INTO nrg_itrx_balance VALUES ('CATFEE', 9658000, TIMESTAMP '2026-12-06 13:00:00');
                """);

        var ds = new SingleConnectionDataSource(connection, true);
        repository = new DashboardAnalyticsRepository(new NamedParameterJdbcTemplate(ds), 800_000_000L);
    }

    @Test
    void queriesOrdersInspectorAndAutoDelegationCorrectly() {
        var ordersResp = repository.getOrders(null, null, null, null, null, null, null, null, 0, 25);
        assertEquals(2, ordersResp.counts().all());
        assertEquals(1, ordersResp.counts().refunded());
        assertEquals(1, ordersResp.counts().activeAutoDelegation());
        assertEquals(2, ordersResp.page().items().size());

        var completed = ordersResp.page().items().stream().filter(o -> o.id() == 552L).findFirst().orElseThrow();
        assertEquals(3_500_000L - 500_000L - 1_365_000L, completed.profitSun());
        assertEquals("TDEP1", completed.depositAddress());

        var inspected = repository.inspectOrder("3bfa8a51serial");
        assertEquals(1, inspected.size());
        assertEquals(552L, inspected.getFirst().id());
        assertEquals("TDEP1", inspected.getFirst().depositAddress());

        var sessions = repository.getActiveAutoDelegationSessions();
        assertEquals(1, sessions.size());
        assertEquals("TAUTO1", sessions.getFirst().address());
    }

    @Test
    void queriesCashflowUsersReferralsAndAmlCorrectly() {
        var counts = repository.getCashflowCounts(null, null, null, null, null);
        assertEquals(2, counts.deposits());
        assertEquals(1, counts.withdrawals());
        assertEquals(1, counts.manualAdjustments());

        var deposits = repository.getDeposits(null, null, null, null, null, "BYBIT", null, 0, 25);
        assertEquals(2, deposits.totalElements());
        assertEquals("BYB-1", deposits.items().getFirst().exchangeOrderId());
        assertEquals("LEGACY-BYB-1", deposits.items().get(1).exchangeOrderId());
        assertEquals("BYBIT", deposits.items().get(1).exchangeProvider());

        var withdrawals = repository.getWithdrawals(null, null, null, null, null, null, 0, 25);
        assertEquals(1, withdrawals.totalElements());

        var manual = repository.getManualAdjustments(null, null, null, null, 0, 25);
        assertEquals(6_199_000L, manual.items().getFirst().deltaSun());

        var profit = repository.getUserProfitability(null, null, null, null, null, null, 0, 25);
        assertEquals(2, profit.totalElements());

        var tree = repository.getReferralTree(null, null, null);
        assertEquals(1, tree.size());
        assertEquals(1, tree.getFirst().referrals().size());
        assertEquals("INEX", tree.getFirst().referrals().getFirst().label());

        var payouts = repository.getReferralPayouts(null, null, null, 0, 25);
        assertEquals(1, payouts.totalElements());

        var noRef = repository.getUsersWithoutReferral();
        assertEquals(1, noRef.size());
        assertEquals("noref_user", noRef.getFirst().username());

        var aml = repository.getAmlChecks(null, null, null, null, "ELLIPTIC", null, null, 0, 25);
        assertEquals(1, aml.totalChecks());
        assertEquals(5_800_000L - 3_814_000L, aml.periodProfitSun());
        assertEquals(1, aml.activeAutoAmlCount());

        var autoAml = repository.getActiveAutoAmlSessions();
        assertEquals(1, autoAml.size());
        assertEquals(0, autoAml.getFirst().thresholdUsdt().compareTo(new java.math.BigDecimal("1000")));

        var options = repository.getFilterOptions("inex", 50);
        assertEquals(1, options.size());
        assertEquals("GROUP", options.getFirst().balanceType());

        var atSearch = repository.getFilterOptions("@referrer1", 500);
        assertEquals(1, atSearch.size());
        assertEquals("referrer1", atSearch.getFirst().value());
    }

    @Test
    void overviewMatchesMetabaseProfitAndExcludesNullSunSystemOrdersFromGrossProfit() throws Exception {
        try (var st = connection.createStatement()) {
            // System WITHDRAW_TRX_TO_BYBIT order: no user/balance/sun_amount, real provider fee
            st.execute("""
                    INSERT INTO nrg_orders VALUES (554, NULL, NULL, NULL, NULL, 4585000, NULL, 0, 1, 131000, 'TDEP1', 'corr-sys', 0, NULL, 'sysserial', 'COMPLETED', 'txsys', NULL, TIMESTAMP '2026-12-06 14:00:00');
                    """);
        }

        var overview = repository.getOverview(null, null);

        // Customer order #552: 3,500,000 - 1,365,000 - 500,000 = 1,635,000
        // Manual change #1: 10,000,000 - 16,199,000 = -6,199,000
        // System order #554 has sun_amount = NULL -> excluded from gross profit (matches Metabase)
        long expectedOrdersProfit = (3_500_000L - 1_365_000L) - 500_000L + (10_000_000L - 16_199_000L);
        long expectedAmlProfit = 5_800_000L - 3_814_000L;
        assertEquals(expectedOrdersProfit, overview.ordersProfitSun());
        assertEquals(expectedAmlProfit, overview.amlProfitSun());
        assertEquals(expectedOrdersProfit + expectedAmlProfit, overview.totalProfitSun());
        // Provider fee still includes both #552 (1,365,000) and system order #554 (4,585,000)
        assertEquals(1_365_000L + 4_585_000L, overview.providerFeeSun());
    }

    @Test
    void filtersByLoginOrGroupAndDateRange() {
        var filtered = repository.getOrders(
                Instant.parse("2026-12-06T10:30:00Z"),
                Instant.parse("2026-12-06T11:30:00Z"),
                List.of("@referrer1"),
                "Alex",
                "NETTS",
                "INDIVIDUAL",
                "COMPLETED",
                null,
                0,
                25
        );
        assertEquals(1, filtered.page().totalElements());
        assertEquals(552L, filtered.page().items().getFirst().id());
    }

    @Test
    void streamsAllMatchingOrdersForExportInDescendingOrder() {
        List<Long> allIds = new java.util.ArrayList<>();
        repository.streamOrdersForExport(null, null, null, null, null, null, null, null, o -> allIds.add(o.id()));
        assertEquals(List.of(553L, 552L), allIds);

        List<org.ipan.nrgyrent.dashboard.api.dto.DashboardDtos.OrderDto> completedOnly = new java.util.ArrayList<>();
        repository.streamOrdersForExport(
                Instant.parse("2026-12-06T10:30:00Z"),
                Instant.parse("2026-12-06T11:30:00Z"),
                List.of("@referrer1"),
                "Alex",
                "NETTS",
                "INDIVIDUAL",
                "COMPLETED",
                "3bfa8a51",
                completedOnly::add
        );
        assertEquals(1, completedOnly.size());
        assertEquals(552L, completedOnly.getFirst().id());
        assertEquals(500_000L, completedOnly.getFirst().refCommissionSun());
        assertEquals(3_500_000L - 500_000L - 1_365_000L, completedOnly.getFirst().profitSun());
        assertEquals("TDEP1", completedOnly.getFirst().depositAddress());
    }

    @Test
    void sortsUserProfitabilityByAllSupportedColumns() throws Exception {
        try (var st = connection.createStatement()) {
            // Existing balances:
            //   100: INDIVIDUAL, username='referrer1', firstName='Alex', joined=2026-12-01, tariff='Стандартный',
            //        sun_balance=50_000_000, income=3_500_000, providerFee=1_365_000, refComm=500_000, manual=0, profit=1_635_000, referrer=NULL
            //   101: GROUP, label='INEX', joined=2026-12-02, tariff='Стандартный',
            //        sun_balance=20_000_000, income=0, providerFee=0, refComm=0, manual=-6_199_000, profit=-6_199_000, referrer='referrer1'
            // Add extra tariffs, referrers, balances, users, and orders so every column has distinct values + NULLs:
            st.execute("""
                    INSERT INTO nrg_tariffs VALUES (2, '2.8 / 5.6');
                    INSERT INTO nrg_tariffs VALUES (3, 'VIP');
                    INSERT INTO nrg_balances VALUES (102, 'TDEP3', NULL, NULL, 2, 'INDIVIDUAL', 90000000, TRUE, TIMESTAMP '2026-11-15 09:00:00');
                    INSERT INTO nrg_balances VALUES (103, 'TDEP4', 'AlphaGroup', 501, 3, 'GROUP', 10000000, TRUE, TIMESTAMP '2026-12-10 12:00:00');
                    INSERT INTO nrg_balance_referral_programs VALUES (501, 102, 10);
                    UPDATE nrg_users SET telegram_username = 'alphaUser', telegram_first_name = 'Zara' WHERE telegram_id = 2;
                    INSERT INTO nrg_orders VALUES (560, 2, 102, 2, NULL, 2000000, 9000000, 0, 1, 65000, 'TREC3', 'corr-3', 0, 'NETTS', 'ser-102', 'COMPLETED', 'tx102', 9003, TIMESTAMP '2026-12-07 10:00:00');
                    INSERT INTO nrg_referral_commissions VALUES (2, 560, 500, 1500000, 'PENDING');
                    INSERT INTO nrg_orders VALUES (561, 1, 103, 3, NULL, 500000, 5000000, 0, 1, 65000, 'TREC4', 'corr-4', 0, 'NETTS', 'ser-103', 'COMPLETED', 'tx103', 9004, TIMESTAMP '2026-12-08 10:00:00');
                    INSERT INTO nrg_referral_commissions VALUES (3, 561, 501, 100000, 'PENDING');
                    """);
        }
        // Summary of 4 balances:
        // 102: IND, login='alphaUser', group=NULL, name='Zara', joined=2026-11-15, tariff='2.8 / 5.6',
        //      bal=90M, income=9M, fee=2M, refComm=1.5M, manual=0, profit=5.5M, referrer=NULL
        // 103: GRP, login=NULL, group='AlphaGroup', name=NULL, joined=2026-12-10, tariff='VIP',
        //      bal=10M, income=5M, fee=0.5M, refComm=0.1M, manual=0, profit=4.4M, referrer='alphaUser'
        // 100: IND, login='referrer1', group=NULL, name='Alex', joined=2026-12-01, tariff='Стандартный',
        //      bal=50M, income=3.5M, fee=1.365M, refComm=0.5M, manual=0, profit=1.635M, referrer=NULL
        // 101: GRP, login=NULL, group='INEX', name=NULL, joined=2026-12-02, tariff='Стандартный',
        //      bal=20M, income=0, fee=0, refComm=0, manual=-6.199M, profit=-6.199M, referrer='referrer1'

        // Default & profit
        assertEquals(List.of(102L, 103L, 100L, 101L), sortedBalanceIds(null, null));
        assertEquals(List.of(101L, 100L, 103L, 102L), sortedBalanceIds("profit", "asc"));
        assertEquals(List.of(102L, 103L, 100L, 101L), sortedBalanceIds("profit", "desc"));

        // Date joined
        assertEquals(List.of(102L, 100L, 101L, 103L), sortedBalanceIds("joinedAt", "asc"));
        assertEquals(List.of(103L, 101L, 100L, 102L), sortedBalanceIds("joinedAt", "desc"));

        // Referral (NULLS LAST in both directions; non-nulls: 103='alphaUser', 101='referrer1')
        assertEquals(List.of(103L, 101L, 102L, 100L), sortedBalanceIds("referrer", "asc"));
        assertEquals(List.of(101L, 103L, 102L, 100L), sortedBalanceIds("referrer", "desc"));

        // Login (NULLS LAST in both directions; non-nulls: 102='alphaUser', 100='referrer1')
        assertEquals(List.of(102L, 100L, 103L, 101L), sortedBalanceIds("login", "asc"));
        assertEquals(List.of(100L, 102L, 103L, 101L), sortedBalanceIds("login", "desc"));

        // Group name (NULLS LAST in both directions; non-nulls: 103='AlphaGroup', 101='INEX')
        assertEquals(List.of(103L, 101L, 102L, 100L), sortedBalanceIds("groupName", "asc"));
        assertEquals(List.of(101L, 103L, 102L, 100L), sortedBalanceIds("groupName", "desc"));

        // Combined loginOrGroup: alphagroup (103), alphauser (102), inex (101), referrer1 (100)
        assertEquals(List.of(103L, 102L, 101L, 100L), sortedBalanceIds("loginOrGroup", "asc"));
        assertEquals(List.of(100L, 101L, 102L, 103L), sortedBalanceIds("loginOrGroup", "desc"));

        // Name (NULLS LAST in both directions; non-nulls: 100='Alex', 102='Zara')
        assertEquals(List.of(100L, 102L, 103L, 101L), sortedBalanceIds("name", "asc"));
        assertEquals(List.of(102L, 100L, 103L, 101L), sortedBalanceIds("name", "desc"));

        // Tariff ('2.8 / 5.6' < 'vip' < 'стандартный' in Unicode/UTF-8 lowercase)
        assertEquals(102L, sortedBalanceIds("tariff", "asc").getFirst());
        assertEquals(102L, sortedBalanceIds("tariff", "desc").getLast());

        // Balance available
        assertEquals(List.of(103L, 101L, 100L, 102L), sortedBalanceIds("availableBalance", "asc"));
        assertEquals(List.of(102L, 100L, 101L, 103L), sortedBalanceIds("availableBalance", "desc"));

        // Revenue / income
        assertEquals(List.of(101L, 100L, 103L, 102L), sortedBalanceIds("income", "asc"));
        assertEquals(List.of(102L, 103L, 100L, 101L), sortedBalanceIds("income", "desc"));

        // Commission / providerFee
        assertEquals(List.of(101L, 103L, 100L, 102L), sortedBalanceIds("providerFee", "asc"));
        assertEquals(List.of(102L, 100L, 103L, 101L), sortedBalanceIds("providerFee", "desc"));

        // Referral commission amount
        assertEquals(List.of(101L, 103L, 100L, 102L), sortedBalanceIds("refCommission", "asc"));
        assertEquals(List.of(102L, 100L, 103L, 101L), sortedBalanceIds("refCommission", "desc"));

        // Manual changes & balance type
        assertEquals(101L, sortedBalanceIds("manualChanges", "asc").getFirst());
        assertEquals(List.of(103L, 101L, 102L, 100L), sortedBalanceIds("balanceType", "asc"));

        // Invalid sortBy falls back safely to default profit DESC
        assertEquals(List.of(102L, 103L, 100L, 101L), sortedBalanceIds("1; DROP TABLE nrg_users", "bad"));
    }

    @Test
    void computesDepositRetryEligibilityAndFindsSingleDepositById() throws Exception {
        try (var st = connection.createStatement()) {
            st.execute("""
                    INSERT INTO nrg_deposit_transactions VALUES (1104, 'TDEP1', 'TFROM1', NULL, 'deptx_ff_fail', 'USDT', 30000000, 'USDT_EXCHANGE_PREPARATION_FAILED', 'FIXEDFLOAT', NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 0, 1796560000000);
                    INSERT INTO nrg_deposit_transactions VALUES (1105, 'TDEP1', 'TFROM1', NULL, 'deptx_ff_sent', 'USDT', 30000000, 'USDT_FF_REVIEW_REQUIRED', 'FIXEDFLOAT', 'FF-9', 'TEXDEP', 'TEXPAY', 30000000, 'ff_sent_tx', NULL, NULL, NULL, NULL, NULL, 0, 1796565000000);
                    INSERT INTO nrg_deposit_transactions VALUES (1106, 'TDEP1', 'TFROM1', NULL, 'deptx_ff_unsent', 'USDT', 30000000, 'USDT_FF_REVIEW_REQUIRED', 'FIXEDFLOAT', 'FF-10', 'TEXDEP', 'TEXPAY', 30000000, NULL, NULL, NULL, NULL, NULL, NULL, 0, 1796566000000);
                    INSERT INTO nrg_deposit_transactions VALUES (1107, 'TDEP1', 'TFROM1', 50000000, 'deptx_trx', 'TRX', NULL, 'COMPLETED', NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, NULL, 0, 1796567000000);
                    """);
        }

        var completed = repository.findDepositById(1103L).orElseThrow();
        assertFalse(completed.retryable());
        assertNull(completed.retryBlockedReason());

        var ffFailed = repository.findDepositById(1104L).orElseThrow();
        assertTrue(ffFailed.retryable());
        assertNull(ffFailed.retryBlockedReason());
        assertEquals("FIXEDFLOAT", ffFailed.exchangeProvider());

        var ffSentReview = repository.findDepositById(1105L).orElseThrow();
        assertFalse(ffSentReview.retryable());
        assertNotNull(ffSentReview.retryBlockedReason());

        var ffUnsentReview = repository.findDepositById(1106L).orElseThrow();
        assertTrue(ffUnsentReview.retryable());
        assertNull(ffUnsentReview.retryBlockedReason());

        var trx = repository.findDepositById(1107L).orElseThrow();
        assertFalse(trx.retryable());
        assertNull(trx.retryBlockedReason());

        assertTrue(repository.findDepositById(999999L).isEmpty());
    }

    private List<Long> sortedBalanceIds(String sortBy, String sortDir) {
        return repository.getUserProfitability(null, null, null, null, null, null, sortBy, sortDir, 0, 25)
                .items()
                .stream()
                .map(org.ipan.nrgyrent.dashboard.api.dto.DashboardDtos.UserProfitDto::balanceId)
                .toList();
    }
}
