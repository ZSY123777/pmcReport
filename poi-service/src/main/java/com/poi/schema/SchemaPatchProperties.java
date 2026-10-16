package com.poi.schema;

import lombok.Data;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.stereotype.Component;

@Data
@Component
@ConfigurationProperties(prefix = "schema-patch")
public class SchemaPatchProperties {

    /** 启动时自动执行待补丁 */
    private boolean enabled = true;

    /** 运行期遇到缺表/缺列时再尝试执行一次 */
    private boolean onErrorRetry = true;

    /** 报错触发补丁的冷却秒数 */
    private long onErrorCooldownSeconds = 60L;
}
