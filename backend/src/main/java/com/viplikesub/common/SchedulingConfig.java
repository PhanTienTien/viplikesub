package com.viplikesub.common;

import org.springframework.boot.autoconfigure.condition.ConditionalOnBooleanProperty;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.annotation.EnableScheduling;

/** Job nền (tải danh mục, đo số dư...). Test tắt bằng app.scheduling.enabled=false để không chạy ngầm. */
@Configuration
@EnableScheduling
@ConditionalOnBooleanProperty(name = "app.scheduling.enabled", matchIfMissing = true)
class SchedulingConfig {
}

@Configuration
@ConfigurationPropertiesScan("com.viplikesub")
class PropertiesConfig {
}
