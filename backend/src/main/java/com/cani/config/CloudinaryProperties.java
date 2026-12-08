package com.cani.config;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.context.annotation.Configuration;

/**
 * Cấu hình tích hợp Cloudinary CDN cho tài sản công khai (avatar, ảnh sự kiện, FAQ).
 */
@Data
@Configuration
@ConfigurationProperties(prefix = "cani.cloudinary")
public class CloudinaryProperties {

    private boolean enabled = true;
    private String cloudName = "";
    private String apiKey = "";
    private String apiSecret = "";
    private String folderPrefix = "cani";

    public boolean isConfiguredAndEnabled() {
        return enabled
                && hasText(cloudName)
                && hasText(apiKey)
                && hasText(apiSecret);
    }

    private boolean hasText(String val) {
        return val != null && !val.isBlank();
    }
}
