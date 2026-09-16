package com.poi.config;

import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class FileVaultWebConfig implements WebMvcConfigurer {

    @Autowired
    private FileVaultAuthInterceptor fileVaultAuthInterceptor;

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(fileVaultAuthInterceptor)
                .addPathPatterns("/file-vault/**", "/out-th/**", "/model-prod-sales/**", "/portal/**")
                .excludePathPatterns(
                        "/file-vault/auth/login",
                        "/file-vault/auth/register",
                        "/file-vault/auth/usernames",
                        "/**/file-vault/auth/login",
                        "/**/file-vault/auth/register",
                        "/**/file-vault/auth/usernames"
                );
    }
}
