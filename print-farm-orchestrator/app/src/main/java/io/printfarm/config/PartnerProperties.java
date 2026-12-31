package io.printfarm.config;

import jakarta.validation.Valid;
import jakarta.validation.constraints.AssertTrue;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import lombok.Getter;
import lombok.Setter;
import org.hibernate.validator.constraints.time.DurationMin;
import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.util.StringUtils;
import org.springframework.validation.annotation.Validated;

import java.time.Duration;

@Getter
@Setter
@Validated
@ConfigurationProperties("client")
public class PartnerProperties {

    @Valid
    private Printer printer = new Printer();

    @Valid
    private PasswordEndpoint catalog = new PasswordEndpoint();

    @Valid
    private Warehouse warehouse = new Warehouse();

    @Getter
    @Setter
    public static class Endpoint {

        @NotBlank
        private String host;

        @NotNull
        @DurationMin(millis = 1)
        private Duration connectTimeout = Duration.ofSeconds(1);

        @NotNull
        @DurationMin(millis = 1)
        private Duration readTimeout = Duration.ofSeconds(2);

        @Min(1)
        private int maxConcurrentCalls = 12;

        @Valid
        private RetryPolicy retry = new RetryPolicy();

        @Valid
        private BreakerPolicy circuitBreaker = new BreakerPolicy();
    }

    @Getter
    @Setter
    public static class PasswordEndpoint extends Endpoint {

        private String login;
        private String password;

        @AssertTrue(message = "Supply both login and password or omit both")
        public boolean isCredentialPairValid() {
            return StringUtils.hasText(login) == StringUtils.hasText(password);
        }

        public boolean hasCredentials() {
            return StringUtils.hasText(login);
        }
    }

    @Getter
    @Setter
    public static class Printer extends Endpoint {

        @NotBlank
        private String apiKey;

        private String singlePrinterId;
        private boolean idempotentStart;

        @NotNull
        @DurationMin(millis = 1)
        private Duration availabilityTimeout = Duration.ofSeconds(12);
    }

    @Getter
    @Setter
    public static class Warehouse extends PasswordEndpoint {

        private boolean mtlsEnabled;
    }

    @Getter
    @Setter
    public static class RetryPolicy {

        @Min(1)
        @Max(100)
        private int maxAttempt = 3;

        @NotNull
        @DurationMin(millis = 1)
        private Duration delay = Duration.ofMillis(200);
    }

    @Getter
    @Setter
    public static class BreakerPolicy {

        @NotNull
        @DurationMin(millis = 1)
        private Duration openDuration = Duration.ofSeconds(10);
    }
}
