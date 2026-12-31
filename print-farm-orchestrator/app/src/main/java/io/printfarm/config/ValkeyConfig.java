package io.printfarm.config;

import io.valkey.DefaultJedisClientConfig;
import io.valkey.HostAndPort;
import io.valkey.JedisPooled;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.EnableConfigurationProperties;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.util.StringUtils;

import java.time.Duration;
import javax.net.ssl.SSLParameters;

@Configuration(proxyBeanMethods = false)
@EnableConfigurationProperties(ValkeyConfig.Settings.class)
@ConditionalOnProperty(name = "app.cache.shared", havingValue = "true")
public class ValkeyConfig {

    @Bean(destroyMethod = "close")
    public JedisPooled valkeyClient(Settings settings) {
        var options = DefaultJedisClientConfig.builder()
                .timeoutMillis(Math.toIntExact(settings.timeout().toMillis()))
                .ssl(settings.ssl());
        if (settings.ssl()) {
            var tls = new SSLParameters();
            tls.setEndpointIdentificationAlgorithm("HTTPS");
            options.sslParameters(tls);
        }
        if (StringUtils.hasText(settings.username())) {
            options.user(settings.username());
        }
        if (StringUtils.hasText(settings.password())) {
            options.password(settings.password());
        }
        return new JedisPooled(new HostAndPort(settings.host(), settings.port()), options.build());
    }

    @ConfigurationProperties("valkey")
    public record Settings(String host,
                           int port,
                           String username,
                           String password,
                           boolean ssl,
                           Duration timeout) {
    }
}
