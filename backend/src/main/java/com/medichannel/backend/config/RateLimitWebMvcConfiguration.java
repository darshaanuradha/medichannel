package com.medichannel.backend.config;

import com.medichannel.backend.service.RateLimitEnforcementService;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class RateLimitWebMvcConfiguration implements WebMvcConfigurer {

    private final ObjectProvider<RateLimitEnforcementService> rateLimitServiceProvider;

    public RateLimitWebMvcConfiguration(
            ObjectProvider<RateLimitEnforcementService> rateLimitServiceProvider) {
        this.rateLimitServiceProvider = rateLimitServiceProvider;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        rateLimitServiceProvider.ifAvailable(rateLimitEnforcementService ->
                registry.addInterceptor(new StaffActivationRateLimitInterceptor(
                                rateLimitEnforcementService))
                        .addPathPatterns("/api/v1/auth/activate-staff"));
    }
}
