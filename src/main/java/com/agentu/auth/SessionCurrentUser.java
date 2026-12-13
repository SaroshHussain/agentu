package com.agentu.auth;

import java.util.Optional;

import com.agentu.auth.persistence.UserAccountRepository;
import com.agentu.common.sample.SampleIds;
import com.agentu.common.persistence.UserAccount;
import org.springframework.stereotype.Component;
import org.springframework.web.context.request.RequestContextHolder;
import org.springframework.web.context.request.ServletRequestAttributes;

/**
 * Real {@link CurrentUser} implementation for Z1.
 *
 * <p>Inside an HTTP request it returns the user behind the validated bearer session. Outside a
 * request (scheduled jobs and the M1 foundation test) it returns the shared sample profile so the
 * placeholder query interfaces keep working until their owners replace them.</p>
 */
@Component
class SessionCurrentUser implements CurrentUser {

    private static final Profile SAMPLE_PROFILE =
            new Profile(SampleIds.USER, "student@example.test", "Sample Student");

    private final UserAccountRepository users;

    SessionCurrentUser(UserAccountRepository users) {
        this.users = users;
    }

    @Override
    public Optional<Profile> current() {
        if (RequestContextHolder.getRequestAttributes() instanceof ServletRequestAttributes attributes) {
            Object value = attributes.getRequest().getAttribute(SessionAuthInterceptor.ATTRIBUTE);
            if (!(value instanceof CurrentSession session)) {
                return Optional.empty();
            }
            return users.findById(session.userId())
                    .map(SessionCurrentUser::profile);
        }
        return Optional.of(SAMPLE_PROFILE);
    }

    private static Profile profile(UserAccount user) {
        return new Profile(user.getId(), user.getEmail(), user.getDisplayName(), user.getClassroomSyncedAt());
    }
}
