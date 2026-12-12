package com.agentu.auth;

import java.util.Objects;
import java.util.UUID;

import com.agentu.auth.persistence.GoogleAccount;
import com.agentu.auth.persistence.GoogleAccountRepository;
import com.agentu.auth.persistence.UserAccountRepository;
import com.agentu.common.persistence.UserAccount;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Finds or creates the AgentU account behind a verified Google identity.
 *
 * <p>Sign-in is synchronized in this process because the first request for a new student can race
 * with a retry from the mobile client. The unique constraint on the Google subject is the database
 * backstop. The service is written for the single backend instance used by the course demo; a
 * multi-instance deployment would add a retry around the unique constraint instead.</p>
 */
@Service
class AccountService {

    private static final Logger log = LoggerFactory.getLogger(AccountService.class);

    private final UserAccountRepository users;
    private final GoogleAccountRepository googleAccounts;
    private final TransactionTemplate transactions;

    AccountService(UserAccountRepository users, GoogleAccountRepository googleAccounts,
                   TransactionTemplate transactions) {
        this.users = users;
        this.googleAccounts = googleAccounts;
        this.transactions = transactions;
    }

    /**
     * Resolves the account for a verified identity.
     *
     * <p>Precondition: the identity has a stable subject and a valid email. Postcondition: the
     * returned account has a non-null id and exactly one Google link exists for the subject.</p>
     *
     * @param identity verified Google identity
     * @return existing or newly persisted AgentU account
     */
    public synchronized UserAccount resolve(GoogleIdentityVerifier.Identity identity) {
        Objects.requireNonNull(identity, "identity");

        return transactions.execute(transaction -> googleAccounts.findBySubject(identity.subject())
                .map(link -> loadUser(link.getUser().getId()))
                .orElseGet(() -> linkNewIdentity(identity)));
    }

    private UserAccount loadUser(UUID userId) {
        UserAccount user = users.findById(userId)
                .orElseThrow(() -> new IllegalStateException("The linked AgentU account is missing"));
        // Touch the lazy fields so the detached entity is fully initialized after this transaction.
        user.getEmail();
        user.getDisplayName();
        return user;
    }

    private UserAccount linkNewIdentity(GoogleIdentityVerifier.Identity identity) {
        if (users.findByEmail(identity.email()).isPresent()) {
            throw new AccountLinkRequiredException();
        }
        UserAccount user = users.save(new UserAccount(identity.email(), identity.displayName()));

        GoogleAccount link = googleAccounts.save(
                new GoogleAccount(identity.subject(), identity.email(), user));
        log.info("Linked a new Google identity to user {}", user.getId());

        assert link.getUser().getId().equals(user.getId());
        return user;
    }

    private static class AccountLinkRequiredException extends ApiException {

        AccountLinkRequiredException() {
            super(HttpStatus.CONFLICT, "ACCOUNT_LINK_REQUIRED",
                    "This email already belongs to a different AgentU sign-in.");
        }
    }
}
