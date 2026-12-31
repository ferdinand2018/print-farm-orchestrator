package io.printfarm.service;

import io.github.bucket4j.Bucket;
import io.printfarm.exception.ApplicationException;
import io.printfarm.model.enums.ErrorCode;
import io.valkey.JedisPooled;
import io.valkey.args.ExpiryOption;
import io.valkey.exceptions.JedisException;
import org.springframework.beans.factory.ObjectProvider;
import org.springframework.stereotype.Service;

import java.time.Duration;

import static io.printfarm.constants.FarmConstants.VALKEY_PLAN_LIMIT;

@Service
public class PlanRateLimitService {

    private final Bucket local = Bucket.builder()
            .addLimit(b -> b.capacity(30).refillGreedy(30, Duration.ofSeconds(1))).build();

    private final JedisPooled shared;

    public PlanRateLimitService(ObjectProvider<JedisPooled> client) {
        shared = client.getIfAvailable();
    }

    public void check() {
        try {
            if (!local.tryConsume(1) || shared != null && incrementWindow() > 60) {
                throw new ApplicationException(ErrorCode.RATE_LIMIT_EXCEEDED);
            }
        } catch (JedisException exception) {
            throw new ApplicationException(ErrorCode.SERVICE_UNAVAILABLE, exception);
        }
    }

    private long incrementWindow() {
        try (var tx = shared.multi()) {
            var count = tx.incr(VALKEY_PLAN_LIMIT);
            tx.expire(VALKEY_PLAN_LIMIT, 1, ExpiryOption.NX);
            tx.exec();
            return count.get();
        }
    }
}
