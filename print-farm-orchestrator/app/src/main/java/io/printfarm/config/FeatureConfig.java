package io.printfarm.config;

import dev.openfeature.contrib.providers.flagd.FlagdOptions;
import dev.openfeature.contrib.providers.flagd.FlagdProvider;
import dev.openfeature.contrib.providers.flagd.resolver.rpc.cache.CacheType;
import dev.openfeature.sdk.FlagEvaluationDetails;
import dev.openfeature.sdk.OpenFeatureAPI;
import io.printfarm.service.ToggleSourceService;
import lombok.extern.slf4j.Slf4j;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.core.env.Environment;
import org.springframework.util.StringUtils;

import java.time.Clock;
import java.util.Optional;

@Slf4j
@Configuration(proxyBeanMethods = false)
public class FeatureConfig {

    @Bean
    public Clock clock() {
        return Clock.systemUTC();
    }

    @Bean
    @ConditionalOnProperty(name = "app.flags.remote", havingValue = "false", matchIfMissing = true)
    ToggleSourceService localFlags(Environment env) {
        return flag -> Optional.ofNullable(env.getProperty("app.flags." + flag.getKey(),
                flag.getDefaultValue().getClass()));
    }

    @Bean(destroyMethod = "shutdown")
    @ConditionalOnProperty(name = "app.flags.remote", havingValue = "true")
    OpenFeatureAPI openFeature(Environment env) {
        var provider = new FlagdProvider(FlagdOptions.builder()
                .host(env.getRequiredProperty("app.flags.host"))
                .port(env.getRequiredProperty("app.flags.port", Integer.class))
                // A provider cache hit must not refresh the TTL of our last successful remote read.
                .cacheType(CacheType.DISABLED.getValue())
                .deadline(500).build());
        var api = OpenFeatureAPI.getInstance();
        try {
            api.setProviderAndWait(provider);
        } catch (RuntimeException unavailable) {
            log.warn("flagd initialization failed, using fallback values until the provider recovers");
        }
        return api;
    }

    @Bean
    @ConditionalOnProperty(name = "app.flags.remote", havingValue = "true")
    ToggleSourceService remoteFlags(OpenFeatureAPI api) {
        var client = api.getClient("farm");
        return flag -> {
            FlagEvaluationDetails<?> result = switch (flag.getDefaultValue()) {
                case Boolean value -> client.getBooleanDetails(flag.getKey(), value);
                case Integer value -> client.getIntegerDetails(flag.getKey(), value);
                default -> throw new IllegalArgumentException("Unsupported flag type");
            };
            // Never cache an SDK fallback as a successful remote evaluation.
            if (result.getErrorCode() != null || "ERROR".equals(result.getReason())
                    || ("DEFAULT".equals(result.getReason()) && !StringUtils.hasText(result.getVariant()))) {
                return Optional.empty();
            }
            return Optional.ofNullable(result.getValue());
        };
    }
}
