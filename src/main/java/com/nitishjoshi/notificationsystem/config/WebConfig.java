package com.nitishjoshi.notificationsystem.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.time.Duration;
import java.util.List;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final String origin;
    private final AdminKeyCheck adminKeyCheck;

    public WebConfig(AppSettings settings, AdminKeyCheck adminKeyCheck) {
        this.origin = settings.web().origin();
        this.adminKeyCheck = adminKeyCheck;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(adminKeyCheck).addPathPatterns("/admin/**");
    }

    /** The pictures are most of the page's weight, so a browser may keep them for a week. */
    @Override
    public void addResourceHandlers(ResourceHandlerRegistry registry) {
        for (String folder : List.of("img", "fonts")) {
            registry.addResourceHandler("/" + folder + "/**")
                    .addResourceLocations("classpath:/static/" + folder + "/")
                    .setCacheControl(CacheControl.maxAge(Duration.ofDays(7)).cachePublic());
        }
    }

    /** The app serves its own page, so other sites are only let in when an address is configured. */
    @Override
    public void addCorsMappings(CorsRegistry registry) {
        if (!origin.isBlank()) {
            registry.addMapping("/**").allowedOrigins(origin).allowedMethods("GET", "POST", "PUT");
        }
    }
}
