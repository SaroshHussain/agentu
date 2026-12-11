package com.agentu.auth;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Applies bearer authentication to the API by default.
 *
 * <p>Only the two sign-in paths and the health check are public. Every new feature endpoint is
 * therefore protected unless somebody deliberately adds an exclusion, which is the safer default.</p>
 */
@Configuration
class WebConfig implements WebMvcConfigurer {

    private final SessionAuthInterceptor sessionAuthInterceptor;

    WebConfig(SessionAuthInterceptor sessionAuthInterceptor) {
        this.sessionAuthInterceptor = sessionAuthInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(sessionAuthInterceptor)
                .addPathPatterns("/api/**")
                .excludePathPatterns("/api/auth/google", "/api/auth/exchange", "/api/health");
    }
}
