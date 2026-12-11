package com.agentu.auth.persistence;

import java.util.Optional;
import java.util.UUID;

import com.agentu.common.persistence.UserAccount;
import org.springframework.data.jpa.repository.JpaRepository;

/** Read and write access to AgentU accounts for sign-in. */
public interface UserAccountRepository extends JpaRepository<UserAccount, UUID> {

    Optional<UserAccount> findByEmail(String email);
}
