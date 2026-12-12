package com.pnkx.ai.security;

import com.pnkx.common.core.domain.model.LoginUser;
import org.springframework.security.core.Authentication;
import org.springframework.stereotype.Component;

import java.util.Set;

/**
 * Builds server-verified principals. HTTP entries derive them from the authenticated login;
 * scheduled entries derive them from an already-validated subscription (explicit owner and
 * purpose). Worker threads never reflectively guess the login user and never enter the
 * anonymous cache bucket.
 */
@Component
public class AiContextFactory {

    public AiExecutionPrincipal fromAuthentication(Authentication authentication, Set<String> capabilities) {
        if (authentication == null
                || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof LoginUser login)
                || login.getUser() == null
                || login.getUser().getUserId() == null) {
            throw new IllegalArgumentException("需要有效登录身份");
        }
        return AiExecutionPrincipal.forUser(login.getUser().getUserId(), capabilities);
    }

    public AiExecutionPrincipal forScheduledTask(long ownerUserId, String taskKey, Set<String> capabilities) {
        return AiExecutionPrincipal.forScheduledTask(ownerUserId, taskKey, capabilities);
    }

    /**
     * Anonymous guest of a public entry. {@code clientAddress} must come from the server-observed
     * request; only its digest is kept, and the principal never carries a user id.
     */
    public AiExecutionPrincipal forGuest(String clientAddress, Set<String> capabilities) {
        return AiExecutionPrincipal.forGuest(clientAddress, capabilities);
    }
}
