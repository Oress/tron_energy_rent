package org.ipan.nrgyrent.telegram.i18n;

import java.util.Locale;

import org.springframework.context.MessageSource;
import org.springframework.stereotype.Component;

import lombok.AllArgsConstructor;

@Component
@AllArgsConstructor
public class AdminLabels {
    private final MessageSource messageSource;
    private final TgUserLocaleProvider tgUserLocaleProvider;

    private String getLocalizedMessage(String key, Object... args) {
        Locale userLocale = tgUserLocaleProvider.getUserLocale();
        return messageSource.getMessage(key, args, userLocale);
    }

    public String menuUsdtExchange() {
        return getLocalizedMessage("admin.menu_usdt_exchange");
    }

    public String usdtExchangeProvider(String provider, boolean configured) {
        return getLocalizedMessage("admin.usdt_exchange_provider", provider)
                + (configured ? "" : "\n\n" + getLocalizedMessage("admin.usdt_exchange_unconfigured"));
    }

    public String manage() {
        return getLocalizedMessage("admin.manage");
    }

    public String menuManageGroups() {
        return getLocalizedMessage("admin.menu_manage_groups");
    }

    public String menuManageUsers() {
        return getLocalizedMessage("admin.menu_manage_users");
    }

    public String menuRefPrograms() {
        return getLocalizedMessage("admin.menu_ref_programs");
    }

    public String menuItrxBalance() {
        return getLocalizedMessage("admin.menu_itrx_balance");
    }

    public String menuSweepStats() {
        return getLocalizedMessage("admin.menu_sweep_stats");
    }

    public String menuEnergyProvider() {
        return getLocalizedMessage("admin.menu_energy_provider");
    }

    public String menuAutoEnergyProvider() {
        return getLocalizedMessage("admin.menu_auto_energy_provider");
    }

    public String menuWithdrawSweep() {
        return getLocalizedMessage("admin.menu_withdraw_sweep");
    }

    public String menuBybitWithdraw() {
        return getLocalizedMessage("admin.menu_bybit_withdraw");
    }

    public String bybitWithdrawPromptAmount(String address) {
        return getLocalizedMessage("admin.bybit_withdraw.prompt_amount", address);
    }

    public String bybitWithdrawInvalidAmount() {
        return getLocalizedMessage("admin.bybit_withdraw.invalid_amount");
    }

    public String bybitWithdrawConfirm(String amount, String address) {
        return getLocalizedMessage("admin.bybit_withdraw.confirm", amount, address);
    }

    public String bybitWithdrawNoWallet() {
        return getLocalizedMessage("admin.bybit_withdraw.no_wallet");
    }

    public String bybitWithdrawSubmitted(String amount, String address, String withdrawalId) {
        return getLocalizedMessage("admin.bybit_withdraw.submitted", amount, address, withdrawalId);
    }

    public String bybitWithdrawRejected(String code, String reason) {
        return getLocalizedMessage("admin.bybit_withdraw.rejected", code, reason);
    }

    public String bybitWithdrawUnknown(String requestId) {
        return getLocalizedMessage("admin.bybit_withdraw.unknown", requestId);
    }

    public String menuTariffs() {
        return getLocalizedMessage("admin.menu_tariffs");
    }


    public String withdrawPromptWallet() {
        return getLocalizedMessage("admin.withdraw.prompt_wallet");
    }

    public String withdrawPromptAmount() {
        return getLocalizedMessage("admin.withdraw.prompt_amount");
    }

    public String withdrawNotEnough() {
        return getLocalizedMessage("admin.withdraw.not_enough");
    }

    public String withdrawInProgress() {
        return getLocalizedMessage("admin.withdraw.in_progress");
    }

    public String itrxStats(String balance, String totalNumOfOrders, String totalEnergy, String itrxFee) {
        return getLocalizedMessage("admin.itrx_stats", balance, totalNumOfOrders, totalEnergy, itrxFee);
    }

    public String energyProvider(String currentProvider) {
        return getLocalizedMessage("admin.current_energy_provider", currentProvider);
    }

    public String autoEnergyProvider(String currentProvider) {
        return getLocalizedMessage("admin.current_auto_energy_provider", currentProvider);
    }

    public String sweepStats(String wallets) {
        return getLocalizedMessage("admin.sweep_stats", wallets);
    }

    public String sweepStatsItem(String address, String amnt) {
        return getLocalizedMessage("admin.sweep_stats.item", address, amnt);
    }

    public String menuAmlProvider() {
        return getLocalizedMessage("admin.menu_aml_provider");
    }

    public String currentAmlProvider(String currentProvider, String ellipticUsdt, String ellipticTrx, String bitokUsdt, String bitokTrx) {
        return getLocalizedMessage("admin.current_aml_provider", currentProvider, ellipticUsdt, ellipticTrx, bitokUsdt, bitokTrx);
    }

    public String menuDashboard() {
        return getLocalizedMessage("admin.menu_dashboard");
    }

    public String dashboardAccess(String loginInfo, String passwordStatus, String urlLine) {
        return getLocalizedMessage("admin.dashboard.access", loginInfo, passwordStatus, urlLine);
    }

    public String dashboardPasswordSet(String updatedAt) {
        return getLocalizedMessage("admin.dashboard.password_set", updatedAt);
    }

    public String dashboardPasswordNotSet() {
        return getLocalizedMessage("admin.dashboard.password_not_set");
    }

    public String dashboardBtnReset() {
        return getLocalizedMessage("admin.dashboard.btn_reset");
    }

    public String dashboardBtnCreate() {
        return getLocalizedMessage("admin.dashboard.btn_create");
    }

    public String dashboardResetConfirm() {
        return getLocalizedMessage("admin.dashboard.reset_confirm");
    }

    public String dashboardBtnConfirm() {
        return getLocalizedMessage("admin.dashboard.btn_confirm");
    }

    public String dashboardBtnCancel() {
        return getLocalizedMessage("admin.dashboard.btn_cancel");
    }

    public String dashboardOneTimePassword(String loginInfo, String password, String urlLine) {
        return getLocalizedMessage("admin.dashboard.one_time_password", loginInfo, password, urlLine);
    }

    public String dashboardBtnDeleteMsg() {
        return getLocalizedMessage("admin.dashboard.btn_delete_msg");
    }

    public String dashboardLoginWithId(String username, Long telegramId) {
        return getLocalizedMessage("admin.dashboard.login_with_id", username, String.valueOf(telegramId));
    }
}
