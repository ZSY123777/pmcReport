package com.pva.config;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class PvaAuthWebConfig implements WebMvcConfigurer {

    @Autowired
    private PvaAuthInterceptor pvaAuthInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(pvaAuthInterceptor)
                .addPathPatterns("/**")
                .excludePathPatterns("/health");
    }
}
