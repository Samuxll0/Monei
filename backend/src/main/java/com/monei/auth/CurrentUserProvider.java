package com.monei.auth;

import com.monei.common.error.ApiException;
import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import org.springframework.stereotype.Component;

/**
 * Obtiene el usuario autenticado exclusivamente desde el SecurityContext (nunca de la petición).
 */
@Component
public class CurrentUserProvider {

    public AuthenticatedUser requireCurrentUser() {
        Authentication authentication = SecurityContextHolder.getContext().getAuthentication();
        if (authentication == null
                || !authentication.isAuthenticated()
                || !(authentication.getPrincipal() instanceof AuthenticatedUser authenticatedUser)) {
            throw ApiException.unauthorized();
        }
        return authenticatedUser;
    }

    public Long requireUserId() {
        return requireCurrentUser().userId();
    }
}
