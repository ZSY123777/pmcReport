package com.poi.config;

import com.fasterxml.jackson.core.JsonGenerator;
import com.fasterxml.jackson.databind.JsonSerializer;
import com.fasterxml.jackson.databind.SerializerProvider;
import org.springframework.boot.autoconfigure.jackson.Jackson2ObjectMapperBuilderCustomizer;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import java.io.IOException;
import java.math.BigDecimal;

/**
 * Jackson配置类
 * 确保BigDecimal序列化为字符串格式，保证财务计算的精确性
 */
@Configuration
public class JacksonConfig {
    
    /**
     * 配置Jackson，将BigDecimal序列化为字符串
     * 避免科学计数法和精度丢失问题
     */
    @Bean
    public Jackson2ObjectMapperBuilderCustomizer jacksonBigDecimalCustomizer() {
        return builder -> {
            builder.serializerByType(BigDecimal.class, new JsonSerializer<BigDecimal>() {
                @Override
                public void serialize(BigDecimal value, JsonGenerator gen, SerializerProvider serializers) throws IOException {
                    // 使用 toPlainString() 确保不使用科学计数法
                    // 保持原始精度，不进行格式化
                    gen.writeString(value.toPlainString());
                }
            });
        };
    }
}

