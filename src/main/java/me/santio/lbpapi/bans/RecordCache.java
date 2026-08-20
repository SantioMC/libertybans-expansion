package me.santio.lbpapi.bans;

import space.arim.libertybans.api.LibertyBans;

import java.time.Duration;
import java.time.Instant;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.logging.Level;
import java.util.logging.Logger;

public final class RecordCache {
    
    private final Map<UUID, PlayerRecord> records = new ConcurrentHashMap<>();
    private final Map<String, Boolean> loading = new ConcurrentHashMap<>();
    private final Map<String, UUID> names = new ConcurrentHashMap<>();
    
    private final LibertyBans libertyBans;
    private final RecordLoader loader;
    private final Logger logger;
    private final Duration ttl;
    
    public RecordCache(LibertyBans libertyBans, RecordLoader loader, Logger logger, Duration ttl) {
        this.libertyBans = libertyBans;
        this.loader = loader;
        this.logger = logger;
        this.ttl = ttl;
    }
    
    public Optional<PlayerRecord> get(UUID uuid) {
        final PlayerRecord record = records.get(uuid);
        if (record == null || this.isStale(record)) this.refresh(uuid);
        return Optional.ofNullable(record);
    }
    
    public Optional<PlayerRecord> get(String name) {
        final UUID uuid = names.get(name.toLowerCase());
        if (uuid != null) return this.get(uuid);
        this.resolve(name);
        return Optional.empty();
    }
    
    public void invalidate(UUID uuid) {
        records.remove(uuid);
    }
    
    public void clear() {
        records.clear();
        loading.clear();
        names.clear();
    }
    
    private boolean isStale(PlayerRecord record) {
        return record.fetchedAt().plus(ttl).isBefore(Instant.now());
    }
    
    private void resolve(String name) {
        final String key = name.toLowerCase();
        if (loading.putIfAbsent("name:" + key, Boolean.TRUE) != null) return;
        
        libertyBans.getUserResolver().lookupUUID(name).toCompletableFuture()
            .whenComplete((uuid, error) -> {
                loading.remove("name:" + key);
                if (error != null) {
                    logger.log(Level.WARNING, "Failed to resolve UUID for " + name, error);
                    return;
                }
                uuid.ifPresent(resolved -> {
                    names.put(key, resolved);
                    this.refresh(resolved);
                });
            });
    }
    
    private void refresh(UUID uuid) {
        if (loading.putIfAbsent(uuid.toString(), Boolean.TRUE) != null) return;
        
        loader.load(uuid).whenComplete((record, error) -> {
            loading.remove(uuid.toString());
            if (error != null) {
                logger.log(Level.WARNING, "Failed to load punishment record for " + uuid, error);
                return;
            }
            records.put(uuid, record);
            if (record.name() != null) names.put(record.name().toLowerCase(), uuid);
        });
    }
}
