package com.notify.account;

import java.util.List;
import java.util.Optional;
import java.util.UUID;
import com.notify.security.Role;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface UserAccountRepository extends JpaRepository<UserAccount, UUID> {

    List<UserAccount> findAllByOrderByFullNameAsc();

    List<UserAccount> findByRoleAndActiveTrue(Role role);

    Optional<UserAccount> findByAuthSubject(String authSubject);

    /** Case-insensitive, matching the unique index on LOWER(email). */
    @Query("select count(a) > 0 from UserAccount a where lower(a.email) = lower(:email)")
    boolean existsByEmail(String email);

    @Query("select count(a) > 0 from UserAccount a where lower(a.email) = lower(:email) and a.id <> :id")
    boolean existsByEmailAndIdNot(String email, UUID id);
}
