package com.nitishjoshi.notificationsystem.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Lets the front end call the API from its own address, and no other site. */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final String origin;

    public WebConfig(@Value("${app.web.origin}") String origin) {
        this.origin = origin;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/**").allowedOrigins(origin).allowedMethods("GET", "POST", "PUT");
    }
}
