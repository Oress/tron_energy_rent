package org.ipan.nrgyrent.telegram.handlers;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.List;
import java.util.Locale;

import org.ipan.nrgyrent.domain.exception.WalletAlreadyExistsException;
import org.ipan.nrgyrent.domain.model.UserRole;
import org.ipan.nrgyrent.domain.model.UserWallet;
import org.ipan.nrgyrent.domain.model.repository.UserWalletRepo;
import org.ipan.nrgyrent.domain.service.UserWalletService;
import org.ipan.nrgyrent.domain.service.commands.userwallet.AddOrUpdateUserWalletCommand;
import org.ipan.nrgyrent.telegram.InlineMenuCallbacks;
import org.ipan.nrgyrent.telegram.States;
import org.ipan.nrgyrent.telegram.i18n.CommonLabels;
import org.ipan.nrgyrent.telegram.i18n.TgUserLocaleProvider;
import org.ipan.nrgyrent.telegram.i18n.WalletLabels;
import org.ipan.nrgyrent.telegram.mapdb.TelegramStateInMem;
import org.ipan.nrgyrent.telegram.mapdb.UserStateInMem;
import org.ipan.nrgyrent.telegram.state.AddWalletState;
import org.ipan.nrgyrent.telegram.state.UserState;
import org.ipan.nrgyrent.telegram.views.CommonViews;
import org.ipan.nrgyrent.telegram.views.WalletsViews;
import org.junit.jupiter.api.AfterEach;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.CsvSource;
import org.junit.jupiter.params.provider.ValueSource;
import org.mapdb.DB;
import org.mapdb.DBMaker;
import org.mockito.ArgumentCaptor;
import org.springframework.context.support.ResourceBundleMessageSource;
import org.springframework.http.converter.json.Jackson2ObjectMapperBuilder;
import org.telegram.telegrambots.meta.api.methods.updatingmessages.EditMessageText;
import org.telegram.telegrambots.meta.api.objects.ApiResponse;
import org.telegram.telegrambots.meta.api.objects.CallbackQuery;
import org.telegram.telegrambots.meta.api.objects.Update;
import org.telegram.telegrambots.meta.api.objects.message.Message;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.InlineKeyboardMarkup;
import org.telegram.telegrambots.meta.api.objects.replykeyboard.buttons.InlineKeyboardRow;
import org.telegram.telegrambots.meta.exceptions.TelegramApiRequestException;
import org.telegram.telegrambots.meta.generics.TelegramClient;

class UserWalletsHandlerTest {
    private static final long USER_ID = 42L;
    private static final String ADDRESS = "TEUbZqhE3LkzsaubZzVLGDvYuYmvgCGXUk";

    private UserWalletService userWalletService;
    private UserWalletRepo userWalletRepo;
    private WalletsViews walletsViews;
    private DB db;
    private TelegramStateInMem state;
    private UserWalletsHandler handler;

    @BeforeEach
    void setUp() {
        userWalletService = mock(UserWalletService.class);
        userWalletRepo = mock(UserWalletRepo.class);
        walletsViews = mock(WalletsViews.class);
        db = DBMaker.memoryDB().make();
        state = new TelegramStateInMem(db, Jackson2ObjectMapperBuilder.json().build());
        handler = new UserWalletsHandler(state, userWalletService, userWalletRepo, walletsViews);
    }

    @AfterEach
    void tearDown() {
        db.close();
    }

    @ParameterizedTest
    @ValueSource(strings = {"NEW_WALLET_PROMPT_ADDRESS", "AUTO_TOPUP_NEW_WALLET_PROMPT_ADDRESS"})
    void duplicateAddressShowsAlreadyExistsAndStaysOnAddressPrompt(States promptState) {
        setUserState(promptState);
        UserWallet existing = new UserWallet();
        existing.setLabel("Main wallet");
        when(userWalletRepo.findByUserTelegramIdAndAddress(USER_ID, ADDRESS))
                .thenReturn(List.of(existing));

        handler.handlePromptNewAddress(user(), message(" " + ADDRESS + " "));

        assertEquals(promptState, user().getState());
        verify(walletsViews).updMenuToWalletAlreadyExists(any(), eq("Main wallet"));
        verify(walletsViews, never()).updMenuToPromptWalletLabel(any());
        verifyNoInteractions(userWalletService);
    }

    @ParameterizedTest
    @CsvSource({
            "NEW_WALLET_PROMPT_ADDRESS, NEW_WALLET_PROMPT_LABEL",
            "AUTO_TOPUP_NEW_WALLET_PROMPT_ADDRESS, AUTO_TOPUP_NEW_WALLET_PROMPT_LABEL"
    })
    void newAddressAdvancesToLabelPrompt(States promptState, States expectedLabelState) {
        setUserState(promptState);
        when(userWalletRepo.findByUserTelegramIdAndAddress(USER_ID, ADDRESS)).thenReturn(List.of());

        handler.handlePromptNewAddress(user(), message(" " + ADDRESS + " "));

        assertEquals(expectedLabelState, user().getState());
        assertEquals(ADDRESS, state.getOrCreateAddWalletState(USER_ID).getAddress());
        verify(walletsViews).updMenuToPromptWalletLabel(any());
    }

    @ParameterizedTest
    @CsvSource({
            "NEW_WALLET_PROMPT_LABEL, NEW_WALLET_PROMPT_ADDRESS",
            "AUTO_TOPUP_NEW_WALLET_PROMPT_LABEL, AUTO_TOPUP_NEW_WALLET_PROMPT_ADDRESS"
    })
    void duplicateExceptionInLabelStepReturnsUserToAddressPrompt(States labelState, States expectedAddressState) {
        setUserState(labelState);
        AddWalletState addWalletState = state.getOrCreateAddWalletState(USER_ID);
        state.updateAddWalletState(USER_ID, addWalletState.withAddress(ADDRESS));
        when(userWalletService.createWallet(any()))
                .thenThrow(WalletAlreadyExistsException.withExistingLabel("Wallet already exists", "Saved wallet"));

        handler.handlePromptNewLabel(user(), message("My Wallet"));

        assertEquals(expectedAddressState, user().getState());
        assertNull(state.getOrCreateAddWalletState(USER_ID).getAddress());
        verify(walletsViews).updMenuToWalletAlreadyExists(any(), eq("Saved wallet"));
        verify(walletsViews, never()).updMenuToAddWalletSuccessMenu(any());
    }

    @Test
    void missingAddressInLabelStepReturnsUserToAddressPrompt() {
        setUserState(States.NEW_WALLET_PROMPT_LABEL);

        handler.handlePromptNewLabel(user(), message("My Wallet"));

        assertEquals(States.NEW_WALLET_PROMPT_ADDRESS, user().getState());
        verify(walletsViews).updMenuToPromptWalletAddress(any());
        verifyNoInteractions(userWalletService);
    }

    @ParameterizedTest
    @CsvSource({
            "NEW_WALLET_PROMPT_LABEL, ADD_WALLETS_SUCCESS",
            "AUTO_TOPUP_NEW_WALLET_PROMPT_LABEL, AUTO_TOPUP_NEW_WALLET_PROMPT_SUCCESS"
    })
    void newWalletCreatesSuccessfullyAndClearsTemporaryState(States labelState, States expectedSuccessState) {
        setUserState(labelState);
        AddWalletState addWalletState = state.getOrCreateAddWalletState(USER_ID);
        state.updateAddWalletState(USER_ID, addWalletState.withAddress(ADDRESS));

        handler.handlePromptNewLabel(user(), message("My Wallet"));

        ArgumentCaptor<AddOrUpdateUserWalletCommand> commandCaptor =
                ArgumentCaptor.forClass(AddOrUpdateUserWalletCommand.class);
        verify(userWalletService).createWallet(commandCaptor.capture());
        assertEquals(USER_ID, commandCaptor.getValue().getUserId());
        assertEquals(ADDRESS, commandCaptor.getValue().getWalletAddress());
        assertEquals("My Wallet", commandCaptor.getValue().getLabel());
        assertEquals(expectedSuccessState, user().getState());
        assertNull(state.getOrCreateAddWalletState(USER_ID).getAddress());
        verify(walletsViews).updMenuToAddWalletSuccessMenu(any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "ru", "uk"})
    void walletAlreadyExistsViewRendersLocalizedPromptAndIgnoresNotModified(String language) throws Exception {
        setUserState(States.NEW_WALLET_PROMPT_ADDRESS);
        var source = new ResourceBundleMessageSource();
        source.setBasename("messages");
        source.setDefaultEncoding("UTF-8");
        var localeProvider = mock(TgUserLocaleProvider.class);
        when(localeProvider.getUserLocale()).thenReturn(Locale.forLanguageTag(language));

        var walletLabels = new WalletLabels(source, localeProvider);
        var commonLabels = new CommonLabels(source, localeProvider);
        var commonViews = new CommonViews(commonLabels);
        var tgClient = mock(TelegramClient.class);
        var realViews = new WalletsViews(tgClient, commonViews, walletLabels, commonLabels);

        realViews.updMenuToWalletAlreadyExists(user(), "my_wallet*1");

        ArgumentCaptor<EditMessageText> captor = ArgumentCaptor.forClass(EditMessageText.class);
        verify(tgClient).execute(captor.capture());
        String rendered = captor.getValue().getText();
        assertTrue(rendered.contains(walletLabels.walletAlreadyExists("my\\_wallet\\*1")));
        assertTrue(rendered.contains(walletLabels.promptAddress()));

        reset(tgClient);
        realViews.updMenuToWalletAlreadyExists(user(), null);
        ArgumentCaptor<EditMessageText> fallbackCaptor = ArgumentCaptor.forClass(EditMessageText.class);
        verify(tgClient).execute(fallbackCaptor.capture());
        assertTrue(fallbackCaptor.getValue().getText().contains(walletLabels.walletAlreadyExists()));
        assertTrue(fallbackCaptor.getValue().getText().contains(walletLabels.promptAddress()));

        TelegramApiRequestException notModified = new TelegramApiRequestException(
                "Error executing editMessageText",
                ApiResponse.builder().ok(false).errorCode(400)
                        .errorDescription("Bad Request: message is not modified").build());
        when(tgClient.execute(any(EditMessageText.class))).thenThrow(notModified);
        assertDoesNotThrow(() -> realViews.updMenuToWalletAlreadyExists(user(), "my_wallet*1"));

        TelegramApiRequestException otherError = new TelegramApiRequestException(
                "Error executing editMessageText",
                ApiResponse.builder().ok(false).errorCode(400)
                        .errorDescription("Bad Request: message to edit not found").build());
        when(tgClient.execute(any(EditMessageText.class))).thenThrow(otherError);
        assertThrows(TelegramApiRequestException.class,
                () -> realViews.updMenuToWalletAlreadyExists(user(), "my_wallet*1"));
    }

    @Test
    void openSortMenuAndMoveWalletsUpDownAndBack() {
        setUserState(States.WALLETS);
        UserWallet w1 = wallet(1L, "First");
        UserWallet w2 = wallet(2L, "Second");
        when(userWalletService.getWallets(USER_ID)).thenReturn(List.of(w1, w2));

        handler.handleOpenSortWallets(user(), callback("cb1", InlineMenuCallbacks.SORT_WALLETS));

        assertEquals(States.SORT_WALLETS, user().getState());
        verify(walletsViews).updMenuToSortWalletsMenu(eq(List.of(w1, w2)), any());

        when(userWalletService.moveWalletUp(USER_ID, 2L)).thenReturn(List.of(w2, w1));
        handler.handleSortWalletAction(user(), callback("cb2", InlineMenuCallbacks.getSortWalletUpCallback(2L)));
        verify(userWalletService).moveWalletUp(USER_ID, 2L);
        verify(walletsViews).updMenuToSortWalletsMenu(eq(List.of(w2, w1)), any());

        when(userWalletService.moveWalletDown(USER_ID, 2L)).thenReturn(List.of(w1, w2));
        handler.handleSortWalletAction(user(), callback("cb3", InlineMenuCallbacks.getSortWalletDownCallback(2L)));
        verify(userWalletService).moveWalletDown(USER_ID, 2L);

        handler.handleSortWalletAction(user(), callback("cb4", InlineMenuCallbacks.SORT_WALLET_NOOP));
        verify(walletsViews).answerCallbackQuery("cb4");

        handler.viewUserWallets(user(), callback("cb5", InlineMenuCallbacks.GO_BACK));
        assertEquals(States.WALLETS, user().getState());
        verify(walletsViews).updMenuToWalletsMenu(eq(List.of(w1, w2)), any());
    }

    @ParameterizedTest
    @ValueSource(strings = {"en", "ru", "uk"})
    void walletsMenuPlacesSortButtonBeforeMainMenuAndRendersSortArrows(String language) throws Exception {
        setUserState(States.WALLETS);
        var source = new ResourceBundleMessageSource();
        source.setBasename("messages");
        source.setDefaultEncoding("UTF-8");
        var localeProvider = mock(TgUserLocaleProvider.class);
        when(localeProvider.getUserLocale()).thenReturn(Locale.forLanguageTag(language));

        var walletLabels = new WalletLabels(source, localeProvider);
        var commonLabels = new CommonLabels(source, localeProvider);
        var commonViews = new CommonViews(commonLabels);
        var tgClient = mock(TelegramClient.class);
        var realViews = new WalletsViews(tgClient, commonViews, walletLabels, commonLabels);

        UserWallet w1 = wallet(1L, "One");
        UserWallet w2 = wallet(2L, "Two");
        UserWallet w3 = wallet(3L, "Three");

        // With 1 wallet, sort button is omitted
        realViews.updMenuToWalletsMenu(List.of(w1), user());
        ArgumentCaptor<EditMessageText> singleCaptor = ArgumentCaptor.forClass(EditMessageText.class);
        verify(tgClient).execute(singleCaptor.capture());
        List<InlineKeyboardRow> singleRows = singleCaptor.getValue().getReplyMarkup().getKeyboard();
        assertEquals(3, singleRows.size());
        assertEquals(InlineMenuCallbacks.TO_MAIN_MENU, singleRows.getLast().getFirst().getCallbackData());

        // With 2+ wallets, sort button appears immediately before Main menu
        reset(tgClient);
        realViews.updMenuToWalletsMenu(List.of(w1, w2, w3), user());
        ArgumentCaptor<EditMessageText> multiCaptor = ArgumentCaptor.forClass(EditMessageText.class);
        verify(tgClient).execute(multiCaptor.capture());
        List<InlineKeyboardRow> menuRows = multiCaptor.getValue().getReplyMarkup().getKeyboard();
        assertEquals(6, menuRows.size());
        assertEquals(InlineMenuCallbacks.SORT_WALLETS, menuRows.get(menuRows.size() - 2).getFirst().getCallbackData());
        assertEquals(walletLabels.sortWallets(), menuRows.get(menuRows.size() - 2).getFirst().getText());
        assertEquals(InlineMenuCallbacks.TO_MAIN_MENU, menuRows.getLast().getFirst().getCallbackData());

        // Sort menu has aligned up/down arrows and Main menu + Back row
        reset(tgClient);
        realViews.updMenuToSortWalletsMenu(List.of(w1, w2, w3), user());
        ArgumentCaptor<EditMessageText> sortCaptor = ArgumentCaptor.forClass(EditMessageText.class);
        verify(tgClient).execute(sortCaptor.capture());
        assertEquals(walletLabels.getWalletsSortManage(), sortCaptor.getValue().getText());
        InlineKeyboardMarkup sortMarkup = sortCaptor.getValue().getReplyMarkup();
        List<InlineKeyboardRow> sortRows = sortMarkup.getKeyboard();
        assertEquals(4, sortRows.size());
        // Row 0: no up, has down (up, name, down)
        assertEquals("·", sortRows.get(0).get(0).getText());
        assertEquals(InlineMenuCallbacks.SORT_WALLET_NOOP, sortRows.get(0).get(0).getCallbackData());
        assertEquals("One", sortRows.get(0).get(1).getText());
        assertEquals(InlineMenuCallbacks.SORT_WALLET_NOOP, sortRows.get(0).get(1).getCallbackData());
        assertEquals("⬇️", sortRows.get(0).get(2).getText());
        assertEquals(InlineMenuCallbacks.getSortWalletDownCallback(1L), sortRows.get(0).get(2).getCallbackData());
        // Row 1: has up and down (up, name, down)
        assertEquals("⬆️", sortRows.get(1).get(0).getText());
        assertEquals(InlineMenuCallbacks.getSortWalletUpCallback(2L), sortRows.get(1).get(0).getCallbackData());
        assertEquals("Two", sortRows.get(1).get(1).getText());
        assertEquals(InlineMenuCallbacks.SORT_WALLET_NOOP, sortRows.get(1).get(1).getCallbackData());
        assertEquals("⬇️", sortRows.get(1).get(2).getText());
        assertEquals(InlineMenuCallbacks.getSortWalletDownCallback(2L), sortRows.get(1).get(2).getCallbackData());
        // Row 2: has up, no down (up, name, down)
        assertEquals("⬆️", sortRows.get(2).get(0).getText());
        assertEquals(InlineMenuCallbacks.getSortWalletUpCallback(3L), sortRows.get(2).get(0).getCallbackData());
        assertEquals("Three", sortRows.get(2).get(1).getText());
        assertEquals(InlineMenuCallbacks.SORT_WALLET_NOOP, sortRows.get(2).get(1).getCallbackData());
        assertEquals("·", sortRows.get(2).get(2).getText());
        assertEquals(InlineMenuCallbacks.SORT_WALLET_NOOP, sortRows.get(2).get(2).getCallbackData());
        // Last row: Main menu + Back
        assertEquals(InlineMenuCallbacks.TO_MAIN_MENU, sortRows.get(3).get(0).getCallbackData());
        assertEquals(InlineMenuCallbacks.GO_BACK, sortRows.get(3).get(1).getCallbackData());
    }

    @Test
    void sortMenuDisplaysOnlyNameWithMiddleEllipsisWithoutChangingRegularWalletsMenu() throws Exception {
        var source = new ResourceBundleMessageSource();
        source.setBasename("messages");
        source.setDefaultEncoding("UTF-8");
        var localeProvider = mock(TgUserLocaleProvider.class);
        when(localeProvider.getUserLocale()).thenReturn(Locale.ENGLISH);

        var walletLabels = new WalletLabels(source, localeProvider);
        var commonLabels = new CommonLabels(source, localeProvider);
        var commonViews = new CommonViews(commonLabels);
        var tgClient = mock(TelegramClient.class);
        var realViews = new WalletsViews(tgClient, commonViews, walletLabels, commonLabels);

        UserWallet exact12 = wallet(1L, "Bybit Wallet");
        UserWallet longLatin = wallet(2L, "Very loooooong");
        UserWallet longCyrillic = wallet(3L, "Основной кошелек 1");
        UserWallet longWithEmoji = wallet(4L, "💰 Основной кошелек");
        UserWallet blankLabel = wallet(5L, "   ");

        List<UserWallet> wallets = List.of(exact12, longLatin, longCyrillic, longWithEmoji, blankLabel);

        // Regular wallets menu still shows ****suffix (label)
        realViews.updMenuToWalletsMenu(wallets, user());
        ArgumentCaptor<EditMessageText> menuCaptor = ArgumentCaptor.forClass(EditMessageText.class);
        verify(tgClient).execute(menuCaptor.capture());
        List<InlineKeyboardRow> menuRows = menuCaptor.getValue().getReplyMarkup().getKeyboard();
        assertEquals("****gCGXUk (Bybit Wallet)", menuRows.get(1).getFirst().getText());
        assertEquals("****gCGXUk (Very loooooong)", menuRows.get(2).getFirst().getText());

        // Sort menu shows name only, middle-ellipsized when > 12 code points, falling back to suffix when blank
        reset(tgClient);
        realViews.updMenuToSortWalletsMenu(wallets, user());
        ArgumentCaptor<EditMessageText> sortCaptor = ArgumentCaptor.forClass(EditMessageText.class);
        verify(tgClient).execute(sortCaptor.capture());
        List<InlineKeyboardRow> sortRows = sortCaptor.getValue().getReplyMarkup().getKeyboard();
        assertEquals("Bybit Wallet", sortRows.get(0).get(1).getText());
        assertEquals("Very loo…ong", sortRows.get(1).get(1).getText());
        assertEquals("Основной…к 1", sortRows.get(2).get(1).getText());
        assertEquals("💰 Основн…лек", sortRows.get(3).get(1).getText());
        assertEquals("****gCGXUk", sortRows.get(4).get(1).getText());
    }

    private UserWallet wallet(Long id, String label) {
        UserWallet wallet = new UserWallet();
        wallet.setId(id);
        wallet.setLabel(label);
        wallet.setAddress(ADDRESS);
        return wallet;
    }

    private Update callback(String id, String data) {
        CallbackQuery cb = new CallbackQuery();
        cb.setId(id);
        cb.setData(data);
        Update update = new Update();
        update.setCallbackQuery(cb);
        return update;
    }

    private void setUserState(States currentState) {
        state.updateUserState(USER_ID, UserStateInMem.builder()
                .telegramId(USER_ID)
                .chatId(USER_ID)
                .menuMessageId(10)
                .role(UserRole.USER)
                .state(currentState)
                .build());
    }

    private UserState user() {
        return state.getOrCreateUserState(USER_ID);
    }

    private Update message(String text) {
        Message message = new Message();
        message.setText(text);
        Update update = new Update();
        update.setMessage(message);
        return update;
    }
}
