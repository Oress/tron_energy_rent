package org.ipan.nrgyrent.telegram.handlers;

import java.util.List;
import java.util.Optional;

import org.ipan.nrgyrent.domain.exception.WalletAlreadyExistsException;
import org.ipan.nrgyrent.domain.model.UserWallet;
import org.ipan.nrgyrent.domain.model.repository.UserWalletRepo;
import org.ipan.nrgyrent.domain.service.UserWalletService;
import org.ipan.nrgyrent.domain.service.commands.userwallet.AddOrUpdateUserWalletCommand;
import org.ipan.nrgyrent.domain.service.commands.userwallet.DeleteUserWalletCommand;
import org.ipan.nrgyrent.telegram.InlineMenuCallbacks;
import org.ipan.nrgyrent.telegram.States;
import org.ipan.nrgyrent.telegram.state.AddWalletState;
import org.ipan.nrgyrent.telegram.state.TelegramState;
import org.ipan.nrgyrent.telegram.state.UserState;
import org.ipan.nrgyrent.telegram.statetransitions.MatchState;
import org.ipan.nrgyrent.telegram.statetransitions.MatchStates;
import org.ipan.nrgyrent.telegram.statetransitions.TransitionHandler;
import org.ipan.nrgyrent.telegram.statetransitions.UpdateType;
import org.ipan.nrgyrent.telegram.utils.WalletTools;
import org.ipan.nrgyrent.telegram.views.WalletsViews;
import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.message.Message;

import lombok.AllArgsConstructor;
import lombok.extern.slf4j.Slf4j;

@Slf4j
@AllArgsConstructor
@TransitionHandler
public class UserWalletsHandler {
    private final TelegramState telegramState;
    private final UserWalletService userWalletService;
    private final UserWalletRepo userWalletRepo;
    private final WalletsViews walletsViews;

    @MatchStates({
        @MatchState(state = States.MAIN_MENU, callbackData = InlineMenuCallbacks.WALLETS),
        @MatchState(state = States.ADD_WALLETS_SUCCESS, callbackData = InlineMenuCallbacks.GO_BACK),
        @MatchState(state = States.DELETE_WALLETS_SUCCESS, callbackData = InlineMenuCallbacks.GO_BACK),
        @MatchState(state = States.USER_WALLET_PREVIEW, callbackData = InlineMenuCallbacks.GO_BACK),
        @MatchState(state = States.NEW_WALLET_PROMPT_ADDRESS, callbackData = InlineMenuCallbacks.GO_BACK),
        @MatchState(state = States.SORT_WALLETS, callbackData = InlineMenuCallbacks.GO_BACK)
    })
    public void viewUserWallets(UserState userState, Update update) {
        List<UserWallet> wallets = userWalletService.getWallets(userState.getTelegramId());
        walletsViews.updMenuToWalletsMenu(wallets, userState);
        telegramState.updateUserState(userState.getTelegramId(), userState.withState(States.WALLETS));
    }

    @MatchStates({
            @MatchState(state = States.WALLETS, callbackData = InlineMenuCallbacks.ADD_WALLETS),
            @MatchState(state = States.AUTOTOPUP, callbackData = InlineMenuCallbacks.ADD_WALLETS),
    })
    public void handleAddNewWallet(UserState userState, Update update) {
        walletsViews.updMenuToPromptWalletAddress(userState);

        States newState = switch (userState.getState()) {
            case States.AUTOTOPUP -> States.AUTO_TOPUP_NEW_WALLET_PROMPT_ADDRESS;
            default -> States.NEW_WALLET_PROMPT_ADDRESS;
        };
        telegramState.updateUserState(userState.getTelegramId(), userState.withState(newState));
    }

    @MatchState(state = States.WALLETS, updateTypes = UpdateType.CALLBACK_QUERY)
    public void handleDeleteWallet(UserState userState, Update update) {
        CallbackQuery callbackQuery = update.getCallbackQuery();
        if (callbackQuery == null || callbackQuery.getData() == null) {
            return;
        }
        String data = callbackQuery.getData();
        if (data.startsWith(InlineMenuCallbacks.DELETE_WALLETS + " ")) {
            String walletIdStr = data.substring(InlineMenuCallbacks.DELETE_WALLETS.length() + 1);
            Long walletId;
            try {
                walletId = Long.parseLong(walletIdStr);
            } catch (NumberFormatException e) {
                logger.warn("Invalid wallet id for delete: {} user: {}", data, userState.getTelegramId());
                return;
            }
            try {
                userWalletService
                        .deleteWallet(DeleteUserWalletCommand.builder()
                                .walletId(walletId)
                                .userId(userState.getTelegramId())
                                .build());
            } catch (IllegalArgumentException e) {
                logger.warn("Cannot delete wallet {} for user {}: {}", walletId, userState.getTelegramId(), e.getMessage());
                return;
            }
            walletsViews.updMenuToDeleteWalletSuccessMenu(userState);
            telegramState.updateUserState(userState.getTelegramId(),
                    userState.withState(States.DELETE_WALLETS_SUCCESS));
        }
    }

    @MatchState(state = States.WALLETS, updateTypes = UpdateType.CALLBACK_QUERY)
    public void handleOpenWallet(UserState userState, Update update) {
        CallbackQuery callbackQuery = update.getCallbackQuery();
        if (callbackQuery == null || callbackQuery.getData() == null) {
            return;
        }
        String data = callbackQuery.getData();
        if (data.startsWith(WalletsViews.OPEN_WALLET)) {
            String walletIdStr = data.substring(WalletsViews.OPEN_WALLET.length());
            Long walletId;
            try {
                walletId = Long.parseLong(walletIdStr);
            } catch (NumberFormatException e) {
                logger.warn("Invalid wallet id for open: {} user: {}", data, userState.getTelegramId());
                return;
            }
            Optional<UserWallet> byId = userWalletRepo.findById(walletId);
            if (byId.isEmpty() || byId.get().getUser() == null
                    || !userState.getTelegramId().equals(byId.get().getUser().getTelegramId())) {
                logger.warn("Unauthorized or missing wallet preview attempt: walletId={} user={}",
                        walletId, userState.getTelegramId());
                return;
            }
            walletsViews.showWalletDetails(byId.get(), userState);
            telegramState.updateUserState(userState.getTelegramId(), userState.withState(States.USER_WALLET_PREVIEW));
        }
    }

    @MatchState(state = States.WALLETS, callbackData = InlineMenuCallbacks.SORT_WALLETS)
    public void handleOpenSortWallets(UserState userState, Update update) {
        List<UserWallet> wallets = userWalletService.getWallets(userState.getTelegramId());
        walletsViews.updMenuToSortWalletsMenu(wallets, userState);
        telegramState.updateUserState(userState.getTelegramId(), userState.withState(States.SORT_WALLETS));
    }

    @MatchState(state = States.SORT_WALLETS, updateTypes = UpdateType.CALLBACK_QUERY)
    public void handleSortWalletAction(UserState userState, Update update) {
        CallbackQuery callbackQuery = update.getCallbackQuery();
        if (callbackQuery == null || callbackQuery.getData() == null) {
            return;
        }

        String data = callbackQuery.getData();
        Long upWalletId = InlineMenuCallbacks.getWalletIdForSortUp(data);
        if (upWalletId != null) {
            List<UserWallet> updated = userWalletService.moveWalletUp(userState.getTelegramId(), upWalletId);
            walletsViews.updMenuToSortWalletsMenu(updated, userState);
            return;
        }

        Long downWalletId = InlineMenuCallbacks.getWalletIdForSortDown(data);
        if (downWalletId != null) {
            List<UserWallet> updated = userWalletService.moveWalletDown(userState.getTelegramId(), downWalletId);
            walletsViews.updMenuToSortWalletsMenu(updated, userState);
            return;
        }

        if (InlineMenuCallbacks.SORT_WALLET_NOOP.equals(data)) {
            walletsViews.answerCallbackQuery(callbackQuery.getId());
        }
    }


    @MatchStates({
            @MatchState(state = States.NEW_WALLET_PROMPT_ADDRESS, updateTypes = UpdateType.MESSAGE),
            @MatchState(state = States.AUTO_TOPUP_NEW_WALLET_PROMPT_ADDRESS, updateTypes = UpdateType.MESSAGE),
    })
    public void handlePromptNewAddress(UserState userState, Update update) {
        Message message = update.getMessage();
        if (message == null || !message.hasText()) {
            return;
        }

        String text = message.getText().trim();

        if (WalletTools.isValidTronAddress(text)) {
            List<UserWallet> existingWallets = userWalletRepo.findByUserTelegramIdAndAddress(userState.getTelegramId(), text);
            if (!existingWallets.isEmpty()) {
                logger.info("User {} tried to add already existing wallet {}", userState.getTelegramId(), text);
                walletsViews.updMenuToWalletAlreadyExists(userState, existingWallets.getFirst().getLabel());
                return;
            }

            AddWalletState addWalletState = telegramState.getOrCreateAddWalletState(userState.getTelegramId());
            telegramState.updateAddWalletState(userState.getTelegramId(), addWalletState.withAddress(text));

            States newState = switch (userState.getState()) {
                case States.AUTO_TOPUP_NEW_WALLET_PROMPT_ADDRESS -> States.AUTO_TOPUP_NEW_WALLET_PROMPT_LABEL;
                default -> States.NEW_WALLET_PROMPT_LABEL;
            };

            telegramState.updateUserState(userState.getTelegramId(), userState.withState(newState));
            walletsViews.updMenuToPromptWalletLabel(userState);
        }
        // TODO: send validation message to user
    }

    @MatchStates({
        @MatchState(state = States.NEW_WALLET_PROMPT_LABEL, updateTypes = UpdateType.MESSAGE),
        @MatchState(state = States.AUTO_TOPUP_NEW_WALLET_PROMPT_LABEL, updateTypes = UpdateType.MESSAGE)
    })
    public void handlePromptNewLabel(UserState userState, Update update) {
        Message message = update.getMessage();
        if (message == null || !message.hasText()) {
            return;
        }

        String text = message.getText();

        AddWalletState addWalletState = telegramState.getOrCreateAddWalletState(userState.getTelegramId());
        if (addWalletState.getAddress() == null || addWalletState.getAddress().isBlank()) {
            logger.warn("Missing wallet address in AddWalletState for user {}", userState.getTelegramId());
            telegramState.removeAddWalletState(userState.getTelegramId());
            telegramState.updateUserState(userState.getTelegramId(), userState.withState(getAddressPromptState(userState.getState())));
            walletsViews.updMenuToPromptWalletAddress(userState);
            return;
        }

        try {
            userWalletService.createWallet(
                    AddOrUpdateUserWalletCommand.builder()
                            .walletAddress(addWalletState.getAddress())
                            .label(text)
                            .userId(userState.getTelegramId())
                            .build());
        } catch (WalletAlreadyExistsException e) {
            logger.warn("Wallet already exists for user {}: {}", userState.getTelegramId(), addWalletState.getAddress());
            telegramState.removeAddWalletState(userState.getTelegramId());
            telegramState.updateUserState(userState.getTelegramId(), userState.withState(getAddressPromptState(userState.getState())));
            walletsViews.updMenuToWalletAlreadyExists(userState, e.getExistingLabel());
            return;
        }

        telegramState.removeAddWalletState(userState.getTelegramId());

        States newState = switch (userState.getState()) {
            case States.AUTO_TOPUP_NEW_WALLET_PROMPT_LABEL -> States.AUTO_TOPUP_NEW_WALLET_PROMPT_SUCCESS;
            default -> States.ADD_WALLETS_SUCCESS;
        };

        telegramState.updateUserState(userState.getTelegramId(), userState.withState(newState));
        walletsViews.updMenuToAddWalletSuccessMenu(userState);
    }

    private States getAddressPromptState(States currentState) {
        return switch (currentState) {
            case States.AUTO_TOPUP_NEW_WALLET_PROMPT_LABEL -> States.AUTO_TOPUP_NEW_WALLET_PROMPT_ADDRESS;
            default -> States.NEW_WALLET_PROMPT_ADDRESS;
        };
    }
}
