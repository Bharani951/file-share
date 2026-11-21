package com.example.fileshare.config;

import java.time.Duration;
import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.unit.DataSize;

/**
 * Our own settings from application.properties (everything starting with "app.").
 * DataSize understands "100MB"; Duration understands "PT1H".
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(
        String frontendOrigin,
        DataSize maxFileSize,
        DataSize totalStorage,
        List<String> allowedExtensions,
        Duration orphanAge) {
}