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
                .excludePathPatterns(
                        "/health",
                        // ONLYOFFICE Document Server 是独立容器：它拉文件 / 回写保存时
                        // 带不上用户的浏览器 Cookie，改由接口内的 HMAC token 校验。
                        //
                        // 注意：必须用 * 匹配「存档 id」这一段。
                        // Spring 的 AntPathMatcher 里，** 才跨路径层级，* 只匹配一层。
                        // 实测 /onlyoffice/*/download 在部分版本上匹配不到，所以两种都写上。
                        "/onlyoffice/*/download",
                        "/onlyoffice/*/callback",
                        "/onlyoffice/**/download",
                        "/onlyoffice/**/callback",
                        "/oo-excel/*/download",
                        "/oo-excel/*/callback",
                        "/oo-excel/**/download",
                        "/oo-excel/**/callback");
    }
}
