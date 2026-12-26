package com.krikbuzz;

import com.krikbuzz.common.config.AppProperties.LlmProperties;
import java.util.concurrent.Executor;
import java.util.concurrent.ThreadPoolExecutor;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.context.annotation.Bean;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.annotation.EnableScheduling;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

@SpringBootApplication
@ConfigurationPropertiesScan
@EnableScheduling
@EnableAsync
public class KrikbuzzApplication {

    public static void main(String[] args) {
        SpringApplication.run(KrikbuzzApplication.class, args);
    }

    @Bean("commentaryExecutor")
    public Executor commentaryExecutor(LlmProperties llmProperties) {
        LlmProperties.ExecutorProperties exec = llmProperties.executor();
        int core = exec != null && exec.corePoolSize() > 0 ? exec.corePoolSize() : 2;
        int max = exec != null && exec.maxPoolSize() > 0 ? exec.maxPoolSize() : 4;
        int queue = exec != null && exec.queueCapacity() > 0 ? exec.queueCapacity() : 100;
        int awaitSec = exec != null && exec.awaitTerminationSeconds() > 0 ? exec.awaitTerminationSeconds() : 5;

        ThreadPoolTaskExecutor executor = new ThreadPoolTaskExecutor();
        executor.setCorePoolSize(core);
        executor.setMaxPoolSize(max);
        executor.setQueueCapacity(queue);
        executor.setThreadNamePrefix("commentary-");
        executor.setDaemon(true);
        executor.setWaitForTasksToCompleteOnShutdown(true);
        executor.setAwaitTerminationSeconds(awaitSec);
        executor.setRejectedExecutionHandler(new ThreadPoolExecutor.DiscardOldestPolicy());
        executor.initialize();
        return executor;
    }
}
