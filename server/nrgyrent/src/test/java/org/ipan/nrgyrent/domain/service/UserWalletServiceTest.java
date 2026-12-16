package org.ipan.nrgyrent.domain.service;

import static org.junit.jupiter.api.Assertions.*;
import static org.mockito.Mockito.*;

import java.util.List;

import jakarta.persistence.EntityManager;
import org.ipan.nrgyrent.domain.exception.WalletAlreadyExistsException;
import org.ipan.nrgyrent.domain.model.AppUser;
import org.ipan.nrgyrent.domain.model.UserWallet;
import org.ipan.nrgyrent.domain.model.repository.AutoDelegationSessionRepo;
import org.ipan.nrgyrent.domain.model.repository.UserWalletRepo;
import org.ipan.nrgyrent.domain.service.commands.userwallet.AddOrUpdateUserWalletCommand;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;

class UserWalletServiceTest {
    private static final long USER_ID = 42L;
    private static final String ADDRESS = "TEUbZqhE3LkzsaubZzVLGDvYuYmvgCGXUk";

    private UserWalletRepo userWalletRepo;
    private AutoDelegationSessionRepo autoDelegationSessionRepo;
    private AutoDelegationSessionDeactivator autoDelegationSessionDeactivator;
    private EntityManager entityManager;
    private UserWalletService service;

    @BeforeEach
    void setUp() {
        userWalletRepo = mock(UserWalletRepo.class);
        autoDelegationSessionRepo = mock(AutoDelegationSessionRepo.class);
        autoDelegationSessionDeactivator = mock(AutoDelegationSessionDeactivator.class);
        entityManager = mock(EntityManager.class);
        service = new UserWalletService(userWalletRepo, autoDelegationSessionRepo, autoDelegationSessionDeactivator) {
            @Override
            public EntityManager getEntityManager() {
                return entityManager;
            }
        };
    }

    @Test
    void createWalletThrowsWalletAlreadyExistsExceptionWhenDuplicate() {
        UserWallet existing = new UserWallet();
        existing.setLabel("Trading");
        when(userWalletRepo.findByUserTelegramIdAndAddress(USER_ID, ADDRESS))
                .thenReturn(List.of(existing));

        AddOrUpdateUserWalletCommand command = AddOrUpdateUserWalletCommand.builder()
                .userId(USER_ID)
                .walletAddress(ADDRESS)
                .label("Main")
                .build();

        WalletAlreadyExistsException ex =
                assertThrows(WalletAlreadyExistsException.class, () -> service.createWallet(command));
        assertEquals("Trading", ex.getExistingLabel());
        verify(entityManager, never()).persist(any());
    }

    @Test
    void createWalletPersistsNewWallet() {
        AppUser user = new AppUser();
        user.setTelegramId(USER_ID);
        when(userWalletRepo.findByUserTelegramIdAndAddress(USER_ID, ADDRESS)).thenReturn(List.of());
        when(entityManager.getReference(AppUser.class, USER_ID)).thenReturn(user);

        AddOrUpdateUserWalletCommand command = AddOrUpdateUserWalletCommand.builder()
                .userId(USER_ID)
                .walletAddress(ADDRESS)
                .label("Main")
                .build();

        UserWallet created = service.createWallet(command);

        assertEquals(ADDRESS, created.getAddress());
        assertEquals("Main", created.getLabel());
        assertSame(user, created.getUser());
        verify(entityManager).persist(created);
    }
}
