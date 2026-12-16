package org.ipan.nrgyrent.telegram.views;

import java.util.List;

import org.ipan.nrgyrent.domain.model.UserWallet;
import org.ipan.nrgyrent.telegram.InlineMenuCallbacks;
import org.ipan.nrgyrent.telegram.i18n.CommonLabels;
import org.ipan.nrgyrent.telegram.i18n.WalletLabels;
import org.ipan.nrgyrent.telegram.state.UserState;
import org.ipan.nrgyrent.telegram.utils.ParseUtils;
import org.ipan.nrgyrent.telegram.utils.WalletTools;
import org.springframework.retry.annotation.Retryable;
import org.springframework.stereotype.Component;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageText;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardButton;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardRow;
import org.telegram.telegrambots.meta.exceptions.TelegramApiRequestException;
import org.telegram.telegrambots.meta.generics.TelegramClient;

import lombok.AllArgsConstructor;
import lombok.SneakyThrows;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@Component
@AllArgsConstructor
public class WalletsViews {
    public static final String OPEN_WALLET = "/wallet/";

    private final TelegramClient tgClient;
    private final CommonViews commonViews;
    private final WalletLabels walletLabels;
    private final CommonLabels commonLabels;

    @Retryable
    @SneakyThrows
    public void updMenuToWalletsMenu(List<UserWallet> wallets, UserState userState) {
        EditMessageText message = EditMessageText
                .builder()
                .chatId(userState.getChatId())
                .messageId(userState.getMenuMessageId())
                .text(walletLabels.getWalletsManage())
                .replyMarkup(getWalletsMenuMarkup(wallets))
                .build();
        tgClient.execute(message);
    }

    @Retryable
    @SneakyThrows
    public void showWalletDetails(UserWallet wallet, UserState userState) {
        EditMessageText message = EditMessageText
                .builder()
                .chatId(userState.getChatId())
                .messageId(userState.getMenuMessageId())
                .text(getWalletDetails(wallet))
                .replyMarkup(commonViews.getToMainMenuAndBackMarkup())
                .build();
        tgClient.execute(message);
    }

    @Retryable
    @SneakyThrows
    public void updMenuToDeleteWalletSuccessMenu(UserState userState) {
        EditMessageText message = EditMessageText
                .builder()
                .chatId(userState.getChatId())
                .messageId(userState.getMenuMessageId())
                .text(walletLabels.deleteWalletSuccess())
                .replyMarkup(commonViews.getToMainMenuAndBackMarkup())
                .build();
        tgClient.execute(message);
    }

    @Retryable
    @SneakyThrows
    public void updMenuToAddWalletSuccessMenu(UserState userState) {
        EditMessageText message = EditMessageText
                .builder()
                .chatId(userState.getChatId())
                .messageId(userState.getMenuMessageId())
                .text(walletLabels.addWalletSuccess())
                .replyMarkup(commonViews.getToMainMenuAndBackMarkup())
                .build();
        tgClient.execute(message);
    }

    @Retryable
    @SneakyThrows
    public void updMenuToPromptWalletAddress(UserState userState) {
        EditMessageText message = EditMessageText
                .builder()
                .chatId(userState.getChatId())
                .messageId(userState.getMenuMessageId())
                .text(walletLabels.promptAddress())
                .replyMarkup(commonViews.getToMainMenuAndBackMarkup())
                .parseMode("MARKDOWN")
                .build();
        tgClient.execute(message);
    }

    @Retryable
    @SneakyThrows
    public void updMenuToWalletAlreadyExists(UserState userState, String existingLabel) {
        String errorText = existingLabel != null && !existingLabel.isBlank()
                ? walletLabels.walletAlreadyExists(ParseUtils.escapeMarkdown(existingLabel))
                : walletLabels.walletAlreadyExists();
        EditMessageText message = EditMessageText
                .builder()
                .chatId(userState.getChatId())
                .messageId(userState.getMenuMessageId())
                .text(errorText + "\n\n" + walletLabels.promptAddress())
                .replyMarkup(commonViews.getToMainMenuAndBackMarkup())
                .parseMode("MARKDOWN")
                .build();
        try {
            tgClient.execute(message);
        } catch (TelegramApiRequestException e) {
            if (Integer.valueOf(400).equals(e.getErrorCode()) && e.getApiResponse() != null
                    && e.getApiResponse().startsWith("Bad Request: message is not modified")) {
                logger.debug("Wallet already exists prompt is already shown for chat {}, message {}",
                        userState.getChatId(), userState.getMenuMessageId());
                return;
            }
            throw e;
        }
    }

    @Retryable
    @SneakyThrows
    public void updMenuToPromptWalletLabel(UserState userState) {
        EditMessageText message = EditMessageText
                .builder()
                .chatId(userState.getChatId())
                .messageId(userState.getMenuMessageId())
                .text(walletLabels.promptLabel())
                .replyMarkup(commonViews.getToMainMenuMarkup())
                .parseMode("MARKDOWN")
                .build();
        tgClient.execute(message);
    }

    private String getWalletDetails(UserWallet wallet) {
        return walletLabels.item(wallet.getLabel(), wallet.getAddress());
    }

    private InlineKeyboardMarkup getWalletsMenuMarkup(List<UserWallet> wallets) {
        List<InlineKeyboardRow> walletRows = wallets.stream().map(wallet -> {
            InlineKeyboardRow row = new InlineKeyboardRow(
                    InlineKeyboardButton
                            .builder()
                            .text(getWalletLabel(wallet))
                            .callbackData(OPEN_WALLET + wallet.getId().toString())
                            .build(),
                    InlineKeyboardButton
                            .builder()
                            .text(walletLabels.deleteWallet())
                            .callbackData("delete_wallet " + wallet.getId().toString())
                            .build());
            return row;
        }).toList();

        InlineKeyboardMarkup.InlineKeyboardMarkupBuilder<?, ?> builder = InlineKeyboardMarkup
                .builder()
                .keyboardRow(
                        new InlineKeyboardRow(
                                InlineKeyboardButton
                                        .builder()
                                        .text(walletLabels.addWallet())
                                        .callbackData(InlineMenuCallbacks.ADD_WALLETS)
                                        .build()));
        walletRows.forEach(builder::keyboardRow);

        return builder.keyboardRow(
                new InlineKeyboardRow(
                        InlineKeyboardButton
                                .builder()
                                .text(commonLabels.toMainMenu())
                                .callbackData(InlineMenuCallbacks.TO_MAIN_MENU)
                                .build())

        )
                .build();
    }

    private String getWalletLabel(UserWallet wallet) {
        return "%s (%s)".formatted(WalletTools.formatTronAddressSuffixOnly(wallet.getAddress()), wallet.getLabel());
    }
}
