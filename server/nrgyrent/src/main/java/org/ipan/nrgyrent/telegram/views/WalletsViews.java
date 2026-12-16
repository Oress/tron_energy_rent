package org.ipan.nrgyrent.telegram.views;

import java.util.ArrayList;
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
import org.telegram.telegrambots.meta.api.methods.AnswerCallbackQuery;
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
    public void updMenuToSortWalletsMenu(List<UserWallet> wallets, UserState userState) {
        EditMessageText message = EditMessageText
                .builder()
                .chatId(userState.getChatId())
                .messageId(userState.getMenuMessageId())
                .text(walletLabels.getWalletsSortManage())
                .replyMarkup(getSortWalletsMenuMarkup(wallets))
                .build();
        executeEditIgnoreNotModified(message, userState);
    }

    public void answerCallbackQuery(String callbackQueryId) {
        if (callbackQueryId == null) {
            return;
        }
        try {
            tgClient.execute(AnswerCallbackQuery.builder().callbackQueryId(callbackQueryId).build());
        } catch (Exception e) {
            logger.debug("Failed to answer callback query {}", callbackQueryId, e);
        }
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
        executeEditIgnoreNotModified(message, userState);
    }

    @SneakyThrows
    private void executeEditIgnoreNotModified(EditMessageText message, UserState userState) {
        try {
            tgClient.execute(message);
        } catch (TelegramApiRequestException e) {
            if (Integer.valueOf(400).equals(e.getErrorCode()) && e.getApiResponse() != null
                    && e.getApiResponse().startsWith("Bad Request: message is not modified")) {
                logger.debug("Message is already up to date for chat {}, message {}",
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

        if (wallets.size() > 1) {
            builder.keyboardRow(
                    new InlineKeyboardRow(
                            InlineKeyboardButton
                                    .builder()
                                    .text(walletLabels.sortWallets())
                                    .callbackData(InlineMenuCallbacks.SORT_WALLETS)
                                    .build()));
        }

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

    private InlineKeyboardMarkup getSortWalletsMenuMarkup(List<UserWallet> wallets) {
        InlineKeyboardMarkup.InlineKeyboardMarkupBuilder<?, ?> builder = InlineKeyboardMarkup.builder();
        int size = wallets.size();
        for (int i = 0; i < size; i++) {
            UserWallet wallet = wallets.get(i);
            List<InlineKeyboardButton> buttons = new ArrayList<>(3);
            buttons.add(InlineKeyboardButton
                    .builder()
                    .text(getWalletLabel(wallet))
                    .callbackData(InlineMenuCallbacks.SORT_WALLET_NOOP)
                    .build());
            buttons.add(InlineKeyboardButton
                    .builder()
                    .text(i > 0 ? "⬆️" : "·")
                    .callbackData(i > 0
                            ? InlineMenuCallbacks.getSortWalletUpCallback(wallet.getId())
                            : InlineMenuCallbacks.SORT_WALLET_NOOP)
                    .build());
            buttons.add(InlineKeyboardButton
                    .builder()
                    .text(i < size - 1 ? "⬇️" : "·")
                    .callbackData(i < size - 1
                            ? InlineMenuCallbacks.getSortWalletDownCallback(wallet.getId())
                            : InlineMenuCallbacks.SORT_WALLET_NOOP)
                    .build());
            builder.keyboardRow(new InlineKeyboardRow(buttons));
        }

        return builder.keyboardRow(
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

    private String getWalletLabel(UserWallet wallet) {
        return "%s (%s)".formatted(WalletTools.formatTronAddressSuffixOnly(wallet.getAddress()), wallet.getLabel());
    }
}
