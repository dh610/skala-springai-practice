package com.skala.helpdesk.config;

import static org.assertj.core.api.Assertions.assertThat;

import org.junit.jupiter.api.Test;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.boot.test.context.runner.ApplicationContextRunner;
import org.springframework.context.annotation.Configuration;

class HelpDeskPropertiesTest {

    private final ApplicationContextRunner contextRunner = new ApplicationContextRunner()
            .withUserConfiguration(PropertiesConfiguration.class)
            .withPropertyValues(
                    "helpdesk.rag.top-k=5",
                    "helpdesk.rag.threshold=0.35",
                    "helpdesk.memory.max-messages=20",
                    "helpdesk.tool.max-calls=5",
                    "helpdesk.input.max-chars=4000",
                    "helpdesk.cache.enabled=true",
                    "helpdesk.cache.threshold=0.92",
                    "helpdesk.cache.max-entries=200");

    @Test
    void bindsAllHelpDeskSettings() {
        contextRunner.run(context -> {
            HelpDeskProperties properties = context.getBean(HelpDeskProperties.class);

            assertThat(properties.rag().topK()).isEqualTo(5);
            assertThat(properties.rag().threshold()).isEqualTo(0.35);
            assertThat(properties.memory().maxMessages()).isEqualTo(20);
            assertThat(properties.tool().maxCalls()).isEqualTo(5);
            assertThat(properties.input().maxChars()).isEqualTo(4000);
            assertThat(properties.cache().enabled()).isTrue();
            assertThat(properties.cache().threshold()).isEqualTo(0.92);
            assertThat(properties.cache().maxEntries()).isEqualTo(200);
        });
    }

    @Configuration(proxyBeanMethods = false)
    @EnableConfigurationProperties(HelpDeskProperties.class)
    static class PropertiesConfiguration {
    }
}
