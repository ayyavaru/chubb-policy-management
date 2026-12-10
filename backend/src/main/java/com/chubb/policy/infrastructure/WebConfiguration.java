package com.chubb.policy.infrastructure;

import com.chubb.policy.claims.api.ActorArgumentResolver;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.data.web.config.EnableSpringDataWebSupport;
import org.springframework.data.web.config.EnableSpringDataWebSupport.PageSerializationMode;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

@Configuration
@EnableSpringDataWebSupport(pageSerializationMode = PageSerializationMode.VIA_DTO)
public class WebConfiguration implements WebMvcConfigurer {

    private final ActorArgumentResolver actorArgumentResolver;
    private final String[] allowedOrigins;

    public WebConfiguration(ActorArgumentResolver actorArgumentResolver,
                            @Value("${app.cors.allowed-origins:http://localhost:4200}") String[] allowedOrigins) {
        this.actorArgumentResolver = actorArgumentResolver;
        this.allowedOrigins = allowedOrigins;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOrigins(allowedOrigins)
                .allowedMethods("GET", "POST", "PATCH", "OPTIONS")
                .allowedHeaders("Content-Type", "Idempotency-Key", ActorArgumentResolver.USER_HEADER,
                        ActorArgumentResolver.ROLES_HEADER)
                .exposedHeaders("Location");
    }

    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(actorArgumentResolver);
    }
}
