package com.nexus.query.config;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

/**
 * Interceptor that adds deprecation headers to v1 API endpoints.
 * Implements RFC 8594 Deprecation HTTP Header and Sunset header.
 */
@Component
public class DeprecationInterceptor implements HandlerInterceptor {

    private static final String SUNSET_DATE = "Sat, 01 Jul 2027 00:00:00 GMT";

    @Override
    public void postHandle(
            HttpServletRequest request,
            HttpServletResponse response,
            Object handler,
            org.springframework.web.servlet.ModelAndView modelAndView) {
        
        String requestUri = request.getRequestURI();
        
        // Add deprecation headers only for v1 endpoints
        if (requestUri.startsWith("/api/v1")) {
            // RFC 8594 Deprecation header
            response.addHeader("Deprecation", "true");
            
            // Sunset header - RFC 8594
            response.addHeader("Sunset", SUNSET_DATE);
            
            // Link header pointing to successor version
            String v2Uri = requestUri.replace("/api/v1", "/api/v2");
            response.addHeader("Link", String.format("<%s>; rel=\"successor-version\"", v2Uri));
            
            // Warning header with migration message - RFC 7234
            response.addHeader("Warning", 
                "299 - \"API v1 is deprecated and will be removed on " + SUNSET_DATE + 
                ". Please migrate to v2. See documentation at https://nexus.observer/docs/migration\"");
        }
    }
}
