package com.nexus.query.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Web MVC configuration for registering custom interceptors.
 */
@Configuration
public class WebMvcConfig implements WebMvcConfigurer {

    private final DeprecationInterceptor deprecationInterceptor;

    public WebMvcConfig(DeprecationInterceptor deprecationInterceptor) {
        this.deprecationInterceptor = deprecationInterceptor;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        // Register the deprecation interceptor for all API endpoints
        registry.addInterceptor(deprecationInterceptor)
                .addPathPatterns("/api/**");
    }
}
