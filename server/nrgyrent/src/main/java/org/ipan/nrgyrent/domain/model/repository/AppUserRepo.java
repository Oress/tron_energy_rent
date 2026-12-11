package org.ipan.nrgyrent.domain.model.repository;

import java.util.List;
import java.util.Optional;
import java.util.Set;

import org.ipan.nrgyrent.domain.model.AppUser;
import org.ipan.nrgyrent.domain.model.UserRole;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;
import org.springframework.stereotype.Repository;

@Repository
public interface AppUserRepo extends JpaRepository<AppUser, Long> {
    Set<AppUser> findAllByGroupBalanceId(Long balanceId);
    AppUser findByBalanceId(Long balanceId);

    Optional<AppUser> findByTelegramUsernameIgnoreCase(String telegramUsername);

    @Query(value = """
            SELECT u FROM AppUser u
                WHERE LOWER(u.telegramUsername) LIKE LOWER(:username) OR LOWER(u.telegramFirstName) LIKE LOWER(:firstName)
                ORDER BY u.telegramUsername, u.telegramFirstName, u.id
            """
            )
    Page<AppUser> searchByUsernameAndFirstname(String username, String firstName, PageRequest of);

    List<AppUser> findAllByRole(UserRole role);
}
