package com.nitishjoshi.notificationsystem.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.http.CacheControl;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.ResourceHandlerRegistry;
import org.springframework.web.servlet.config.annotation.ViewControllerRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.time.Duration;
import java.util.List;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final String origin;
    private final AdminKeyCheck adminKeyCheck;
    private final AccountCheck accountCheck;

    public WebConfig(AppSettings settings, AdminKeyCheck adminKeyCheck, AccountCheck accountCheck) {
        this.origin = settings.web().origin();
        this.adminKeyCheck = adminKeyCheck;
        this.accountCheck = accountCheck;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(adminKeyCheck).addPathPatterns("/admin/**");
        registry.addInterceptor(accountCheck).addPathPatterns("/my/**");
    }

    /** A short address, because it has to fit into a text message with everything else. */
    @Override
    public void addViewControllers(ViewControllerRegistry registry) {
        registry.addViewController("/i").setViewName("forward:/invite.html");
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
