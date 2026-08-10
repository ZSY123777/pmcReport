package com.poi.mtrpart;

import com.alibaba.druid.pool.DruidDataSource;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * MTR 物料库独立连接。
 * <p>
 * 注意：不要把 MTR 连接注册成 {@link javax.sql.DataSource} Bean。
 * Spring Boot 的 {@code DataSourceAutoConfiguration} 在容器里已有任意
 * {@code DataSource} 时会跳过 {@code spring.datasource.*}（BudgetDB）自动配置，
 * 导致 MyBatis 误用 MTRDB，文件库等表会报「对象名无效」。
 */
@Configuration
public class MtrDbDataSourceConfig {

    @Autowired
    private MtrDbProperties mtrDbProperties;

    @Bean(name = "mtrDbJdbcTemplate")
    public JdbcTemplate mtrDbJdbcTemplate() {
        DruidDataSource dataSource = new DruidDataSource();
        dataSource.setDriverClassName("com.microsoft.sqlserver.jdbc.SQLServerDriver");
        dataSource.setUrl(mtrDbProperties.getUrl());
        dataSource.setUsername(mtrDbProperties.getUsername());
        dataSource.setPassword(mtrDbProperties.getPassword());
        dataSource.setInitialSize(2);
        dataSource.setMinIdle(2);
        dataSource.setMaxActive(mtrDbProperties.getMaxActive());
        dataSource.setMaxWait(60000);
        dataSource.setTestWhileIdle(true);
        dataSource.setValidationQuery("SELECT 1");
        dataSource.setName("mtrDb");
        return new JdbcTemplate(dataSource);
    }
}
