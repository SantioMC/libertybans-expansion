package me.santio.lbpapi.bans;

import space.arim.libertybans.api.PunishmentType;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

public record PlayerRecord(
    UUID uuid,
    String name,
    String address,
    Instant firstSeen,
    int total,
    Map<PunishmentType, Integer> historyCounts,
    Map<PunishmentType, Integer> activeCounts,
    Map<String, Integer> trackCounts,
    Entry activeBan,
    Entry activeMute,
    Entry latest,
    List<String> alts,
    int punishedAlts,
    Instant fetchedAt
) {
    
    public record Entry(
        long id,
        PunishmentType type,
        String reason,
        String operator,
        Instant start,
        Instant end,
        String track,
        boolean permanent
    ) {
    }
    
    public int historyCount(PunishmentType type) {
        return historyCounts.getOrDefault(type, 0);
    }
    
    public int activeCount(PunishmentType type) {
        return activeCounts.getOrDefault(type, 0);
    }
    
    public int trackCount(String track) {
        return trackCounts.getOrDefault(track.toLowerCase(), 0);
    }
}
