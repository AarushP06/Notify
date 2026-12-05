package com.notify.client;

import java.util.Optional;

import org.springframework.data.jpa.repository.JpaRepository;

public interface ClientAccountRepository extends JpaRepository<ClientAccount, Long> {

    Optional<ClientAccount> findByAuthSubject(String authSubject);

    boolean existsByAuthSubject(String authSubject);
}
