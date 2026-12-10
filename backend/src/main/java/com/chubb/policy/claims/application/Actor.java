package com.chubb.policy.claims.application;

import com.chubb.policy.claims.workflow.ClaimRole;

import java.util.EnumSet;
import java.util.Set;
import java.util.stream.Collectors;

/** The authenticated user performing a command. */
public record Actor(String userId, Set<ClaimRole> roles) {

    public Actor {
        if (userId == null || userId.isBlank()) {
            throw new IllegalArgumentException("userId is required");
        }
        roles = roles.isEmpty() ? EnumSet.noneOf(ClaimRole.class) : EnumSet.copyOf(roles);
    }

    public boolean has(ClaimRole role) {
        return roles.contains(role);
    }

    public String rolesAsString() {
        return roles.stream().map(Enum::name).sorted().collect(Collectors.joining(","));
    }
}
