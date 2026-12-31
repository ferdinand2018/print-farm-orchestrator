package io.printfarm.config;

import io.opentelemetry.context.Context;
import org.slf4j.MDC;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.task.TaskDecorator;
import org.springframework.core.task.support.ContextPropagatingTaskDecorator;
import org.springframework.scheduling.annotation.EnableAsync;
import org.springframework.scheduling.concurrent.ThreadPoolTaskExecutor;

import java.util.Map;
import java.util.concurrent.Executor;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.ThreadPoolExecutor;

import static io.printfarm.constants.FarmConstants.EXECUTOR_PARTNERS;
import static io.printfarm.constants.FarmConstants.EXECUTOR_PLANNING;
import static io.printfarm.constants.FarmConstants.EXECUTOR_TELEMETRY;

@Configuration(proxyBeanMethods = false)
@EnableAsync
public class AsyncConfig {

    @Bean
    public TaskDecorator copyMdcTaskDecorator() {
        var micrometer = new ContextPropagatingTaskDecorator();
        return task -> {
            var captured = MDC.getCopyOfContextMap();
            Runnable wrapped = Context.current().wrap(micrometer.decorate(task));
            return () -> {
                var previous = MDC.getCopyOfContextMap();
                try {
                    restore(captured);
                    wrapped.run();
                } finally {
                    restore(previous);
                }
            };
        };
    }

    @Bean(destroyMethod = "close")
    public ExecutorService ioWorkers() {
        return Executors.newThreadPerTaskExecutor(Thread.ofVirtual().name("farm-io-", 0).factory());
    }

    @Bean(name = {EXECUTOR_PARTNERS, EXECUTOR_TELEMETRY, "taskExecutor"})
    public Executor ioExecutor(ExecutorService ioWorkers, TaskDecorator decorator) {
        return task -> ioWorkers.execute(decorator.decorate(task));
    }

    @Bean(name = EXECUTOR_PLANNING)
    public ThreadPoolTaskExecutor planningExecutor(TaskDecorator decorator) {
        var pool = new ThreadPoolTaskExecutor();
        pool.setCorePoolSize(2);
        pool.setMaxPoolSize(2);
        pool.setQueueCapacity(64);
        pool.setThreadNamePrefix("farm-planner-");
        pool.setRejectedExecutionHandler(new ThreadPoolExecutor.CallerRunsPolicy());
        pool.setTaskDecorator(decorator);
        return pool;
    }

    private static void restore(Map<String, String> values) {
        if (values == null || values.isEmpty()) {
            MDC.clear();
        } else {
            MDC.setContextMap(values);
        }
    }
}
