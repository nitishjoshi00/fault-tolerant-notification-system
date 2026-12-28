package com.nitishjoshi.notificationsystem.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final String origin;
    private final AdminKeyCheck adminKeyCheck;

    public WebConfig(@Value("${app.web.origin}") String origin, AdminKeyCheck adminKeyCheck) {
        this.origin = origin;
        this.adminKeyCheck = adminKeyCheck;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(adminKeyCheck).addPathPatterns("/admin/**");
    }

    /** The app serves its own page, so other sites are only let in when an address is configured. */
    @Override
    public void addCorsMappings(CorsRegistry registry) {
        if (!origin.isBlank()) {
            registry.addMapping("/**").allowedOrigins(origin).allowedMethods("GET", "POST", "PUT");
        }
    }
}
