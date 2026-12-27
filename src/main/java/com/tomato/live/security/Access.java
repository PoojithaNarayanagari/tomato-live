package com.tomato.live.security;

import com.tomato.live.exception.ApiException;
import com.tomato.live.model.Order;
import org.springframework.http.HttpStatus;
import org.springframework.security.core.Authentication;

/** Ownership rules: who may see or change what. */
public final class Access {
    private Access() {}

    public static boolean is(Authentication auth, String role) {
        return auth.getAuthorities().stream().anyMatch(a -> a.getAuthority().equals("ROLE_" + role));
    }

    public static boolean canView(Authentication auth, Order o) {
        String id = auth.getName();
        return is(auth, "ADMIN")
                || (is(auth, "CUSTOMER") && id.equals(o.getCustomerId()))
                || (is(auth, "RESTAURANT") && id.equals(o.getRestaurantId()))
                || (is(auth, "RIDER") && id.equals(o.getRiderId()));
    }

    public static void require(boolean allowed) {
        if (!allowed) {
            throw new ApiException(HttpStatus.FORBIDDEN, "FORBIDDEN", "Not allowed for this resource");
        }
    }
}
