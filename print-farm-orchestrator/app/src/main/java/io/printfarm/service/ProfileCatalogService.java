package io.printfarm.service;

import io.printfarm.exception.ApplicationException;
import io.printfarm.model.PrintProfile;
import io.printfarm.model.enums.ErrorCode;
import io.printfarm.repository.PrintProfileRepository;
import io.printfarm.repository.ScheduleRepository;
import jakarta.annotation.PreDestroy;
import org.ehcache.Cache;
import org.ehcache.CacheManager;
import org.ehcache.config.builders.CacheConfigurationBuilder;
import org.ehcache.config.builders.CacheManagerBuilder;
import org.ehcache.config.builders.ExpiryPolicyBuilder;
import org.ehcache.config.builders.ResourcePoolsBuilder;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.util.List;

import static io.printfarm.constants.FarmConstants.PROFILE_CACHE;

@Service
public class ProfileCatalogService {

    private final PrintProfileRepository profiles;
    private final ScheduleRepository schedules;
    private final CacheManager manager;
    private final Cache<Long, Catalog> cache;

    public ProfileCatalogService(PrintProfileRepository profiles, ScheduleRepository schedules) {
        this.profiles = profiles;
        this.schedules = schedules;
        manager = CacheManagerBuilder.newCacheManagerBuilder().build(true);
        cache = manager.createCache(PROFILE_CACHE, CacheConfigurationBuilder
                .newCacheConfigurationBuilder(Long.class, Catalog.class, ResourcePoolsBuilder.heap(8))
                .withExpiry(ExpiryPolicyBuilder.timeToLiveExpiration(Duration.ofMinutes(5))).build());
    }

    @Transactional(readOnly = true)
    public List<PrintProfile> list() {
        long revision = schedules.findById(1)
                .orElseThrow(() -> new ApplicationException(ErrorCode.INTERNAL_SERVER_ERROR))
                .getRevision();
        Catalog existing = cache.get(revision);
        if (existing != null) {
            return existing.entries();
        }
        var snapshot = new Catalog(List.copyOf(profiles.findAll()));
        cache.put(revision, snapshot);
        return snapshot.entries();
    }

    @PreDestroy
    void close() {
        manager.close();
    }

    private record Catalog(List<PrintProfile> entries) {
    }
}
