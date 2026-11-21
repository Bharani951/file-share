package com.example.fileshare.config;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final AppProperties app;

    public WebConfig(AppProperties app) {
        this.app = app;
    }

    /**
     * Allow our frontend (and only our frontend) to call /api/** from the browser.
     * DELETE sends the custom X-Delete-Code header, so the browser asks first (a "preflight"
     * OPTIONS request); Spring answers it from this configuration.
     */
    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOrigins(app.frontendOrigin())
                .allowedMethods("GET", "POST", "DELETE")
                .allowedHeaders("X-Delete-Code", "Content-Type");
    }
}