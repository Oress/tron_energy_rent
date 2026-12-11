package org.ipan.nrgyrent.telegram.views;

import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.List;
import java.util.Map;
import java.util.stream.Collectors;

import org.ipan.nrgyrent.dashboard.auth.DashboardAuthService;
import org.ipan.nrgyrent.domain.model.AmlProvider;
import org.ipan.nrgyrent.domain.model.UsdtExchangeProvider;
import org.ipan.nrgyrent.domain.model.CollectionWallet;
import org.ipan.nrgyrent.domain.model.EnergyProviderName;
import org.ipan.nrgyrent.domain.model.UserWallet;
import org.ipan.nrgyrent.netts.AmlPriceCache;
import org.ipan.nrgyrent.itrx.dto.ApiUsageResponse;
import org.ipan.nrgyrent.telegram.InlineMenuCallbacks;
import org.ipan.nrgyrent.telegram.i18n.AdminLabels;
import org.ipan.nrgyrent.telegram.i18n.CommonLabels;
import org.ipan.nrgyrent.telegram.state.UserState;
import org.ipan.nrgyrent.telegram.utils.FormattingTools;
import org.ipan.nrgyrent.telegram.utils.WalletTools;
import org.springframework.retry.annotation.Retryable;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.send.SendMessage;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageText;
import org.telegram.telegrambots.meta.api.objects.LinkPreviewOptions;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardRow;
import org.telegram.telegrambots.meta.generics.TelegramClient;

import lombok.AllArgsConstructor;
import lombok.SneakyThrows;

@Component
@AllArgsConstructor
public class AdminViews {
    private final TelegramClient tgClient;
    private final CommonViews commonViews;
    private final CommonLabels commonLabels;
    private final AdminLabels adminLabels;

    @Retryable
    @SneakyThrows
    public void withdrawTrxInProgress(UserState userState) {
        EditMessageText message = EditMessageText
                .builder()
                .chatId(userState.getChatId())
                .messageId(userState.getMenuMessageId())
                .text(adminLabels.withdrawInProgress())
                .replyMarkup(commonViews.getToMainMenuMarkup())
                .build();
        tgClient.execute(message);
    }

    @Retryable
    @SneakyThrows
    public void promptAmountAgainNotEnoughBalance(UserState userState) {
        EditMessageText message = EditMessageText
                .builder()
                .chatId(userState.getChatId())
                .messageId(userState.getMenuMessageId())
                .text(adminLabels.withdrawNotEnough())
                .replyMarkup(commonViews.getToMainMenuAndBackMarkup())
                .build();
        tgClient.execute(message);
    }

    @Retryable
    @SneakyThrows
    public void withdrawTrxPromptAmount(UserState userState) {
        EditMessageText message = EditMessageText
                .builder()
                .chatId(userState.getChatId())
                .messageId(userState.getMenuMessageId())
                .text(adminLabels.withdrawPromptAmount())
                .replyMarkup(commonViews.getToMainMenuAndBackMarkup())
                .build();
        tgClient.execute(message);
    }

    @Retryable
    @SneakyThrows
    public void withdrawTrx(List<UserWallet> wallets, UserState userState) {
        EditMessageText message = EditMessageText
                .builder()
                .chatId(userState.getChatId())
                .messageId(userState.getMenuMessageId())
                .text(adminLabels.withdrawPromptWallet())
                .replyMarkup(getTransactionsMenuMarkup(wallets))
                .build();
        tgClient.execute(message);
    }

    @Retryable
    @SneakyThrows
    public void itrxBalance(UserState userState, ApiUsageResponse apiUsageResponse) {
        EditMessageText message = EditMessageText
                .builder()
                .chatId(userState.getChatId())
                .messageId(userState.getMenuMessageId())
                .text(getItrxBalanceMessage(apiUsageResponse))
                .replyMarkup(commonViews.getToMainMenuAndBackMarkup())
                .build();
        tgClient.execute(message);
    }

    @Retryable
    @SneakyThrows
    public void currentEnergyProvider(UserState userState, EnergyProviderName energyProviderName) {
        EditMessageText message = EditMessageText
                .builder()
                .chatId(userState.getChatId())
                .messageId(userState.getMenuMessageId())
                .text(adminLabels.energyProvider(energyProviderName.toString()))
                .replyMarkup(getEnergyProvidersReplyMarkup())
                .build();
        tgClient.execute(message);
    }

    @Retryable
    @SneakyThrows
    public void currentAmlProvider(UserState userState, AmlProvider currentProvider, AmlPriceCache amlPriceCache) {
        String ellipticUsdt = "-";
        String ellipticTrx = "-";
        String bitokUsdt = "-";
        String bitokTrx = "-";

        AmlPriceCache.AmlPrice ellipticPrice = amlPriceCache.getPrice(AmlProvider.ELLIPTIC);
        if (ellipticPrice != null) {
            ellipticUsdt = ellipticPrice.getPriceUsdt() != null ? String.format("%.4f", ellipticPrice.getPriceUsdt()) : "-";
            ellipticTrx = ellipticPrice.getPriceTrx() != null ? String.format("%.4f", ellipticPrice.getPriceTrx()) : "-";
        }
        AmlPriceCache.AmlPrice bitokPrice = amlPriceCache.getPrice(AmlProvider.BITOK);
        if (bitokPrice != null) {
            bitokUsdt = bitokPrice.getPriceUsdt() != null ? String.format("%.4f", bitokPrice.getPriceUsdt()) : "-";
            bitokTrx = bitokPrice.getPriceTrx() != null ? String.format("%.4f", bitokPrice.getPriceTrx()) : "-";
        }

        EditMessageText message = EditMessageText
                .builder()
                .chatId(userState.getChatId())
                .messageId(userState.getMenuMessageId())
                .text(adminLabels.currentAmlProvider(currentProvider.getDisplayName(), ellipticUsdt, ellipticTrx, bitokUsdt, bitokTrx))
                .replyMarkup(getAmlProvidersReplyMarkup())
                .build();
        tgClient.execute(message);
    }

    @Retryable
    @SneakyThrows
    public void currentAutoEnergyProvider(UserState userState, EnergyProviderName energyProviderName) {
        EditMessageText message = EditMessageText
                .builder()
                .chatId(userState.getChatId())
                .messageId(userState.getMenuMessageId())
                .text(adminLabels.autoEnergyProvider(energyProviderName.toString()))
                .replyMarkup(getAutoEnergyProvidersReplyMarkup())
                .build();
        tgClient.execute(message);
    }

    @Retryable
    @SneakyThrows
    public void sweepWalletsBalance(UserState userState, Map<CollectionWallet, Long> results) {
        EditMessageText message = EditMessageText
                .builder()
                .chatId(userState.getChatId())
                .messageId(userState.getMenuMessageId())
                .text(getSweepBalanceMessage(results))
                .replyMarkup(commonViews.getToMainMenuAndBackMarkup())
                .build();
        tgClient.execute(message);
    }

    @Retryable
    @SneakyThrows
    public void updMenuToAdminMenu(UserState userState) {
        EditMessageText message = EditMessageText
                .builder()
                .chatId(userState.getChatId())
                .messageId(userState.getMenuMessageId())
                .text(adminLabels.manage())
                .replyMarkup(getAdminMenuReplyMarkup())
                .build();
        tgClient.execute(message);
    }

    private static final DateTimeFormatter DASHBOARD_TS_FMT =
            DateTimeFormatter.ofPattern("dd.MM.yyyy HH:mm").withZone(ZoneOffset.UTC);

    @Retryable
    @SneakyThrows
    public void dashboardAccess(UserState userState, DashboardAuthService.AdminAccessStatus status, String dashboardUrl) {
        String loginInfo = formatDashboardLogin(status.username(), status.telegramId());
        String passwordStatus = status.passwordConfigured()
                ? adminLabels.dashboardPasswordSet(
                        status.passwordUpdatedAt() != null ? DASHBOARD_TS_FMT.format(status.passwordUpdatedAt()) : "-")
                : adminLabels.dashboardPasswordNotSet();
        String urlLine = (dashboardUrl != null && !dashboardUrl.isBlank()) ? "\nURL: " + dashboardUrl : "";
        String actionText = status.passwordConfigured()
                ? adminLabels.dashboardBtnReset()
                : adminLabels.dashboardBtnCreate();

        EditMessageText message = EditMessageText.builder()
                .chatId(userState.getChatId())
                .messageId(userState.getMenuMessageId())
                .text(adminLabels.dashboardAccess(loginInfo, passwordStatus, urlLine))
                .linkPreviewOptions(LinkPreviewOptions.builder().isDisabled(true).build())
                .replyMarkup(InlineKeyboardMarkup.builder()
                        .keyboardRow(new InlineKeyboardRow(InlineKeyboardButton.builder()
                                .text(actionText)
                                .callbackData(InlineMenuCallbacks.ADMIN_DASHBOARD_RESET_PASSWORD)
                                .build()))
                        .keyboardRow(new InlineKeyboardRow(
                                InlineKeyboardButton.builder()
                                        .text(commonLabels.toMainMenu())
                                        .callbackData(InlineMenuCallbacks.TO_MAIN_MENU)
                                        .build(),
                                InlineKeyboardButton.builder()
                                        .text(commonLabels.goBack())
                                        .callbackData(InlineMenuCallbacks.GO_BACK)
                                        .build()))
                        .build())
                .build();
        tgClient.execute(message);
    }

    @Retryable
    @SneakyThrows
    public void dashboardResetConfirm(UserState userState) {
        EditMessageText message = EditMessageText.builder()
                .chatId(userState.getChatId())
                .messageId(userState.getMenuMessageId())
                .text(adminLabels.dashboardResetConfirm())
                .replyMarkup(InlineKeyboardMarkup.builder()
                        .keyboardRow(new InlineKeyboardRow(
                                InlineKeyboardButton.builder()
                                        .text(adminLabels.dashboardBtnConfirm())
                                        .callbackData(InlineMenuCallbacks.ADMIN_DASHBOARD_RESET_CONFIRM)
                                        .build(),
                                InlineKeyboardButton.builder()
                                        .text(adminLabels.dashboardBtnCancel())
                                        .callbackData(InlineMenuCallbacks.ADMIN_DASHBOARD_RESET_CANCEL)
                                        .build()))
                        .build())
                .build();
        tgClient.execute(message);
    }

    @Retryable
    @SneakyThrows
    public void sendDashboardOneTimePassword(
            UserState userState,
            DashboardAuthService.PasswordResetResult result,
            String dashboardUrl
    ) {
        String primaryLogin = (result.username() != null && !result.username().isBlank())
                ? result.username()
                : String.valueOf(result.telegramId());
        String urlLine = (dashboardUrl != null && !dashboardUrl.isBlank())
                ? "\nURL: " + escapeHtml(dashboardUrl)
                : "";

        SendMessage message = SendMessage.builder()
                .chatId(userState.getChatId())
                .parseMode("HTML")
                .linkPreviewOptions(LinkPreviewOptions.builder().isDisabled(true).build())
                .text(adminLabels.dashboardOneTimePassword(
                        escapeHtml(primaryLogin),
                        escapeHtml(result.plaintextPassword()),
                        urlLine))
                .replyMarkup(InlineKeyboardMarkup.builder()
                        .keyboardRow(new InlineKeyboardRow(InlineKeyboardButton.builder()
                                .text(adminLabels.dashboardBtnDeleteMsg())
                                .callbackData(InlineMenuCallbacks.NTFN_OK)
                                .build()))
                        .build())
                .build();
        tgClient.execute(message);
    }

    private String formatDashboardLogin(String username, Long telegramId) {
        if (username != null && !username.isBlank()) {
            return adminLabels.dashboardLoginWithId(username, telegramId);
        }
        return String.valueOf(telegramId);
    }

    private String escapeHtml(String input) {
        if (input == null) {
            return "";
        }
        return input.replace("&", "&amp;")
                .replace("<", "&lt;")
                .replace(">", "&gt;");
    }

    @SneakyThrows
    public void usdtExchangeProvider(UserState userState,
                                    UsdtExchangeProvider provider,
                                    boolean configured) {
        boolean ff = provider == UsdtExchangeProvider.FIXEDFLOAT;
        tgClient.execute(EditMessageText.builder()
                .chatId(userState.getChatId()).messageId(userState.getMenuMessageId())
                .text(adminLabels.usdtExchangeProvider(ff ? "ff.io (Float)" : "Bybit", configured))
                .replyMarkup(InlineKeyboardMarkup.builder()
                        .keyboardRow(new InlineKeyboardRow(InlineKeyboardButton.builder()
                                .text((ff ? "" : "✅ ") + "Bybit")
                                .callbackData(InlineMenuCallbacks.USDT_EXCHANGE_BYBIT).build()))
                        .keyboardRow(new InlineKeyboardRow(InlineKeyboardButton.builder()
                                .text((ff ? "✅ " : "") + "ff.io (Float, 0.5%)")
                                .callbackData(InlineMenuCallbacks.USDT_EXCHANGE_FIXEDFLOAT).build()))
                        .keyboardRow(new InlineKeyboardRow(InlineKeyboardButton.builder()
                                .text(commonLabels.goBack()).callbackData(InlineMenuCallbacks.GO_BACK).build()))
                        .build()).build());
    }

    private InlineKeyboardMarkup getAmlProvidersReplyMarkup() {
        return InlineKeyboardMarkup
                .builder()
                .keyboardRow(
                        new InlineKeyboardRow(
                                InlineKeyboardButton
                                        .builder()
                                        .text("Elliptic")
                                        .callbackData(InlineMenuCallbacks.MANAGE_AML_PROVIDER_CHOOSE_ELLIPTIC)
                                        .build()))
                .keyboardRow(
                        new InlineKeyboardRow(
                                InlineKeyboardButton
                                        .builder()
                                        .text("Bitok")
                                        .callbackData(InlineMenuCallbacks.MANAGE_AML_PROVIDER_CHOOSE_BITOK)
                                        .build()))
                .keyboardRow(
                        new InlineKeyboardRow(
                                InlineKeyboardButton
                                        .builder()
                                        .text(commonLabels.toMainMenu())
                                        .callbackData(InlineMenuCallbacks.TO_MAIN_MENU)
                                        .build(),
                                InlineKeyboardButton
                                        .builder()
                                        .text(commonLabels.goBack())
                                        .callbackData(InlineMenuCallbacks.GO_BACK)
                                        .build()))
                .build();
    }

    private InlineKeyboardMarkup getAutoEnergyProvidersReplyMarkup() {
        return InlineKeyboardMarkup
                .builder()
                .keyboardRow(
                        new InlineKeyboardRow(
                                InlineKeyboardButton
                                        .builder()
                                        .text("itrx.io")
                                        .callbackData(InlineMenuCallbacks.MANAGE_AUTO_ENERGY_PROVIDER_CHOOSE_ITRX)
                                        .build()))
                .keyboardRow(
                        new InlineKeyboardRow(
                                InlineKeyboardButton
                                        .builder()
                                        .text("trxx.io")
                                        .callbackData(InlineMenuCallbacks.MANAGE_AUTO_ENERGY_PROVIDER_CHOOSE_TRXX)
                                        .build()))
                .keyboardRow(
                        new InlineKeyboardRow(
                                InlineKeyboardButton
                                        .builder()
                                        .text(commonLabels.toMainMenu())
                                        .callbackData(InlineMenuCallbacks.TO_MAIN_MENU)
                                        .build()))
                .build();
    }


    private InlineKeyboardMarkup getEnergyProvidersReplyMarkup() {
        return InlineKeyboardMarkup
                .builder()
                .keyboardRow(
                        new InlineKeyboardRow(
                                InlineKeyboardButton
                                        .builder()
                                        .text("itrx.io")
                                        .callbackData(InlineMenuCallbacks.MANAGE_ENERGY_PROVIDER_CHOOSE_ITRX)
                                        .build()))
                .keyboardRow(
                        new InlineKeyboardRow(
                                InlineKeyboardButton
                                        .builder()
                                        .text("catfee.io")
                                        .callbackData(InlineMenuCallbacks.MANAGE_ENERGY_PROVIDER_CHOOSE_CATFEE)
                                        .build()))
                .keyboardRow(
                        new InlineKeyboardRow(
                                InlineKeyboardButton
                                        .builder()
                                        .text("netts.io")
                                        .callbackData(InlineMenuCallbacks.MANAGE_ENERGY_PROVIDER_CHOOSE_NETTS)
                                        .build()))
                .keyboardRow(
                        new InlineKeyboardRow(
                                InlineKeyboardButton
                                        .builder()
                                        .text(commonLabels.toMainMenu())
                                        .callbackData(InlineMenuCallbacks.TO_MAIN_MENU)
                                        .build()))
                .build();
    }

    private InlineKeyboardMarkup getAdminMenuReplyMarkup() {
        return InlineKeyboardMarkup
                .builder()
                .keyboardRow(new InlineKeyboardRow(InlineKeyboardButton.builder()
                        .text(adminLabels.menuDashboard())
                        .callbackData(InlineMenuCallbacks.MANAGE_DASHBOARD).build()))
                .keyboardRow(new InlineKeyboardRow(InlineKeyboardButton.builder()
                        .text(adminLabels.menuUsdtExchange())
                        .callbackData(InlineMenuCallbacks.MANAGE_USDT_EXCHANGE).build()))
                .keyboardRow(
                        new InlineKeyboardRow(
                                InlineKeyboardButton
                                        .builder()
                                        .text(adminLabels.menuManageUsers())
                                        .callbackData(InlineMenuCallbacks.MANAGE_USERS)
                                        .build()))
                .keyboardRow(
                        new InlineKeyboardRow(
                                InlineKeyboardButton
                                        .builder()
                                        .text(adminLabels.menuManageGroups())
                                        .callbackData(InlineMenuCallbacks.MANAGE_GROUPS)
                                        .build()))
                .keyboardRow(
                        new InlineKeyboardRow(
                                InlineKeyboardButton
                                        .builder()
                                        .text(adminLabels.menuItrxBalance())
                                        .callbackData(InlineMenuCallbacks.MANAGE_ITRX_BALANCE)
                                        .build()))
                .keyboardRow(
                        new InlineKeyboardRow(
                                InlineKeyboardButton
                                        .builder()
                                        .text(adminLabels.menuSweepStats())
                                        .callbackData(InlineMenuCallbacks.MANAGE_SWEEP_BALANCE)
                                        .build()))
                .keyboardRow(
                        new InlineKeyboardRow(
                                InlineKeyboardButton
                                        .builder()
                                        .text(adminLabels.menuEnergyProvider())
                                        .callbackData(InlineMenuCallbacks.MANAGE_ENERGY_PROVIDER)
                                        .build()))
                .keyboardRow(
                        new InlineKeyboardRow(
                                InlineKeyboardButton
                                        .builder()
                                        .text(adminLabels.menuAutoEnergyProvider())
                                        .callbackData(InlineMenuCallbacks.MANAGE_AUTO_ENERGY_PROVIDER)
                                        .build()))
                .keyboardRow(
                        new InlineKeyboardRow(
                                InlineKeyboardButton
                                        .builder()
                                        .text(adminLabels.menuWithdrawSweep())
                                        .callbackData(InlineMenuCallbacks.MANAGE_WITHDRAW_TRX)
                                        .build()))
                .keyboardRow(
                        new InlineKeyboardRow(
                                InlineKeyboardButton.builder()
                                        .text(adminLabels.menuBybitWithdraw())
                                        .callbackData(InlineMenuCallbacks.MANAGE_BYBIT_WITHDRAW)
                                        .build()))
                .keyboardRow(
                        new InlineKeyboardRow(
                                InlineKeyboardButton
                                        .builder()
                                        .text(adminLabels.menuTariffs())
                                        .callbackData(InlineMenuCallbacks.MANAGE_TARIFFS)
                                        .build()))
                .keyboardRow(
                        new InlineKeyboardRow(
                                InlineKeyboardButton
                                        .builder()
                                        .text(adminLabels.menuRefPrograms())
                                        .callbackData(InlineMenuCallbacks.MANAGE_REFERRAL_PROGRAMS)
                                        .build()))
                .keyboardRow(
                        new InlineKeyboardRow(
                                InlineKeyboardButton
                                        .builder()
                                        .text(adminLabels.menuAmlProvider())
                                        .callbackData(InlineMenuCallbacks.MANAGE_AML_PROVIDER)
                                        .build()))
                .keyboardRow(
                        new InlineKeyboardRow(
                                InlineKeyboardButton
                                        .builder()
                                        .text(commonLabels.toMainMenu())
                                        .callbackData(InlineMenuCallbacks.TO_MAIN_MENU)
                                        .build()))
                .build();
    }

    private String getItrxBalanceMessage(ApiUsageResponse apiUsageResponse) {
        return adminLabels.itrxStats(
                FormattingTools.formatBalance(apiUsageResponse.getBalance()),
                FormattingTools.formatNumber(apiUsageResponse.getTotal_count()),
                FormattingTools.formatNumber(apiUsageResponse.getTotal_sum_energy()),
                FormattingTools.formatBalance(apiUsageResponse.getTotal_sum_trx()));
    }

    private String getSweepBalanceMessage(Map<CollectionWallet, Long> results) {
        return adminLabels.sweepStats(
                results.entrySet().stream()
                        .map(kv -> adminLabels.sweepStatsItem(kv.getKey().getWalletAddress(), FormattingTools.formatBalance(kv.getValue())))
                        .collect(Collectors.joining("\n\n")));
    }

    private InlineKeyboardMarkup getTransactionsMenuMarkup(List<UserWallet> wallets) {
        List<InlineKeyboardRow> walletRows = wallets.stream().map(wallet -> {
            InlineKeyboardRow row = new InlineKeyboardRow(
                    InlineKeyboardButton
                            .builder()
                            .text(WalletTools.formatTronAddressAndLabel(wallet.getAddress(), wallet.getLabel()))
                            .callbackData(wallet.getAddress())
                            .build());
            return row;
        }).toList();
        InlineKeyboardMarkup.InlineKeyboardMarkupBuilder<?, ?> builder = InlineKeyboardMarkup
                .builder();
        walletRows.forEach(builder::keyboardRow);

        return builder
                .keyboardRow(
                        new InlineKeyboardRow(
                                InlineKeyboardButton
                                        .builder()
                                        .text(commonLabels.toMainMenu())
                                        .callbackData(InlineMenuCallbacks.TO_MAIN_MENU)
                                        .build(),
                                InlineKeyboardButton
                                        .builder()
                                        .text(commonLabels.goBack())
                                        .callbackData(InlineMenuCallbacks.GO_BACK)
                                        .build()))
                .build();
    }
}
