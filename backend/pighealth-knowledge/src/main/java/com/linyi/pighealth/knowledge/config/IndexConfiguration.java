package com.linyi.pighealth.knowledge.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@Configuration(proxyBeanMethods = false)
public class IndexConfiguration {
    @Bean(defaultCandidate = false)
    ThreadPoolTaskExecutor indexExecutor() {
        var executor = new ThreadPoolTaskExecutor();
        executor.setThreadNamePrefix("document-index-");
        executor.setCorePoolSize(1);
        executor.setMaxPoolSize(1);
        executor.setQueueCapacity(16);
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(30);
        return executor;
    }
}
