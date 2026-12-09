package com.notify.account;

import java.util.List;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;
import org.springframework.data.jpa.repository.Query;

public interface UserAccountRepository extends JpaRepository<UserAccount, UUID> {

    List<UserAccount> findAllByOrderByFullNameAsc();

    /** Case-insensitive, matching the unique index on LOWER(email). */
    @Query("select count(a) > 0 from UserAccount a where lower(a.email) = lower(:email)")
    boolean existsByEmail(String email);

    @Query("select count(a) > 0 from UserAccount a where lower(a.email) = lower(:email) and a.id <> :id")
    boolean existsByEmailAndIdNot(String email, UUID id);
}
