package com.krikbuzz.auth;

import org.springframework.security.core.Authentication;
import org.springframework.security.core.context.SecurityContextHolder;
import java.util.Map;

public class CurrentUser {

    private CurrentUser() {
    }

    public static Long getUserId() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            return null;
        }
        Object details = auth.getDetails();
        if (details instanceof Map<?, ?> map) {
            Object id = map.get("userId");
            return id != null ? Long.valueOf(id.toString()) : null;
        }
        return null;
    }

    public static Role getRole() {
        Authentication auth = SecurityContextHolder.getContext().getAuthentication();
        if (auth == null || !auth.isAuthenticated()) {
            return null;
        }
        Object details = auth.getDetails();
        if (details instanceof Map<?, ?> map) {
            Object role = map.get("role");
            return role != null ? Role.valueOf(role.toString()) : null;
        }
        return null;
    }

    public static boolean isAdmin() {
        return Role.ADMIN.equals(getRole());
    }
}
