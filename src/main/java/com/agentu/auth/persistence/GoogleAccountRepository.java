package com.agentu.auth.persistence;

import java.util.Optional;
import java.util.UUID;

import org.springframework.data.jpa.repository.JpaRepository;

/** Read and write access to Google identity links. */
public interface GoogleAccountRepository extends JpaRepository<GoogleAccount, UUID> {

    Optional<GoogleAccount> findBySubject(String subject);
}
