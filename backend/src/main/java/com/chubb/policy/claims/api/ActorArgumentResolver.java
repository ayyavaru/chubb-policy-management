package com.chubb.policy.claims.api;

import com.chubb.policy.claims.application.Actor;
import com.chubb.policy.claims.workflow.ClaimRole;
import org.springframework.core.MethodParameter;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import java.util.Arrays;
import java.util.EnumSet;
import java.util.Locale;
import java.util.Set;
import java.util.regex.Pattern;

/**
 * Resolves the caller from {@code X-User-Id} and {@code X-User-Roles} (comma separated).
 *
 * <p><b>Local / assessment only.</b> In a deployed environment this class is replaced by Spring
 * Security's OAuth2 resource server: the user id comes from the JWT {@code sub} claim and roles from
 * the groups claim, with the API gateway stripping any client-supplied X-User-* headers.
 */
@Component
public class ActorArgumentResolver implements HandlerMethodArgumentResolver {

    public static final String USER_HEADER = "X-User-Id";
    public static final String ROLES_HEADER = "X-User-Roles";
    private static final Pattern USER_ID = Pattern.compile("^[A-Za-z0-9._@-]{2,80}$");

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        return parameter.hasParameterAnnotation(CurrentActor.class) && parameter.getParameterType() == Actor.class;
    }

    @Override
    public Actor resolveArgument(MethodParameter parameter, ModelAndViewContainer mav, NativeWebRequest request,
                                 WebDataBinderFactory binderFactory) {
        String userId = request.getHeader(USER_HEADER);
        if (userId == null || !USER_ID.matcher(userId.trim()).matches()) {
            throw new MissingIdentityException("Header " + USER_HEADER + " is required (2-80 chars: letters, digits . _ @ -)");
        }
        String rawRoles = request.getHeader(ROLES_HEADER);
        Set<ClaimRole> roles = EnumSet.noneOf(ClaimRole.class);
        if (rawRoles != null && !rawRoles.isBlank()) {
            for (String r : rawRoles.split(",")) {
                String name = r.trim().toUpperCase(Locale.ROOT);
                if (name.isEmpty()) {
                    continue;
                }
                try {
                    roles.add(ClaimRole.valueOf(name));
                } catch (IllegalArgumentException e) {
                    throw new MissingIdentityException("Unknown role '" + r.trim() + "'. Valid roles: "
                            + Arrays.toString(ClaimRole.values()));
                }
            }
        }
        return new Actor(userId.trim(), roles);
    }
}
