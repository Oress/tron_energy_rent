package org.ipan.nrgyrent.dashboard.api;

import lombok.extern.slf4j.Slf4j;
import org.ipan.nrgyrent.cron.UsdtDepositRetryPolicy;
import org.ipan.nrgyrent.dashboard.api.dto.DashboardDtos.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.namedparam.MapSqlParameterSource;
import org.springframework.jdbc.core.namedparam.NamedParameterJdbcTemplate;
import org.springframework.stereotype.Repository;

import java.math.BigDecimal;
import java.math.RoundingMode;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.Instant;
import java.time.LocalDateTime;
import java.time.ZoneOffset;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.function.Consumer;

@Repository
@Slf4j
public class DashboardAnalyticsRepository {
    private static final BigDecimal SUN_PER_TRX = BigDecimal.valueOf(1_000_000L);

    private final NamedParameterJdbcTemplate jdbc;
    private final long lowLiquidityThresholdSun;

    public DashboardAnalyticsRepository(
            NamedParameterJdbcTemplate jdbc,
            @Value("${app.alerts.itrx-balance.threashold:800000000}") long lowLiquidityThresholdSun
    ) {
        this.jdbc = jdbc;
        this.lowLiquidityThresholdSun = lowLiquidityThresholdSun;
    }

    public List<FilterOptionDto> getFilterOptions(String query, int limit) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        params.addValue("limit", Math.min(Math.max(limit, 1), 1000));

        StringBuilder sql = new StringBuilder("""
                SELECT DISTINCT
                    COALESCE(b.label, u.telegram_username) AS opt_value,
                    CASE
                        WHEN b.type = 'GROUP' THEN COALESCE(b.label, 'Group #' || b.id)
                        ELSE COALESCE('@' || u.telegram_username, b.label)
                    END AS display_name,
                    u.telegram_first_name AS first_name,
                    b.type AS balance_type
                FROM nrg_balances b
                LEFT JOIN nrg_users u ON u.balance_id = b.id
                WHERE COALESCE(b.label, u.telegram_username) IS NOT NULL
                  AND COALESCE(b.label, u.telegram_username) <> ''
                """);

        if (hasText(query)) {
            String normalized = stripAt(query.trim());
            if (!normalized.isEmpty()) {
                sql.append("""
                          AND (
                              LOWER(COALESCE(b.label, '')) LIKE LOWER(:q)
                              OR LOWER(COALESCE(u.telegram_username, '')) LIKE LOWER(:q)
                              OR LOWER(COALESCE(u.telegram_first_name, '')) LIKE LOWER(:q)
                          )
                        """);
                params.addValue("q", "%" + normalized + "%");
            }
        }

        sql.append(" ORDER BY balance_type ASC, opt_value ASC LIMIT :limit");

        return jdbc.query(sql.toString(), params, (rs, i) -> new FilterOptionDto(
                rs.getString("opt_value"),
                rs.getString("display_name"),
                rs.getString("first_name"),
                rs.getString("balance_type")
        ));
    }

    public OverviewResponse getOverview(Instant from, Instant to) {
        MapSqlParameterSource periodParams = new MapSqlParameterSource();
        LocalDateTime fromUtc = toUtcLdt(from);
        LocalDateTime toUtc = toUtcLdt(to);

        String amlDateWhere = buildTimestampFilter("o.created_at", fromUtc, toUtc, periodParams);
        long amlProfitSun = queryLong("""
                SELECT COALESCE(SUM(COALESCE(o.paid_sun, 0) - COALESCE(o.fee_sun, 0)), 0)
                FROM nrg_aml_verifications o
                WHERE o.payment_status = 'COMPLETED'
                """ + amlDateWhere, periodParams);

        MapSqlParameterSource orderParams = new MapSqlParameterSource();
        String orderDateWhere = buildTimestampFilter("o.created_at", fromUtc, toUtc, orderParams);
        Map<String, Long> orderAgg = jdbc.queryForObject("""
                SELECT
                    COALESCE(SUM(CASE WHEN o.sun_amount IS NOT NULL THEN o.sun_amount - COALESCE(o.itrx_fee_sun_amount, 0) ELSE 0 END), 0) AS gross_profit,
                    COALESCE(SUM(COALESCE(c.amount_sun, 0)), 0) AS ref_commissions,
                    COALESCE(SUM(COALESCE(o.itrx_fee_sun_amount, 0)), 0) AS provider_fee,
                    COALESCE(SUM(COALESCE(o.ref_program_profit_remainder, 0)), 0) AS ref_remainder
                FROM nrg_orders o
                LEFT JOIN (
                    SELECT order_id, SUM(amount_sun) AS amount_sun
                    FROM nrg_referral_commissions
                    GROUP BY order_id
                ) c ON o.id = c.order_id
                WHERE o.order_status = 'COMPLETED'
                """ + orderDateWhere, orderParams, (rs, i) -> Map.of(
                "gross_profit", rs.getLong("gross_profit"),
                "ref_commissions", rs.getLong("ref_commissions"),
                "provider_fee", rs.getLong("provider_fee"),
                "ref_remainder", rs.getLong("ref_remainder")
        ));

        MapSqlParameterSource manualParams = new MapSqlParameterSource();
        String manualDateWhere = buildTimestampFilter("mc.created_at", fromUtc, toUtc, manualParams);
        long manualChangesDelta = queryLong("""
                SELECT COALESCE(SUM(COALESCE(mc.amount_from, 0) - COALESCE(mc.amount_to, 0)), 0)
                FROM nrg_manual_balance_changes mc
                WHERE 1 = 1
                """ + manualDateWhere, manualParams);

        long ordersProfitSun = orderAgg.get("gross_profit") - orderAgg.get("ref_commissions") + manualChangesDelta;
        long providerFeeSun = orderAgg.get("provider_fee");
        long refProfitRemainderSun = orderAgg.get("ref_remainder");

        MapSqlParameterSource refPayoutParams = new MapSqlParameterSource();
        String refPayoutDateWhere = buildTimestampFilter("d.created_at", fromUtc, toUtc, refPayoutParams);
        long refPayoutsSun = queryLong("""
                SELECT COALESCE(SUM(d.amount_sun), 0)
                FROM nrg_referral_commission_deposits d
                WHERE 1 = 1
                """ + refPayoutDateWhere, refPayoutParams);

        MapSqlParameterSource depParams = new MapSqlParameterSource();
        String depDateWhere = buildEpochMsFilter("d.timestamp", from, to, depParams);
        long depositsPeriodSun = queryLong("""
                SELECT COALESCE(SUM(d.amount), 0)
                FROM nrg_deposit_transactions d
                WHERE 1 = 1
                """ + depDateWhere, depParams);

        long depositsAllTimeSun = queryLong(
                "SELECT COALESCE(SUM(d.amount), 0) FROM nrg_deposit_transactions d",
                new MapSqlParameterSource()
        );

        long userBalancesTotalSun = queryLong(
                "SELECT COALESCE(SUM(b.sun_balance), 0) FROM nrg_balances b WHERE b.is_active = true",
                new MapSqlParameterSource()
        );

        long pendingRefPayoutsSun = queryLong(
                "SELECT COALESCE(SUM(rc.amount_sun), 0) FROM nrg_referral_commissions rc WHERE rc.status = 'PENDING'",
                new MapSqlParameterSource()
        );

        Map<String, Object> sweepRow = jdbc.queryForObject("""
                SELECT COALESCE(SUM(w.balance_on_chain), 0) AS bal, MAX(w.balance_last_checked) AS updated_at
                FROM nrg_collection_wallets w
                """, new MapSqlParameterSource(), (rs, i) -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("bal", rs.getLong("bal"));
            m.put("updated_at", readUtcInstant(rs, "updated_at"));
            return m;
        });
        long sweepWalletsSun = (Long) sweepRow.get("bal");
        Instant sweepUpdatedAt = (Instant) sweepRow.get("updated_at");

        record RawProviderBal(long balanceSun, Instant updatedAt) {}

        RawProviderBal bybit = jdbc.query("""
                SELECT balance, updated_at FROM nrg_bybit_balance WHERE coin = 'TRX'
                """, new MapSqlParameterSource(), rs -> {
            if (!rs.next()) {
                return new RawProviderBal(0L, null);
            }
            BigDecimal trx = rs.getBigDecimal("balance");
            long sun = trx == null ? 0L : trx.multiply(SUN_PER_TRX).setScale(0, RoundingMode.HALF_UP).longValue();
            return new RawProviderBal(sun, readUtcInstant(rs, "updated_at"));
        });

        Map<String, RawProviderBal> providerBals = new LinkedHashMap<>();
        jdbc.query("SELECT id, balance, updated_at FROM nrg_itrx_balance", new MapSqlParameterSource(), rs -> {
            providerBals.put(
                    rs.getString("id"),
                    new RawProviderBal(rs.getLong("balance"), readUtcInstant(rs, "updated_at"))
            );
        });

        RawProviderBal trxx = providerBals.getOrDefault("TRXX", new RawProviderBal(0L, null));
        RawProviderBal itrx = providerBals.getOrDefault("ITRX", new RawProviderBal(0L, null));
        RawProviderBal netts = providerBals.getOrDefault("NETTS.IO", new RawProviderBal(0L, null));
        RawProviderBal catfee = providerBals.getOrDefault("CATFEE", new RawProviderBal(0L, null));

        long netLiquiditySun = sweepWalletsSun
                + bybit.balanceSun()
                + catfee.balanceSun()
                + itrx.balanceSun()
                + trxx.balanceSun()
                + netts.balanceSun()
                - userBalancesTotalSun
                - pendingRefPayoutsSun;

        List<ProviderLiquidityDto> providers = List.of(
                new ProviderLiquidityDto("SWEEP", "Свип кошельки", sweepWalletsSun, false, sweepUpdatedAt),
                new ProviderLiquidityDto("TRXX", "trxx.io", trxx.balanceSun(), trxx.balanceSun() < lowLiquidityThresholdSun, trxx.updatedAt()),
                new ProviderLiquidityDto("ITRX", "itrx.io", itrx.balanceSun(), itrx.balanceSun() < lowLiquidityThresholdSun, itrx.updatedAt()),
                new ProviderLiquidityDto("NETTS", "netts.io", netts.balanceSun(), netts.balanceSun() < lowLiquidityThresholdSun, netts.updatedAt()),
                new ProviderLiquidityDto("BYBIT", "Bybit", bybit.balanceSun(), false, bybit.updatedAt()),
                new ProviderLiquidityDto("CATFEE", "catfee.io", catfee.balanceSun(), catfee.balanceSun() < lowLiquidityThresholdSun, catfee.updatedAt())
        );

        return new OverviewResponse(
                ordersProfitSun,
                amlProfitSun,
                ordersProfitSun + amlProfitSun,
                netLiquiditySun,
                providerFeeSun,
                refPayoutsSun,
                refProfitRemainderSun,
                depositsPeriodSun,
                depositsAllTimeSun,
                userBalancesTotalSun,
                pendingRefPayoutsSun,
                lowLiquidityThresholdSun,
                providers
        );
    }

    private static final String ORDERS_FROM_CLAUSE = """
            FROM nrg_orders o
            JOIN nrg_users u ON o.user_id = u.telegram_id
            JOIN nrg_balances b ON o.balance_id = b.id
            LEFT JOIN nrg_tariffs t ON o.tariff_id = t.id
            """;

    private record OrdersFilterQuery(String whereClause, MapSqlParameterSource params) {
    }

    public OrdersPageResponse getOrders(
            Instant from,
            Instant to,
            List<String> loginsOrGroups,
            String firstName,
            String provider,
            String balanceType,
            String status,
            String query,
            int page,
            int size
    ) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(size, 1), 100);

        OrdersFilterQuery filter = buildOrdersFilter(
                from, to, loginsOrGroups, firstName, provider, balanceType, status, query
        );
        MapSqlParameterSource params = filter.params();
        String where = filter.whereClause();

        long total = queryLong("SELECT COUNT(*) " + ORDERS_FROM_CLAUSE + where, params);

        params.addValue("limit", safeSize);
        params.addValue("offset", (long) safePage * safeSize);

        String selectSql = """
                SELECT
                    o.id,
                    o.created_at,
                    u.telegram_username,
                    u.telegram_first_name,
                    b.type AS balance_type,
                    b.label AS balance_label,
                    b.deposit_address,
                    o.tx_amount,
                    o.energy_amount,
                    o.energy_provider,
                    t.label AS tariff_label,
                    COALESCE(o.sun_amount, 0) AS sun_amount,
                    COALESCE((SELECT SUM(rc.amount_sun) FROM nrg_referral_commissions rc WHERE rc.order_id = o.id), 0) AS ref_commission_sun,
                    COALESCE(o.ref_program_profit_remainder, 0) AS ref_profit_remainder,
                    COALESCE(o.itrx_fee_sun_amount, 0) AS provider_fee_sun,
                    o.order_status,
                    o.receive_address,
                    o.serial,
                    o.tx_id,
                    o.correlation_id,
                    o.message_to_update,
                    COALESCE(o.activation_fee, 0) AS activation_fee,
                    o.autodelegate_session_id
                """ + ORDERS_FROM_CLAUSE + where + " ORDER BY o.id DESC LIMIT :limit OFFSET :offset";

        List<OrderDto> items = jdbc.query(selectSql, params, this::mapOrderRow);

        OrdersCountsDto counts = getOrdersCounts(from, to, loginsOrGroups, firstName, provider, balanceType, query);
        return new OrdersPageResponse(PageResponse.of(items, safePage, safeSize, total), counts);
    }

    public void streamOrdersForExport(
            Instant from,
            Instant to,
            List<String> loginsOrGroups,
            String firstName,
            String provider,
            String balanceType,
            String status,
            String query,
            Consumer<OrderDto> rowConsumer
    ) {
        OrdersFilterQuery filter = buildOrdersFilter(
                from, to, loginsOrGroups, firstName, provider, balanceType, status, query
        );

        String exportSql = """
                SELECT
                    o.id,
                    o.created_at,
                    u.telegram_username,
                    u.telegram_first_name,
                    b.type AS balance_type,
                    b.label AS balance_label,
                    b.deposit_address,
                    o.tx_amount,
                    o.energy_amount,
                    o.energy_provider,
                    t.label AS tariff_label,
                    COALESCE(o.sun_amount, 0) AS sun_amount,
                    COALESCE(rc.amount_sun, 0) AS ref_commission_sun,
                    COALESCE(o.ref_program_profit_remainder, 0) AS ref_profit_remainder,
                    COALESCE(o.itrx_fee_sun_amount, 0) AS provider_fee_sun,
                    o.order_status,
                    o.receive_address,
                    o.serial,
                    o.tx_id,
                    o.correlation_id,
                    o.message_to_update,
                    COALESCE(o.activation_fee, 0) AS activation_fee,
                    o.autodelegate_session_id
                """ + ORDERS_FROM_CLAUSE + """
                LEFT JOIN (
                    SELECT order_id, SUM(amount_sun) AS amount_sun
                    FROM nrg_referral_commissions
                    GROUP BY order_id
                ) rc ON rc.order_id = o.id
                """ + filter.whereClause() + " ORDER BY o.id DESC";

        jdbc.query(exportSql, filter.params(), rs -> {
            rowConsumer.accept(mapOrderRow(rs, 0));
        });
    }

    private OrdersFilterQuery buildOrdersFilter(
            Instant from,
            Instant to,
            List<String> loginsOrGroups,
            String firstName,
            String provider,
            String balanceType,
            String status,
            String query
    ) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        StringBuilder where = new StringBuilder(" WHERE 1 = 1 ");
        where.append(buildTimestampFilter("o.created_at", toUtcLdt(from), toUtcLdt(to), params));
        appendLoginOrGroupFilter(where, params, loginsOrGroups, "b.label", "u.telegram_username");
        appendFirstNameFilter(where, params, firstName, "u.telegram_first_name");

        if (hasText(provider)) {
            where.append(" AND o.energy_provider = :provider ");
            params.addValue("provider", provider.trim().toUpperCase());
        }
        if (hasText(balanceType)) {
            where.append(" AND b.type = :balanceType ");
            params.addValue("balanceType", balanceType.trim().toUpperCase());
        }
        if (hasText(status)) {
            where.append(" AND o.order_status = :status ");
            params.addValue("status", status.trim().toUpperCase());
        }
        if (hasText(query)) {
            where.append("""
                     AND (
                         CAST(o.id AS TEXT) = :qExact
                         OR LOWER(COALESCE(o.serial, '')) LIKE LOWER(:qLike)
                         OR LOWER(COALESCE(o.tx_id, '')) LIKE LOWER(:qLike)
                         OR LOWER(COALESCE(o.correlation_id, '')) LIKE LOWER(:qLike)
                         OR LOWER(COALESCE(o.receive_address, '')) LIKE LOWER(:qLike)
                         OR LOWER(COALESCE(b.deposit_address, '')) LIKE LOWER(:qLike)
                         OR LOWER(COALESCE(u.telegram_username, '')) LIKE LOWER(:qLike)
                         OR LOWER(COALESCE(u.telegram_first_name, '')) LIKE LOWER(:qLike)
                         OR LOWER(COALESCE(b.label, '')) LIKE LOWER(:qLike)
                     )
                    """);
            String trimmed = stripAt(query.trim());
            params.addValue("qExact", trimmed);
            params.addValue("qLike", "%" + trimmed + "%");
        }
        return new OrdersFilterQuery(where.toString(), params);
    }

    private OrdersCountsDto getOrdersCounts(
            Instant from,
            Instant to,
            List<String> loginsOrGroups,
            String firstName,
            String provider,
            String balanceType,
            String query
    ) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        StringBuilder where = new StringBuilder(" WHERE 1 = 1 ");
        where.append(buildTimestampFilter("o.created_at", toUtcLdt(from), toUtcLdt(to), params));
        appendLoginOrGroupFilter(where, params, loginsOrGroups, "b.label", "u.telegram_username");
        appendFirstNameFilter(where, params, firstName, "u.telegram_first_name");
        if (hasText(provider)) {
            where.append(" AND o.energy_provider = :provider ");
            params.addValue("provider", provider.trim().toUpperCase());
        }
        if (hasText(balanceType)) {
            where.append(" AND b.type = :balanceType ");
            params.addValue("balanceType", balanceType.trim().toUpperCase());
        }
        if (hasText(query)) {
            where.append("""
                     AND (
                         CAST(o.id AS TEXT) = :qExact
                         OR LOWER(COALESCE(o.serial, '')) LIKE LOWER(:qLike)
                         OR LOWER(COALESCE(o.tx_id, '')) LIKE LOWER(:qLike)
                         OR LOWER(COALESCE(o.correlation_id, '')) LIKE LOWER(:qLike)
                         OR LOWER(COALESCE(o.receive_address, '')) LIKE LOWER(:qLike)
                         OR LOWER(COALESCE(b.deposit_address, '')) LIKE LOWER(:qLike)
                         OR LOWER(COALESCE(u.telegram_username, '')) LIKE LOWER(:qLike)
                         OR LOWER(COALESCE(u.telegram_first_name, '')) LIKE LOWER(:qLike)
                         OR LOWER(COALESCE(b.label, '')) LIKE LOWER(:qLike)
                     )
                    """);
            String trimmed = stripAt(query.trim());
            params.addValue("qExact", trimmed);
            params.addValue("qLike", "%" + trimmed + "%");
        }

        String sql = """
                SELECT
                    COUNT(*) AS all_cnt,
                    COALESCE(SUM(CASE WHEN o.order_status = 'REFUNDED' THEN 1 ELSE 0 END), 0) AS refunded_cnt
                FROM nrg_orders o
                JOIN nrg_users u ON o.user_id = u.telegram_id
                JOIN nrg_balances b ON o.balance_id = b.id
                """ + where;

        long[] orderCounts = jdbc.queryForObject(sql, params, (rs, i) -> new long[]{
                rs.getLong("all_cnt"),
                rs.getLong("refunded_cnt")
        });
        long activeAuto = queryLong(
                "SELECT COUNT(*) FROM nrg_autodelegation_sessions WHERE is_active = true",
                new MapSqlParameterSource()
        );
        return new OrdersCountsDto(orderCounts[0], orderCounts[1], activeAuto);
    }

    public List<OrderDto> inspectOrder(String query) {
        if (!hasText(query)) {
            return List.of();
        }
        String trimmed = query.trim();
        if (trimmed.startsWith("#")) {
            trimmed = trimmed.substring(1).trim();
        }

        String baseSelect = """
                SELECT
                    o.id,
                    o.created_at,
                    u.telegram_username,
                    u.telegram_first_name,
                    b.type AS balance_type,
                    b.label AS balance_label,
                    b.deposit_address,
                    o.tx_amount,
                    o.energy_amount,
                    o.energy_provider,
                    t.label AS tariff_label,
                    COALESCE(o.sun_amount, 0) AS sun_amount,
                    COALESCE((SELECT SUM(rc.amount_sun) FROM nrg_referral_commissions rc WHERE rc.order_id = o.id), 0) AS ref_commission_sun,
                    COALESCE(o.ref_program_profit_remainder, 0) AS ref_profit_remainder,
                    COALESCE(o.itrx_fee_sun_amount, 0) AS provider_fee_sun,
                    o.order_status,
                    o.receive_address,
                    o.serial,
                    o.tx_id,
                    o.correlation_id,
                    o.message_to_update,
                    COALESCE(o.activation_fee, 0) AS activation_fee,
                    o.autodelegate_session_id
                FROM nrg_orders o
                JOIN nrg_users u ON o.user_id = u.telegram_id
                JOIN nrg_balances b ON o.balance_id = b.id
                LEFT JOIN nrg_tariffs t ON o.tariff_id = t.id
                """;

        MapSqlParameterSource exactParams = new MapSqlParameterSource("q", trimmed);
        String exactWhere;
        if (trimmed.matches("^\\d+$")) {
            exactParams.addValue("idVal", Long.parseLong(trimmed));
            exactWhere = " WHERE o.id = :idVal OR o.serial = :q OR o.correlation_id = :q OR o.tx_id = :q ";
        } else {
            exactWhere = " WHERE o.serial = :q OR o.correlation_id = :q OR o.tx_id = :q ";
        }

        List<OrderDto> exact = jdbc.query(baseSelect + exactWhere + " ORDER BY o.id DESC LIMIT 10", exactParams, this::mapOrderRow);
        if (!exact.isEmpty()) {
            return exact;
        }

        MapSqlParameterSource likeParams = new MapSqlParameterSource("qLike", "%" + trimmed + "%");
        String likeWhere = """
                WHERE LOWER(COALESCE(o.serial, '')) LIKE LOWER(:qLike)
                   OR LOWER(COALESCE(o.correlation_id, '')) LIKE LOWER(:qLike)
                   OR LOWER(COALESCE(o.tx_id, '')) LIKE LOWER(:qLike)
                """;
        return jdbc.query(baseSelect + likeWhere + " ORDER BY o.id DESC LIMIT 10", likeParams, this::mapOrderRow);
    }

    public List<AutoDelegationSessionDto> getActiveAutoDelegationSessions() {
        String sql = """
                SELECT
                    ad.id,
                    COALESCE(u.telegram_username, u.telegram_first_name, CAST(u.telegram_id AS TEXT)) AS user_display,
                    u.telegram_username,
                    u.telegram_first_name,
                    ad.address,
                    ad.energy_provider,
                    ad.status,
                    ad.created_at
                FROM nrg_autodelegation_sessions ad
                JOIN nrg_users u ON u.telegram_id = ad.user_id
                WHERE ad.is_active = true
                ORDER BY ad.created_at DESC
                """;
        return jdbc.query(sql, new MapSqlParameterSource(), (rs, i) -> new AutoDelegationSessionDto(
                rs.getLong("id"),
                rs.getString("user_display"),
                rs.getString("telegram_username"),
                rs.getString("telegram_first_name"),
                rs.getString("address"),
                rs.getString("energy_provider"),
                rs.getString("status"),
                readUtcInstant(rs, "created_at")
        ));
    }

    private static final String DEPOSIT_SELECT_CLAUSE = """
            SELECT
                d.id,
                d.timestamp,
                b.type AS balance_type,
                b.label AS balance_label,
                u.telegram_username,
                u.telegram_first_name,
                COALESCE(d.activation_fee_sun, 0) AS activation_fee_sun,
                d.status,
                d.type AS deposit_type,
                COALESCE(d.amount, 0) AS amount_sun,
                d.amount AS raw_amount_sun,
                d.original_amount,
                COALESCE(
                    d.exchange_provider,
                    CASE WHEN d.bybit_order_id IS NOT NULL OR d.bybit_usdt_tx IS NOT NULL THEN 'BYBIT' ELSE NULL END
                ) AS exchange_provider,
                COALESCE(d.exchange_order_id, d.bybit_order_id) AS exchange_order_id,
                d.exchange_send_amount,
                d.usdt_to_trx_rate,
                d.wallet_to,
                d.wallet_from,
                d.exchange_deposit_address,
                d.exchange_payout_address,
                d.tx_id,
                COALESCE(d.exchange_usdt_tx, d.bybit_usdt_tx) AS exchange_usdt_tx,
                d.exchange_trx_tx,
                d.exchange_usdt_tx AS raw_exchange_usdt_tx,
                d.bybit_usdt_tx,
                d.bybit_transfer_id,
                d.bybit_order_id
            """;

    private static final String DEPOSIT_FROM_CLAUSE = """
            FROM nrg_deposit_transactions d
            JOIN nrg_balances b ON d.wallet_to = b.deposit_address
            LEFT JOIN nrg_users u ON b.id = u.balance_id
            """;

    public Optional<DepositDto> findDepositById(Long depositId) {
        if (depositId == null) {
            return Optional.empty();
        }
        MapSqlParameterSource params = new MapSqlParameterSource("id", depositId);
        List<DepositDto> rows = jdbc.query(
                DEPOSIT_SELECT_CLAUSE + DEPOSIT_FROM_CLAUSE + " WHERE d.id = :id LIMIT 1",
                params,
                this::mapDepositRow
        );
        return rows.isEmpty() ? Optional.empty() : Optional.of(rows.getFirst());
    }

    public PageResponse<DepositDto> getDeposits(
            Instant from,
            Instant to,
            List<String> loginsOrGroups,
            String firstName,
            String balanceType,
            String exchangeProvider,
            String query,
            int page,
            int size
    ) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(size, 1), 100);

        MapSqlParameterSource params = new MapSqlParameterSource();
        StringBuilder where = new StringBuilder(" WHERE 1 = 1 ");
        where.append(buildEpochMsFilter("d.timestamp", from, to, params));
        appendLoginOrGroupFilter(where, params, loginsOrGroups, "b.label", "u.telegram_username");
        appendFirstNameFilter(where, params, firstName, "u.telegram_first_name");

        if (hasText(balanceType)) {
            where.append(" AND b.type = :balanceType ");
            params.addValue("balanceType", balanceType.trim().toUpperCase());
        }
        if (hasText(exchangeProvider)) {
            where.append("""
                     AND COALESCE(
                         d.exchange_provider,
                         CASE WHEN d.bybit_order_id IS NOT NULL OR d.bybit_usdt_tx IS NOT NULL THEN 'BYBIT' ELSE NULL END
                     ) = :exchangeProvider
                    """);
            params.addValue("exchangeProvider", exchangeProvider.trim().toUpperCase());
        }
        if (hasText(query)) {
            where.append("""
                     AND (
                         CAST(d.id AS TEXT) = :qExact
                         OR LOWER(COALESCE(d.tx_id, '')) LIKE LOWER(:qLike)
                         OR LOWER(COALESCE(d.wallet_from, '')) LIKE LOWER(:qLike)
                         OR LOWER(COALESCE(d.wallet_to, '')) LIKE LOWER(:qLike)
                         OR LOWER(COALESCE(d.exchange_order_id, d.bybit_order_id, '')) LIKE LOWER(:qLike)
                         OR LOWER(COALESCE(d.exchange_usdt_tx, d.bybit_usdt_tx, '')) LIKE LOWER(:qLike)
                         OR LOWER(COALESCE(d.exchange_trx_tx, '')) LIKE LOWER(:qLike)
                         OR LOWER(COALESCE(u.telegram_username, '')) LIKE LOWER(:qLike)
                         OR LOWER(COALESCE(u.telegram_first_name, '')) LIKE LOWER(:qLike)
                         OR LOWER(COALESCE(b.label, '')) LIKE LOWER(:qLike)
                     )
                    """);
            String trimmed = stripAt(query.trim());
            params.addValue("qExact", trimmed);
            params.addValue("qLike", "%" + trimmed + "%");
        }

        long total = queryLong("SELECT COUNT(*) " + DEPOSIT_FROM_CLAUSE + where, params);

        params.addValue("limit", safeSize);
        params.addValue("offset", (long) safePage * safeSize);

        String sql = DEPOSIT_SELECT_CLAUSE + DEPOSIT_FROM_CLAUSE + where + " ORDER BY d.id DESC LIMIT :limit OFFSET :offset";

        List<DepositDto> items = jdbc.query(sql, params, this::mapDepositRow);

        return PageResponse.of(items, safePage, safeSize, total);
    }

    private DepositDto mapDepositRow(ResultSet rs, int rowNum) throws SQLException {
        Long ts = getNullableLong(rs, "timestamp");
        String status = rs.getString("status");
        String depositType = rs.getString("deposit_type");
        Long rawAmount = getNullableLong(rs, "raw_amount_sun");
        Long originalAmount = getNullableLong(rs, "original_amount");
        String rawExchangeUsdtTx = rs.getString("raw_exchange_usdt_tx");
        String bybitUsdtTx = rs.getString("bybit_usdt_tx");
        String exchangeTrxTx = rs.getString("exchange_trx_tx");
        String bybitTransferId = rs.getString("bybit_transfer_id");
        String bybitOrderId = rs.getString("bybit_order_id");

        UsdtDepositRetryPolicy.Eligibility eligibility = UsdtDepositRetryPolicy.evaluateRaw(
                depositType,
                status,
                rawAmount,
                originalAmount,
                rawExchangeUsdtTx,
                bybitUsdtTx,
                exchangeTrxTx,
                bybitTransferId,
                bybitOrderId
        );

        return new DepositDto(
                rs.getLong("id"),
                ts != null ? Instant.ofEpochMilli(ts) : null,
                rs.getString("balance_type"),
                rs.getString("balance_label"),
                rs.getString("telegram_username"),
                rs.getString("telegram_first_name"),
                rs.getLong("activation_fee_sun"),
                status,
                depositType,
                rs.getLong("amount_sun"),
                originalAmount,
                rs.getString("exchange_provider"),
                rs.getString("exchange_order_id"),
                getNullableLong(rs, "exchange_send_amount"),
                rs.getBigDecimal("usdt_to_trx_rate"),
                rs.getString("wallet_to"),
                rs.getString("wallet_from"),
                rs.getString("exchange_deposit_address"),
                rs.getString("exchange_payout_address"),
                rs.getString("tx_id"),
                rs.getString("exchange_usdt_tx"),
                exchangeTrxTx,
                eligibility.retryable(),
                eligibility.listBlockedReason()
        );
    }

    public PageResponse<WithdrawalDto> getWithdrawals(
            Instant from,
            Instant to,
            List<String> loginsOrGroups,
            String firstName,
            String balanceType,
            String query,
            int page,
            int size
    ) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(size, 1), 100);

        MapSqlParameterSource params = new MapSqlParameterSource();
        StringBuilder where = new StringBuilder(" WHERE 1 = 1 ");
        where.append(buildTimestampFilter("w.created_at", toUtcLdt(from), toUtcLdt(to), params));
        appendLoginOrGroupFilter(where, params, loginsOrGroups, "b.label", "u.telegram_username");
        appendFirstNameFilter(where, params, firstName, "u.telegram_first_name");

        if (hasText(balanceType)) {
            where.append(" AND b.type = :balanceType ");
            params.addValue("balanceType", balanceType.trim().toUpperCase());
        }
        if (hasText(query)) {
            where.append("""
                     AND (
                         CAST(w.id AS TEXT) = :qExact
                         OR LOWER(COALESCE(w.tx_id, '')) LIKE LOWER(:qLike)
                         OR LOWER(COALESCE(w.receive_address, '')) LIKE LOWER(:qLike)
                         OR LOWER(COALESCE(u.telegram_username, '')) LIKE LOWER(:qLike)
                         OR LOWER(COALESCE(u.telegram_first_name, '')) LIKE LOWER(:qLike)
                         OR LOWER(COALESCE(b.label, '')) LIKE LOWER(:qLike)
                     )
                    """);
            String trimmed = stripAt(query.trim());
            params.addValue("qExact", trimmed);
            params.addValue("qLike", "%" + trimmed + "%");
        }

        String fromClause = """
                FROM nrg_withdrawal_orders w
                JOIN nrg_users u ON w.user_id = u.telegram_id
                JOIN nrg_balances b ON w.balance_id = b.id
                """;

        long total = queryLong("SELECT COUNT(*) " + fromClause + where, params);

        params.addValue("limit", safeSize);
        params.addValue("offset", (long) safePage * safeSize);

        String sql = """
                SELECT
                    w.id,
                    w.created_at,
                    u.telegram_username,
                    u.telegram_first_name,
                    b.type AS balance_type,
                    b.label AS balance_label,
                    COALESCE(w.sun_amount, 0) AS sun_amount,
                    COALESCE(w.fee_sun_amount, 0) AS fee_sun_amount,
                    w.status,
                    w.receive_address,
                    w.tx_id
                """ + fromClause + where + " ORDER BY w.id DESC LIMIT :limit OFFSET :offset";

        List<WithdrawalDto> items = jdbc.query(sql, params, (rs, i) -> new WithdrawalDto(
                rs.getLong("id"),
                readUtcInstant(rs, "created_at"),
                rs.getString("telegram_username"),
                rs.getString("telegram_first_name"),
                rs.getString("balance_type"),
                rs.getString("balance_label"),
                rs.getLong("sun_amount"),
                rs.getLong("fee_sun_amount"),
                rs.getString("status"),
                rs.getString("receive_address"),
                rs.getString("tx_id")
        ));

        return PageResponse.of(items, safePage, safeSize, total);
    }

    public PageResponse<ManualAdjustmentDto> getManualAdjustments(
            Instant from,
            Instant to,
            List<String> loginsOrGroups,
            String balanceType,
            int page,
            int size
    ) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(size, 1), 100);

        MapSqlParameterSource params = new MapSqlParameterSource();
        StringBuilder where = new StringBuilder(" WHERE 1 = 1 ");
        where.append(buildTimestampFilter("m.created_at", toUtcLdt(from), toUtcLdt(to), params));
        appendLoginOrGroupFilter(where, params, loginsOrGroups, "b.label", "u.telegram_username");
        if (hasText(balanceType)) {
            where.append(" AND b.type = :balanceType ");
            params.addValue("balanceType", balanceType.trim().toUpperCase());
        }

        String fromClause = """
                FROM nrg_manual_balance_changes m
                JOIN nrg_balances b ON m.balance_id = b.id
                LEFT JOIN nrg_users u ON b.id = u.balance_id
                LEFT JOIN nrg_users cb ON m.changed_by = cb.telegram_id
                """;

        long total = queryLong("SELECT COUNT(*) " + fromClause + where, params);

        params.addValue("limit", safeSize);
        params.addValue("offset", (long) safePage * safeSize);

        String sql = """
                SELECT
                    m.id,
                    b.type AS balance_type,
                    COALESCE(b.label, u.telegram_username, u.telegram_first_name, 'Balance #' || b.id) AS login_or_group,
                    COALESCE(m.amount_from, 0) AS amount_from,
                    COALESCE(m.amount_to, 0) AS amount_to,
                    cb.telegram_username AS changed_by_username,
                    m.created_at
                """ + fromClause + where + " ORDER BY m.created_at DESC, m.id DESC LIMIT :limit OFFSET :offset";

        List<ManualAdjustmentDto> items = jdbc.query(sql, params, (rs, i) -> {
            long fromSun = rs.getLong("amount_from");
            long toSun = rs.getLong("amount_to");
            return new ManualAdjustmentDto(
                    rs.getLong("id"),
                    rs.getString("balance_type"),
                    rs.getString("login_or_group"),
                    fromSun,
                    toSun,
                    toSun - fromSun,
                    rs.getString("changed_by_username"),
                    readUtcInstant(rs, "created_at")
            );
        });

        return PageResponse.of(items, safePage, safeSize, total);
    }

    public CashflowCountsDto getCashflowCounts(
            Instant from,
            Instant to,
            List<String> loginsOrGroups,
            String firstName,
            String balanceType
    ) {
        MapSqlParameterSource depParams = new MapSqlParameterSource();
        StringBuilder depWhere = new StringBuilder(" WHERE 1 = 1 ");
        depWhere.append(buildEpochMsFilter("d.timestamp", from, to, depParams));
        appendLoginOrGroupFilter(depWhere, depParams, loginsOrGroups, "b.label", "u.telegram_username");
        appendFirstNameFilter(depWhere, depParams, firstName, "u.telegram_first_name");
        if (hasText(balanceType)) {
            depWhere.append(" AND b.type = :balanceType ");
            depParams.addValue("balanceType", balanceType.trim().toUpperCase());
        }
        long deposits = queryLong("""
                SELECT COUNT(*)
                FROM nrg_deposit_transactions d
                JOIN nrg_balances b ON d.wallet_to = b.deposit_address
                LEFT JOIN nrg_users u ON b.id = u.balance_id
                """ + depWhere, depParams);

        MapSqlParameterSource wParams = new MapSqlParameterSource();
        StringBuilder wWhere = new StringBuilder(" WHERE 1 = 1 ");
        wWhere.append(buildTimestampFilter("w.created_at", toUtcLdt(from), toUtcLdt(to), wParams));
        appendLoginOrGroupFilter(wWhere, wParams, loginsOrGroups, "b.label", "u.telegram_username");
        appendFirstNameFilter(wWhere, wParams, firstName, "u.telegram_first_name");
        if (hasText(balanceType)) {
            wWhere.append(" AND b.type = :balanceType ");
            wParams.addValue("balanceType", balanceType.trim().toUpperCase());
        }
        long withdrawals = queryLong("""
                SELECT COUNT(*)
                FROM nrg_withdrawal_orders w
                JOIN nrg_users u ON w.user_id = u.telegram_id
                JOIN nrg_balances b ON w.balance_id = b.id
                """ + wWhere, wParams);

        MapSqlParameterSource mParams = new MapSqlParameterSource();
        StringBuilder mWhere = new StringBuilder(" WHERE 1 = 1 ");
        mWhere.append(buildTimestampFilter("m.created_at", toUtcLdt(from), toUtcLdt(to), mParams));
        appendLoginOrGroupFilter(mWhere, mParams, loginsOrGroups, "b.label", "u.telegram_username");
        if (hasText(balanceType)) {
            mWhere.append(" AND b.type = :balanceType ");
            mParams.addValue("balanceType", balanceType.trim().toUpperCase());
        }
        long manual = queryLong("""
                SELECT COUNT(*)
                FROM nrg_manual_balance_changes m
                JOIN nrg_balances b ON m.balance_id = b.id
                LEFT JOIN nrg_users u ON b.id = u.balance_id
                """ + mWhere, mParams);

        return new CashflowCountsDto(deposits, withdrawals, manual);
    }

    public PageResponse<UserProfitDto> getUserProfitability(
            Instant from,
            Instant to,
            List<String> loginsOrGroups,
            String firstName,
            String balanceType,
            String query,
            int page,
            int size
    ) {
        return getUserProfitability(from, to, loginsOrGroups, firstName, balanceType, query, null, null, page, size);
    }

    public PageResponse<UserProfitDto> getUserProfitability(
            Instant from,
            Instant to,
            List<String> loginsOrGroups,
            String firstName,
            String balanceType,
            String query,
            String sortBy,
            String sortDir,
            int page,
            int size
    ) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(size, 1), 100);
        String orderBy = resolveUserProfitabilityOrderBy(sortBy, sortDir);

        MapSqlParameterSource params = new MapSqlParameterSource();
        LocalDateTime fromUtc = toUtcLdt(from);
        LocalDateTime toUtc = toUtcLdt(to);

        String changesDateWhere = buildTimestampFilter("c.created_at", fromUtc, toUtc, params);
        String ordersDateWhere = buildTimestampFilter("o.created_at", fromUtc, toUtc, params);

        StringBuilder outerWhere = new StringBuilder(" WHERE 1 = 1 ");
        appendLoginOrGroupFilter(outerWhere, params, loginsOrGroups, "b.label", "u.telegram_username");
        appendFirstNameFilter(outerWhere, params, firstName, "u.telegram_first_name");
        if (hasText(balanceType)) {
            outerWhere.append(" AND b.type = :balanceType ");
            params.addValue("balanceType", balanceType.trim().toUpperCase());
        }
        if (hasText(query)) {
            outerWhere.append("""
                     AND (
                         LOWER(COALESCE(b.label, '')) LIKE LOWER(:qLike)
                         OR LOWER(COALESCE(u.telegram_username, '')) LIKE LOWER(:qLike)
                         OR LOWER(COALESCE(u.telegram_first_name, '')) LIKE LOWER(:qLike)
                         OR LOWER(COALESCE(ref_u.telegram_username, '')) LIKE LOWER(:qLike)
                     )
                    """);
            params.addValue("qLike", "%" + stripAt(query.trim()) + "%");
        }

        String countSql = """
                SELECT COUNT(*)
                FROM nrg_balances b
                LEFT JOIN nrg_users u ON b.id = u.balance_id
                LEFT JOIN nrg_balance_referral_programs brp ON brp.id = b.bal_ref_prog_id
                LEFT JOIN nrg_balances ref_b ON brp.balance_id = ref_b.id
                LEFT JOIN nrg_users ref_u ON ref_u.balance_id = ref_b.id
                """ + outerWhere;
        long total = queryLong(countSql, params);

        params.addValue("limit", safeSize);
        params.addValue("offset", (long) safePage * safeSize);

        String sql = """
                WITH
                    filtered_changes AS (
                        SELECT c.balance_id, SUM(COALESCE(c.amount_from, 0) - COALESCE(c.amount_to, 0)) AS manual_delta
                        FROM nrg_manual_balance_changes c
                        WHERE 1 = 1
                """ + changesDateWhere + """
                        GROUP BY c.balance_id
                    ),
                    filtered_orders AS (
                        SELECT
                            o.balance_id,
                            SUM(COALESCE(o.sun_amount, 0)) AS income_sun,
                            SUM(COALESCE(o.itrx_fee_sun_amount, 0)) AS provider_fee_sun,
                            SUM(COALESCE(rc.amount_sun, 0)) AS ref_commission_sun
                        FROM nrg_orders o
                        LEFT JOIN (
                            SELECT order_id, SUM(amount_sun) AS amount_sun
                            FROM nrg_referral_commissions
                            GROUP BY order_id
                        ) rc ON rc.order_id = o.id
                        WHERE o.order_status = 'COMPLETED'
                """ + ordersDateWhere + """
                        GROUP BY o.balance_id
                    )
                SELECT
                    b.id AS balance_id,
                    b.created_at AS joined_at,
                    b.type AS balance_type,
                    COALESCE(b.label, u.telegram_username, u.telegram_first_name, 'Balance #' || b.id) AS login_or_group,
                    u.telegram_username,
                    u.telegram_first_name,
                    (COALESCE(fo.income_sun, 0) - COALESCE(fo.provider_fee_sun, 0) - COALESCE(fo.ref_commission_sun, 0) + COALESCE(fc.manual_delta, 0)) AS profit_sun,
                    COALESCE(b.sun_balance, 0) AS available_balance_sun,
                    COALESCE(fo.income_sun, 0) AS income_sun,
                    COALESCE(fo.provider_fee_sun, 0) AS provider_fee_sun,
                    COALESCE(fo.ref_commission_sun, 0) AS ref_commission_sun,
                    COALESCE(fc.manual_delta, 0) AS manual_changes_sun,
                    ref_u.telegram_username AS referrer_username,
                    t.label AS tariff_label
                FROM nrg_balances b
                LEFT JOIN nrg_users u ON b.id = u.balance_id
                LEFT JOIN nrg_balance_referral_programs brp ON brp.id = b.bal_ref_prog_id
                LEFT JOIN nrg_balances ref_b ON brp.balance_id = ref_b.id
                LEFT JOIN nrg_users ref_u ON ref_u.balance_id = ref_b.id
                LEFT JOIN filtered_orders fo ON fo.balance_id = b.id
                LEFT JOIN filtered_changes fc ON fc.balance_id = b.id
                LEFT JOIN nrg_tariffs t ON b.tariff_id = t.id
                """ + outerWhere
                + "\n                ORDER BY " + orderBy + "\n"
                + """
                LIMIT :limit OFFSET :offset
                """;

        List<UserProfitDto> items = jdbc.query(sql, params, (rs, i) -> new UserProfitDto(
                rs.getLong("balance_id"),
                readUtcInstant(rs, "joined_at"),
                rs.getString("balance_type"),
                rs.getString("login_or_group"),
                rs.getString("telegram_username"),
                rs.getString("telegram_first_name"),
                rs.getLong("profit_sun"),
                rs.getLong("available_balance_sun"),
                rs.getLong("income_sun"),
                rs.getLong("provider_fee_sun"),
                rs.getLong("ref_commission_sun"),
                rs.getLong("manual_changes_sun"),
                rs.getString("referrer_username"),
                rs.getString("tariff_label")
        ));

        return PageResponse.of(items, safePage, safeSize, total);
    }

    private static String resolveUserProfitabilityOrderBy(String sortBy, String sortDir) {
        String key = sortBy == null ? "" : sortBy.trim().toLowerCase(Locale.ROOT);
        String normalizedDir = sortDir == null ? "" : sortDir.trim().toLowerCase(Locale.ROOT);
        boolean hasExplicitDir = "asc".equals(normalizedDir) || "desc".equals(normalizedDir);
        boolean isAsc = "asc".equals(normalizedDir);

        return switch (key) {
            case "joinedat", "joined_at" -> {
                String dir = hasExplicitDir ? (isAsc ? "ASC" : "DESC") : "DESC";
                yield "b.created_at " + dir + " NULLS LAST, b.id DESC";
            }
            case "referrer", "referral" -> {
                String dir = hasExplicitDir ? (isAsc ? "ASC" : "DESC") : "ASC";
                yield "LOWER(NULLIF(TRIM(ref_u.telegram_username), '')) " + dir + " NULLS LAST, profit_sun DESC, b.id DESC";
            }
            case "login", "username" -> {
                String dir = hasExplicitDir ? (isAsc ? "ASC" : "DESC") : "ASC";
                yield "LOWER(NULLIF(TRIM(u.telegram_username), '')) " + dir + " NULLS LAST, profit_sun DESC, b.id DESC";
            }
            case "groupname", "group_name", "group" -> {
                String dir = hasExplicitDir ? (isAsc ? "ASC" : "DESC") : "ASC";
                yield "LOWER(NULLIF(TRIM(b.label), '')) " + dir + " NULLS LAST, profit_sun DESC, b.id DESC";
            }
            case "loginorgroup", "login_or_group" -> {
                String dir = hasExplicitDir ? (isAsc ? "ASC" : "DESC") : "ASC";
                yield "LOWER(NULLIF(TRIM(COALESCE(b.label, u.telegram_username)), '')) " + dir + " NULLS LAST, profit_sun DESC, b.id DESC";
            }
            case "name", "firstname", "first_name" -> {
                String dir = hasExplicitDir ? (isAsc ? "ASC" : "DESC") : "ASC";
                yield "LOWER(NULLIF(TRIM(u.telegram_first_name), '')) " + dir + " NULLS LAST, profit_sun DESC, b.id DESC";
            }
            case "balancetype", "balance_type" -> {
                String dir = hasExplicitDir ? (isAsc ? "ASC" : "DESC") : "ASC";
                yield "b.type " + dir + " NULLS LAST, profit_sun DESC, b.id DESC";
            }
            case "tariff" -> {
                String dir = hasExplicitDir ? (isAsc ? "ASC" : "DESC") : "ASC";
                yield "LOWER(NULLIF(TRIM(t.label), '')) " + dir + " NULLS LAST, profit_sun DESC, b.id DESC";
            }
            case "availablebalance", "available_balance", "balance" -> {
                String dir = hasExplicitDir ? (isAsc ? "ASC" : "DESC") : "DESC";
                yield "available_balance_sun " + dir + ", b.id DESC";
            }
            case "income", "revenue" -> {
                String dir = hasExplicitDir ? (isAsc ? "ASC" : "DESC") : "DESC";
                yield "income_sun " + dir + ", b.id DESC";
            }
            case "providerfee", "provider_fee", "commission" -> {
                String dir = hasExplicitDir ? (isAsc ? "ASC" : "DESC") : "DESC";
                yield "provider_fee_sun " + dir + ", b.id DESC";
            }
            case "refcommission", "ref_commission", "referralamount", "referral_amount" -> {
                String dir = hasExplicitDir ? (isAsc ? "ASC" : "DESC") : "DESC";
                yield "ref_commission_sun " + dir + ", b.id DESC";
            }
            case "manualchanges", "manual_changes" -> {
                String dir = hasExplicitDir ? (isAsc ? "ASC" : "DESC") : "DESC";
                yield "manual_changes_sun " + dir + ", b.id DESC";
            }
            default -> {
                String dir = hasExplicitDir ? (isAsc ? "ASC" : "DESC") : "DESC";
                yield "profit_sun " + dir + ", b.id DESC";
            }
        };
    }

    public List<ReferralTreeNodeDto> getReferralTree(Instant from, Instant to, String query) {
        MapSqlParameterSource params = new MapSqlParameterSource();
        String paidDateWhere = buildTimestampFilter("d.created_at", toUtcLdt(from), toUtcLdt(to), params);

        String referrersSql = """
                SELECT
                    pbrp.id AS pbrp_id,
                    pu.telegram_id AS referrer_id,
                    pu.telegram_username AS referrer_username,
                    pu.telegram_first_name AS referrer_first_name,
                    rp.label AS program_label,
                    COALESCE((
                        SELECT SUM(rc.amount_sun)
                        FROM nrg_referral_commissions rc
                        WHERE rc.bal_ref_prog_id = pbrp.id AND rc.status = 'PENDING'
                    ), 0) AS pending_commission_sun,
                    COALESCE((
                        SELECT SUM(d.amount_sun)
                        FROM nrg_referral_commission_deposits d
                        WHERE d.to_balance_id = pbrp.balance_id
                """ + paidDateWhere + """
                    ), 0) AS paid_period_sun,
                    COALESCE((
                        SELECT SUM(d.amount_sun)
                        FROM nrg_referral_commission_deposits d
                        WHERE d.to_balance_id = pbrp.balance_id
                    ), 0) AS paid_all_sun
                FROM nrg_users pu
                JOIN nrg_balances pb ON pb.id = pu.balance_id
                JOIN nrg_balance_referral_programs pbrp ON pbrp.balance_id = pb.id
                JOIN nrg_referral_programs rp ON rp.id = pbrp.ref_prog_id
                ORDER BY paid_all_sun DESC, pending_commission_sun DESC, pu.telegram_id DESC
                """;

        Map<Long, MutableReferralNode> byPbrpId = new LinkedHashMap<>();
        jdbc.query(referrersSql, params, rs -> {
            long pbrpId = rs.getLong("pbrp_id");
            byPbrpId.put(pbrpId, new MutableReferralNode(
                    rs.getLong("referrer_id"),
                    rs.getString("referrer_username"),
                    rs.getString("referrer_first_name"),
                    rs.getString("program_label"),
                    rs.getLong("pending_commission_sun"),
                    rs.getLong("paid_period_sun"),
                    rs.getLong("paid_all_sun")
            ));
        });

        String childrenSql = """
                SELECT
                    ub.bal_ref_prog_id AS pbrp_id,
                    ub.id AS ub_id,
                    u.telegram_id AS u_id,
                    COALESCE(
                        ub.label,
                        CASE
                            WHEN u.telegram_username IS NOT NULL AND u.telegram_username <> '' THEN '@' || u.telegram_username
                            ELSE COALESCE(u.telegram_first_name, 'ID ' || u.telegram_id)
                        END
                    ) AS referral_label
                FROM nrg_balances ub
                LEFT JOIN nrg_users u ON u.balance_id = ub.id
                WHERE ub.bal_ref_prog_id IS NOT NULL
                ORDER BY ub.id DESC
                """;

        jdbc.query(childrenSql, new MapSqlParameterSource(), rs -> {
            long pbrpId = rs.getLong("pbrp_id");
            MutableReferralNode parent = byPbrpId.get(pbrpId);
            if (parent != null) {
                parent.referrals.add(new ReferralItemDto(
                        rs.getLong("ub_id"),
                        getNullableLong(rs, "u_id"),
                        rs.getString("referral_label")
                ));
            }
        });

        String qLower = hasText(query) ? stripAt(query.trim()).toLowerCase() : null;
        return byPbrpId.values().stream()
                .filter(n -> !n.referrals.isEmpty() || n.paidAllSun > 0 || n.pendingCommissionSun > 0 || qLower != null)
                .filter(n -> {
                    if (qLower == null) {
                        return true;
                    }
                    boolean matchParent = containsIgnoreCase(n.referrerUsername, qLower)
                            || containsIgnoreCase(n.referrerFirstName, qLower)
                            || containsIgnoreCase(n.programLabel, qLower);
                    boolean matchChild = n.referrals.stream()
                            .anyMatch(c -> containsIgnoreCase(c.label(), qLower));
                    return matchParent || matchChild;
                })
                .sorted(Comparator.comparingLong((MutableReferralNode n) -> n.paidAllSun).reversed()
                        .thenComparing(Comparator.comparingInt((MutableReferralNode n) -> n.referrals.size()).reversed()))
                .map(n -> new ReferralTreeNodeDto(
                        n.referrerId,
                        n.referrerUsername,
                        n.referrerFirstName,
                        n.programLabel,
                        n.pendingCommissionSun,
                        n.paidPeriodSun,
                        n.paidAllSun,
                        n.referrals
                ))
                .toList();
    }

    public PageResponse<ReferralPayoutDto> getReferralPayouts(
            Instant from,
            Instant to,
            String query,
            int page,
            int size
    ) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(size, 1), 100);

        MapSqlParameterSource params = new MapSqlParameterSource();
        StringBuilder where = new StringBuilder(" WHERE 1 = 1 ");
        where.append(buildTimestampFilter("d.created_at", toUtcLdt(from), toUtcLdt(to), params));
        if (hasText(query)) {
            where.append("""
                     AND (
                         LOWER(COALESCE(u.telegram_username, '')) LIKE LOWER(:qLike)
                         OR LOWER(COALESCE(u.telegram_first_name, '')) LIKE LOWER(:qLike)
                     )
                    """);
            params.addValue("qLike", "%" + stripAt(query.trim()) + "%");
        }

        String fromClause = """
                FROM nrg_referral_commission_deposits d
                JOIN nrg_users u ON d.to_balance_id = u.balance_id
                """;

        long total = queryLong("SELECT COUNT(*) " + fromClause + where, params);

        params.addValue("limit", safeSize);
        params.addValue("offset", (long) safePage * safeSize);

        String sql = """
                SELECT
                    d.id,
                    u.telegram_username,
                    u.telegram_first_name,
                    COALESCE(d.amount_sun, 0) AS amount_sun,
                    d.created_at
                """ + fromClause + where + " ORDER BY d.id DESC LIMIT :limit OFFSET :offset";

        List<ReferralPayoutDto> items = jdbc.query(sql, params, (rs, i) -> new ReferralPayoutDto(
                rs.getLong("id"),
                rs.getString("telegram_username"),
                rs.getString("telegram_first_name"),
                rs.getLong("amount_sun"),
                readUtcInstant(rs, "created_at")
        ));

        return PageResponse.of(items, safePage, safeSize, total);
    }

    public List<UserWithoutReferralDto> getUsersWithoutReferral() {
        String sql = """
                SELECT u.telegram_id, u.telegram_username, u.telegram_first_name, u.balance_id, u.group_balance_id
                FROM nrg_users u
                LEFT JOIN nrg_balance_referral_programs brp ON u.balance_id = brp.balance_id
                WHERE brp.id IS NULL
                ORDER BY u.telegram_id DESC
                """;
        return jdbc.query(sql, new MapSqlParameterSource(), (rs, i) -> new UserWithoutReferralDto(
                rs.getLong("telegram_id"),
                rs.getString("telegram_username"),
                rs.getString("telegram_first_name"),
                getNullableLong(rs, "balance_id"),
                getNullableLong(rs, "group_balance_id")
        ));
    }

    public UsersCountsDto getUsersCounts(Instant from, Instant to) {
        MapSqlParameterSource empty = new MapSqlParameterSource();
        long balances = queryLong("SELECT COUNT(*) FROM nrg_balances", empty);
        long referrers = queryLong("""
                SELECT COUNT(DISTINCT pbrp.id)
                FROM nrg_users pu
                JOIN nrg_balances pb ON pb.id = pu.balance_id
                JOIN nrg_balance_referral_programs pbrp ON pbrp.balance_id = pb.id
                JOIN nrg_balances ub ON ub.bal_ref_prog_id = pbrp.id
                """, empty);
        long referralsTotal = queryLong("SELECT COUNT(*) FROM nrg_balances WHERE bal_ref_prog_id IS NOT NULL", empty);

        MapSqlParameterSource payoutParams = new MapSqlParameterSource();
        String payoutWhere = buildTimestampFilter("d.created_at", toUtcLdt(from), toUtcLdt(to), payoutParams);
        long payouts = queryLong("""
                SELECT COUNT(*)
                FROM nrg_referral_commission_deposits d
                JOIN nrg_users u ON d.to_balance_id = u.balance_id
                WHERE 1 = 1
                """ + payoutWhere, payoutParams);

        long withoutReferral = queryLong("""
                SELECT COUNT(*)
                FROM nrg_users u
                LEFT JOIN nrg_balance_referral_programs brp ON u.balance_id = brp.balance_id
                WHERE brp.id IS NULL
                """, empty);

        return new UsersCountsDto(balances, referrers, referralsTotal, payouts, withoutReferral);
    }

    public AmlChecksResponse getAmlChecks(
            Instant from,
            Instant to,
            List<String> loginsOrGroups,
            String firstName,
            String provider,
            String balanceType,
            String query,
            int page,
            int size
    ) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(Math.max(size, 1), 100);

        MapSqlParameterSource params = new MapSqlParameterSource();
        StringBuilder where = new StringBuilder(" WHERE 1 = 1 ");
        where.append(buildTimestampFilter("v.created_at", toUtcLdt(from), toUtcLdt(to), params));
        appendLoginOrGroupFilter(where, params, loginsOrGroups, "b.label", "u.telegram_username");
        appendFirstNameFilter(where, params, firstName, "u.telegram_first_name");

        if (hasText(provider)) {
            where.append(" AND v.provider = :provider ");
            params.addValue("provider", provider.trim().toUpperCase());
        }
        if (hasText(balanceType)) {
            where.append(" AND b.type = :balanceType ");
            params.addValue("balanceType", balanceType.trim().toUpperCase());
        }
        if (hasText(query)) {
            where.append("""
                     AND (
                         CAST(v.id AS TEXT) = :qExact
                         OR LOWER(COALESCE(v.wallet_address, '')) LIKE LOWER(:qLike)
                         OR LOWER(COALESCE(v.client_order_id, '')) LIKE LOWER(:qLike)
                         OR LOWER(COALESCE(u.telegram_username, '')) LIKE LOWER(:qLike)
                         OR LOWER(COALESCE(u.telegram_first_name, '')) LIKE LOWER(:qLike)
                         OR LOWER(COALESCE(b.label, '')) LIKE LOWER(:qLike)
                     )
                    """);
            String trimmed = stripAt(query.trim());
            params.addValue("qExact", trimmed);
            params.addValue("qLike", "%" + trimmed + "%");
        }

        String fromClause = """
                FROM nrg_aml_verifications v
                JOIN nrg_users u ON v.user_id = u.telegram_id
                JOIN nrg_balances b ON v.balance_id = b.id
                LEFT JOIN nrg_tariffs t ON v.tariff_id = t.id
                """;

        long[] summary = jdbc.queryForObject("""
                SELECT
                    COUNT(*) AS total_cnt,
                    COALESCE(SUM(CASE WHEN v.payment_status = 'COMPLETED' THEN COALESCE(v.paid_sun, 0) - COALESCE(v.fee_sun, 0) ELSE 0 END), 0) AS profit_sun
                """ + fromClause + where, params, (rs, i) -> new long[]{
                rs.getLong("total_cnt"),
                rs.getLong("profit_sun")
        });

        long total = summary[0];
        long periodProfitSun = summary[1];
        long activeAutoAmlCount = queryLong(
                "SELECT COUNT(*) FROM nrg_auto_aml_sessions WHERE is_active = true",
                new MapSqlParameterSource()
        );

        params.addValue("limit", safeSize);
        params.addValue("offset", (long) safePage * safeSize);

        String sql = """
                SELECT
                    v.id,
                    v.created_at,
                    u.telegram_username,
                    u.telegram_first_name,
                    b.type AS balance_type,
                    b.label AS balance_label,
                    v.provider,
                    t.label AS tariff_label,
                    v.wallet_address,
                    COALESCE(v.paid_sun, 0) AS paid_sun,
                    COALESCE(v.fee_sun, 0) AS fee_sun,
                    v.status,
                    v.payment_status,
                    v.client_order_id,
                    v.risk_score,
                    v.risk_level,
                    v.is_sanctioned
                """ + fromClause + where + " ORDER BY v.id DESC LIMIT :limit OFFSET :offset";

        List<AmlCheckDto> items = jdbc.query(sql, params, (rs, i) -> {
            long paid = rs.getLong("paid_sun");
            long fee = rs.getLong("fee_sun");
            Object riskScoreObj = rs.getObject("risk_score");
            Object sanctionedObj = rs.getObject("is_sanctioned");
            return new AmlCheckDto(
                    rs.getLong("id"),
                    readUtcInstant(rs, "created_at"),
                    rs.getString("telegram_username"),
                    rs.getString("telegram_first_name"),
                    rs.getString("balance_type"),
                    rs.getString("balance_label"),
                    rs.getString("provider"),
                    rs.getString("tariff_label"),
                    rs.getString("wallet_address"),
                    paid,
                    paid - fee,
                    fee,
                    rs.getString("status"),
                    rs.getString("payment_status"),
                    rs.getString("client_order_id"),
                    riskScoreObj != null ? ((Number) riskScoreObj).doubleValue() : null,
                    rs.getString("risk_level"),
                    sanctionedObj != null ? (Boolean) sanctionedObj : null
            );
        });

        return new AmlChecksResponse(
                PageResponse.of(items, safePage, safeSize, total),
                periodProfitSun,
                total,
                activeAutoAmlCount
        );
    }

    public List<AutoAmlSessionDto> getActiveAutoAmlSessions() {
        LocalDateTime since24hUtc = LocalDateTime.ofInstant(Instant.now().minusSeconds(86400), ZoneOffset.UTC);
        MapSqlParameterSource params = new MapSqlParameterSource("since24h", since24hUtc);

        String sql = """
                SELECT
                    s.id AS session_id,
                    s.address AS watched_address,
                    COALESCE(s.threshold_sun, 0) / 1000000.0 AS threshold_usdt,
                    u.telegram_id AS user_telegram_id,
                    u.telegram_username AS username,
                    u.telegram_first_name AS first_name,
                    u.aml_provider,
                    COALESCE(b.sun_balance, 0) / 1000000.0 AS balance_trx,
                    s.created_at AS session_created_at,
                    (
                        SELECT COUNT(*)
                        FROM nrg_aml_verifications v
                        WHERE v.user_id = u.telegram_id
                          AND v.created_at >= :since24h
                    ) AS aml_checks_last_24h,
                    (
                        SELECT MAX(v.created_at)
                        FROM nrg_aml_verifications v
                        WHERE v.user_id = u.telegram_id
                    ) AS last_aml_check_at
                FROM nrg_auto_aml_sessions s
                JOIN nrg_users u ON u.telegram_id = s.user_id
                LEFT JOIN nrg_balances b ON b.id = COALESCE(u.group_balance_id, u.balance_id)
                WHERE s.is_active = true
                ORDER BY s.created_at DESC
                """;

        return jdbc.query(sql, params, (rs, i) -> new AutoAmlSessionDto(
                rs.getLong("session_id"),
                rs.getString("watched_address"),
                rs.getBigDecimal("threshold_usdt"),
                rs.getLong("user_telegram_id"),
                rs.getString("username"),
                rs.getString("first_name"),
                rs.getString("aml_provider"),
                rs.getBigDecimal("balance_trx"),
                readUtcInstant(rs, "session_created_at"),
                rs.getLong("aml_checks_last_24h"),
                readUtcInstant(rs, "last_aml_check_at")
        ));
    }

    private OrderDto mapOrderRow(ResultSet rs, int rowNum) throws SQLException {
        long sunAmount = rs.getLong("sun_amount");
        long refCommission = rs.getLong("ref_commission_sun");
        long providerFee = rs.getLong("provider_fee_sun");
        return new OrderDto(
                rs.getLong("id"),
                readUtcInstant(rs, "created_at"),
                rs.getString("telegram_username"),
                rs.getString("telegram_first_name"),
                rs.getString("balance_type"),
                rs.getString("balance_label"),
                getNullableInt(rs, "tx_amount"),
                getNullableInt(rs, "energy_amount"),
                rs.getString("energy_provider"),
                rs.getString("tariff_label"),
                sunAmount,
                refCommission,
                rs.getLong("ref_profit_remainder"),
                sunAmount - refCommission - providerFee,
                providerFee,
                rs.getString("order_status"),
                rs.getString("receive_address"),
                rs.getString("serial"),
                rs.getString("tx_id"),
                rs.getString("correlation_id"),
                getNullableLong(rs, "message_to_update"),
                rs.getLong("activation_fee"),
                getNullableLong(rs, "autodelegate_session_id"),
                rs.getString("deposit_address")
        );
    }

    private String buildTimestampFilter(String column, LocalDateTime fromUtc, LocalDateTime toUtc, MapSqlParameterSource params) {
        StringBuilder sb = new StringBuilder();
        if (fromUtc != null) {
            sb.append(" AND ").append(column).append(" >= :fromUtc ");
            params.addValue("fromUtc", fromUtc);
        }
        if (toUtc != null) {
            sb.append(" AND ").append(column).append(" <= :toUtc ");
            params.addValue("toUtc", toUtc);
        }
        return sb.toString();
    }

    private String buildEpochMsFilter(String column, Instant from, Instant to, MapSqlParameterSource params) {
        StringBuilder sb = new StringBuilder();
        if (from != null) {
            sb.append(" AND ").append(column).append(" >= :fromEpochMs ");
            params.addValue("fromEpochMs", from.toEpochMilli());
        }
        if (to != null) {
            sb.append(" AND ").append(column).append(" <= :toEpochMs ");
            params.addValue("toEpochMs", to.toEpochMilli());
        }
        return sb.toString();
    }

    private void appendLoginOrGroupFilter(
            StringBuilder where,
            MapSqlParameterSource params,
            List<String> loginsOrGroups,
            String labelCol,
            String usernameCol
    ) {
        if (loginsOrGroups == null || loginsOrGroups.isEmpty()) {
            return;
        }
        List<String> normalized = loginsOrGroups.stream()
                .filter(DashboardAnalyticsRepository::hasText)
                .map(s -> stripAt(s.trim()).toLowerCase())
                .filter(s -> !s.isEmpty())
                .distinct()
                .toList();
        if (normalized.isEmpty()) {
            return;
        }
        where.append(" AND (LOWER(COALESCE(").append(labelCol).append(", '')) IN (:loginsOrGroups) ")
                .append("OR LOWER(COALESCE(").append(usernameCol).append(", '')) IN (:loginsOrGroups)) ");
        params.addValue("loginsOrGroups", normalized);
    }

    private void appendFirstNameFilter(StringBuilder where, MapSqlParameterSource params, String firstName, String col) {
        if (!hasText(firstName)) {
            return;
        }
        where.append(" AND LOWER(COALESCE(").append(col).append(", '')) LIKE LOWER(:firstNameLike) ");
        params.addValue("firstNameLike", "%" + firstName.trim() + "%");
    }

    private long queryLong(String sql, MapSqlParameterSource params) {
        Long value = jdbc.queryForObject(sql, params, Long.class);
        return value == null ? 0L : value;
    }

    private static LocalDateTime toUtcLdt(Instant instant) {
        return instant == null ? null : LocalDateTime.ofInstant(instant, ZoneOffset.UTC);
    }

    private static Instant readUtcInstant(ResultSet rs, String col) throws SQLException {
        LocalDateTime ldt = rs.getObject(col, LocalDateTime.class);
        return ldt == null ? null : ldt.toInstant(ZoneOffset.UTC);
    }

    private static Long getNullableLong(ResultSet rs, String col) throws SQLException {
        Object val = rs.getObject(col);
        return val == null ? null : ((Number) val).longValue();
    }

    private static Integer getNullableInt(ResultSet rs, String col) throws SQLException {
        Object val = rs.getObject(col);
        return val == null ? null : ((Number) val).intValue();
    }

    private static boolean hasText(String s) {
        return s != null && !s.isBlank();
    }

    private static String stripAt(String s) {
        String out = s;
        while (out.startsWith("@")) {
            out = out.substring(1).trim();
        }
        return out;
    }

    private static boolean containsIgnoreCase(String haystack, String needleLower) {
        return haystack != null && haystack.toLowerCase().contains(needleLower);
    }

    private static final class MutableReferralNode {
        final Long referrerId;
        final String referrerUsername;
        final String referrerFirstName;
        final String programLabel;
        final long pendingCommissionSun;
        final long paidPeriodSun;
        final long paidAllSun;
        final List<ReferralItemDto> referrals = new ArrayList<>();

        MutableReferralNode(
                Long referrerId,
                String referrerUsername,
                String referrerFirstName,
                String programLabel,
                long pendingCommissionSun,
                long paidPeriodSun,
                long paidAllSun
        ) {
            this.referrerId = referrerId;
            this.referrerUsername = referrerUsername;
            this.referrerFirstName = referrerFirstName;
            this.programLabel = programLabel;
            this.pendingCommissionSun = pendingCommissionSun;
            this.paidPeriodSun = paidPeriodSun;
            this.paidAllSun = paidAllSun;
        }
    }
}
