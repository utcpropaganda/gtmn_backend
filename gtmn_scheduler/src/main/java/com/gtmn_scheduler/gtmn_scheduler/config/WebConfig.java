package com.gtmn_scheduler.gtmn_scheduler.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {
    private final String apiKey;

    public WebConfig(@Value("${gtmn.api-key:}") String apiKey) {
        if (apiKey == null || apiKey.isBlank())
            throw new IllegalStateException(
                    "No API key configured. Set the GTMN_API_KEY environment variable (the bot must use the same value).");
        this.apiKey = apiKey;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(new ApiKeyInterceptor(apiKey))
                .addPathPatterns("/api/**")
                .excludePathPatterns("/api/healthcheck");
    }
}
