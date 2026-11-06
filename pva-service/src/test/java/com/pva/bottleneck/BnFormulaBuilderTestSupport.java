package com.pva.bottleneck;

import org.springframework.jdbc.core.JdbcTemplate;

final class BnFormulaBuilderTestSupport {

    private BnFormulaBuilderTestSupport() {
    }

    static BnExportContext stubContext() {
        BnExportBounds bounds = new BnExportBounds(100, 80, 200, 150, 60, 40);
        return BnExportContext.load(new JdbcTemplate() {
            @Override
            public <T> T queryForObject(String sql, Class<T> requiredType, Object... args) {
                return requiredType.cast(Integer.valueOf(10));
            }

            @Override
            public java.util.List<java.util.Map<String, Object>> queryForList(String sql, Object... args) {
                return java.util.List.of();
            }
        }, "tester");
    }
}
