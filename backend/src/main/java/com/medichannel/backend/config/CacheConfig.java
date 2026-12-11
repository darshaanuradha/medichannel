package com.medichannel.backend.config;

import java.time.Duration;
import java.util.Collection;
import java.util.List;
import java.util.Map;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import org.springframework.cache.Cache;
import org.springframework.cache.CacheManager;
import org.springframework.cache.annotation.EnableCaching;
import org.springframework.cache.support.SimpleValueWrapper;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

/**
 * In-memory TTL caching for public discovery lists (PERF-001).
 * Entries expire automatically after 60 seconds and are evicted immediately on writes.
 */
@Configuration
@EnableCaching
public class CacheConfig {

    public static final String CACHE_PUBLIC_SPECIALISATIONS = "publicSpecialisations";
    public static final String CACHE_PUBLIC_DOCTORS = "publicDoctors";
    public static final String CACHE_PUBLIC_NOTICES = "publicNotices";

    private static final Duration PUBLIC_LIST_TTL = Duration.ofSeconds(60);
    static final int MAX_ENTRIES_PER_CACHE = 500;

    @Bean
    public CacheManager cacheManager() {
        return new TtlCacheManager(
                List.of(CACHE_PUBLIC_SPECIALISATIONS, CACHE_PUBLIC_DOCTORS, CACHE_PUBLIC_NOTICES),
                PUBLIC_LIST_TTL,
                MAX_ENTRIES_PER_CACHE);
    }

    static final class TtlCacheManager implements CacheManager {

        private final Map<String, Cache> caches = new ConcurrentHashMap<>();

        TtlCacheManager(Collection<String> names, Duration ttl, int maxEntries) {
            for (String name : names) {
                caches.put(name, new TtlCache(name, ttl, maxEntries));
            }
        }

        @Override
        public Cache getCache(String name) {
            return caches.get(name);
        }

        @Override
        public Collection<String> getCacheNames() {
            return caches.keySet();
        }
    }

    static final class TtlCache implements Cache {

        private record Entry(Object value, long expiresAtNanos) {
            boolean isExpired() {
                return System.nanoTime() > expiresAtNanos;
            }
        }

        private final String name;
        private final long ttlNanos;
        private final int maxEntries;
        private final ConcurrentHashMap<Object, Entry> store = new ConcurrentHashMap<>();

        TtlCache(String name, Duration ttl, int maxEntries) {
            this.name = name;
            this.ttlNanos = ttl.toNanos();
            this.maxEntries = Math.max(1, maxEntries);
        }

        @Override
        public String getName() {
            return name;
        }

        @Override
        public Object getNativeCache() {
            return store;
        }

        @Override
        public ValueWrapper get(Object key) {
            Entry entry = store.get(key);
            if (entry == null) {
                return null;
            }
            if (entry.isExpired()) {
                store.remove(key, entry);
                return null;
            }
            return new SimpleValueWrapper(entry.value());
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T get(Object key, Class<T> type) {
            ValueWrapper wrapper = get(key);
            if (wrapper == null) {
                return null;
            }
            Object value = wrapper.get();
            if (value != null && type != null && !type.isInstance(value)) {
                throw new IllegalStateException(
                        "Cached value is not of required type [" + type.getName() + "]");
            }
            return (T) value;
        }

        @Override
        @SuppressWarnings("unchecked")
        public <T> T get(Object key, Callable<T> valueLoader) {
            ValueWrapper existing = get(key);
            if (existing != null) {
                return (T) existing.get();
            }
            try {
                T loaded = valueLoader.call();
                put(key, loaded);
                return loaded;
            } catch (Exception ex) {
                throw new ValueRetrievalException(key, valueLoader, ex);
            }
        }

        @Override
        public void put(Object key, Object value) {
            long now = System.nanoTime();
            if (store.size() >= maxEntries && !store.containsKey(key)) {
                evictExpiredAndOverflow(now);
            }
            store.put(key, new Entry(value, now + ttlNanos));
        }

        private void evictExpiredAndOverflow(long now) {
            store.entrySet().removeIf(entry -> now > entry.getValue().expiresAtNanos());
            if (store.size() < maxEntries) {
                return;
            }
            Object earliestKey = null;
            long earliestExpiry = Long.MAX_VALUE;
            for (Map.Entry<Object, Entry> entry : store.entrySet()) {
                long expiresAt = entry.getValue().expiresAtNanos();
                if (expiresAt < earliestExpiry) {
                    earliestExpiry = expiresAt;
                    earliestKey = entry.getKey();
                }
            }
            if (earliestKey != null) {
                store.remove(earliestKey);
            }
        }

        @Override
        public void evict(Object key) {
            store.remove(key);
        }

        @Override
        public void clear() {
            store.clear();
        }
    }
}
