package org.ipan.nrgyrent.domain.service;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

import org.apache.commons.lang3.NotImplementedException;
import org.ipan.nrgyrent.domain.exception.WalletAlreadyExistsException;
import org.ipan.nrgyrent.domain.model.AppUser;
import org.ipan.nrgyrent.domain.model.UserWallet;
import org.ipan.nrgyrent.domain.model.autodelegation.AutoDelegationSession;
import org.ipan.nrgyrent.domain.model.repository.AutoDelegationSessionRepo;
import org.ipan.nrgyrent.domain.model.repository.UserWalletRepo;
import org.ipan.nrgyrent.domain.service.commands.userwallet.AddOrUpdateUserWalletCommand;
import org.ipan.nrgyrent.domain.service.commands.userwallet.DeleteUserWalletCommand;
import org.springframework.beans.factory.annotation.Lookup;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.bind.annotation.GetMapping;

import jakarta.persistence.EntityManager;
import lombok.AllArgsConstructor;

@Service
@AllArgsConstructor
public class UserWalletService {
    private UserWalletRepo userWalletRepo;
    private AutoDelegationSessionRepo autoDelegationSessionRepo;
    private AutoDelegationSessionDeactivator autoDelegationSessionDeactivator;

    @Transactional
    public UserWallet createWallet(AddOrUpdateUserWalletCommand command) {
        EntityManager em = getEntityManager();

        List<UserWallet> alreadyPresent = userWalletRepo.findByUserTelegramIdAndAddress(command.getUserId(), command.getWalletAddress());
        if (!alreadyPresent.isEmpty()) {
            throw WalletAlreadyExistsException.withExistingLabel(
                    "Wallet already exists", alreadyPresent.getFirst().getLabel());
        }

        AppUser user = em.getReference(AppUser.class, command.getUserId());
        Integer maxSortOrder = userWalletRepo.findMaxSortOrderByUserTelegramId(command.getUserId());

        UserWallet userWallet = new UserWallet();
        userWallet.setAddress(command.getWalletAddress());
        userWallet.setLabel(command.getLabel());
        userWallet.setUser(user);
        if (maxSortOrder != null) {
            userWallet.setSortOrder(maxSortOrder + 1);
        }

        em.persist(userWallet);

        return userWallet;
    }

    @GetMapping
    @Transactional(readOnly = true)
    public List<UserWallet> getWallets(Long userId) {
        return userWalletRepo.findByUserTelegramIdOrdered(userId);
    }

    @Transactional
    public List<UserWallet> moveWalletUp(Long userId, Long walletId) {
        return moveWallet(userId, walletId, -1);
    }

    @Transactional
    public List<UserWallet> moveWalletDown(Long userId, Long walletId) {
        return moveWallet(userId, walletId, 1);
    }

    private List<UserWallet> moveWallet(Long userId, Long walletId, int delta) {
        List<UserWallet> wallets = new ArrayList<>(userWalletRepo.findByUserTelegramIdOrdered(userId));
        int currentIndex = -1;
        for (int i = 0; i < wallets.size(); i++) {
            if (walletId.equals(wallets.get(i).getId())) {
                currentIndex = i;
                break;
            }
        }

        if (currentIndex < 0) {
            return wallets;
        }

        int targetIndex = currentIndex + delta;
        if (targetIndex < 0 || targetIndex >= wallets.size()) {
            return wallets;
        }

        Collections.swap(wallets, currentIndex, targetIndex);
        for (int i = 0; i < wallets.size(); i++) {
            wallets.get(i).setSortOrder(i);
        }
        userWalletRepo.saveAll(wallets);
        return wallets;
    }

    @Transactional
    public void deleteWallet(DeleteUserWalletCommand command) {
        EntityManager em = getEntityManager();

        UserWallet userWallet = em.find(UserWallet.class, command.getWalletId());
        if (userWallet == null || !userWallet.getUser().getTelegramId().equals(command.getUserId())) {
            throw new IllegalArgumentException("Wallet not found");
        }

        List<AutoDelegationSession> activeSessions = autoDelegationSessionRepo
                .findByAddressAndUserTelegramIdAndActive(
                        userWallet.getAddress(),
                        userWallet.getUser().getTelegramId(),
                        Boolean.TRUE);
        activeSessions.forEach(session -> autoDelegationSessionDeactivator
                .deactivateSessionManually(session.getId(), userWallet.getUser().getTelegramId()));

        em.remove(userWallet);
    }

    @Lookup
    public EntityManager getEntityManager() {
        throw new NotImplementedException();
    }
}
