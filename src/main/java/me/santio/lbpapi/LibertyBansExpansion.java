package me.santio.lbpapi;

import me.clip.placeholderapi.PlaceholderAPI;
import me.clip.placeholderapi.expansion.Cacheable;
import me.clip.placeholderapi.expansion.Configurable;
import me.clip.placeholderapi.expansion.PlaceholderExpansion;
import me.santio.lbpapi.bans.PlayerRecord;
import me.santio.lbpapi.bans.RecordCache;
import me.santio.lbpapi.bans.RecordLoader;
import me.santio.lbpapi.format.Formats;
import org.bukkit.Bukkit;
import org.bukkit.OfflinePlayer;
import org.jetbrains.annotations.NotNull;
import org.jspecify.annotations.Nullable;
import space.arim.libertybans.api.LibertyBans;
import space.arim.libertybans.api.LibertyBansVersion;
import space.arim.libertybans.api.PunishmentType;
import space.arim.omnibus.OmnibusProvider;

import java.time.Duration;
import java.time.ZoneId;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import java.util.logging.Level;

public final class LibertyBansExpansion extends PlaceholderExpansion implements Configurable, Cacheable {
    
    private LibertyBans libertyBans;
    private RecordCache cache;
    private Formats formats;
    private String unknown;
    private String loadingText;
    
    @Override
    public @NotNull String getIdentifier() {
        return "libertybans";
    }
    
    @Override
    public @NotNull String getAuthor() {
        return "santio";
    }
    
    @Override
    public @NotNull String getVersion() {
        return "1.0.0";
    }
    
    @Override
    public String getRequiredPlugin() {
        return "LibertyBans";
    }
    
    @Override
    public Map<String, Object> getDefaults() {
        return Map.ofEntries(
            Map.entry("cache-seconds", 15),
            Map.entry("history-limit", 250),
            Map.entry("date-format", "yyyy-MM-dd HH:mm"),
            Map.entry("timezone", "system"),
            Map.entry("separator", ", "),
            Map.entry("text.yes", "true"),
            Map.entry("text.no", "false"),
            Map.entry("text.none", "None"),
            Map.entry("text.permanent", "Permanent"),
            Map.entry("text.unknown", "Unknown"),
            Map.entry("text.loading", "...")
        );
    }
    
    @Override
    public boolean canRegister() {
        if (Bukkit.getPluginManager().getPlugin(this.getRequiredPlugin()) == null) return false;
        
        try {
            libertyBans = OmnibusProvider.getOmnibus().getRegistry()
                .getProvider(LibertyBans.class)
                .orElse(null);
        } catch (Throwable error) {
            this.getPlaceholderAPI().getLogger().log(Level.SEVERE,
                "Could not reach the LibertyBans API", error);
            return false;
        }
        
        if (libertyBans == null) {
            this.getPlaceholderAPI().getLogger().warning(
                "LibertyBans is installed but has not registered its API yet");
            return false;
        }
        
        final String zoneId = this.getString("timezone", "system");
        final ZoneId zone = zoneId.equalsIgnoreCase("system") ? ZoneId.systemDefault() : ZoneId.of(zoneId);
        
        formats = new Formats(
            this.getString("date-format", "yyyy-MM-dd HH:mm"),
            zone,
            this.getString("text.yes", "true"),
            this.getString("text.no", "false"),
            this.getString("text.none", "None"),
            this.getString("text.permanent", "Permanent"),
            this.getString("separator", ", ")
        );
        
        unknown = this.getString("text.unknown", "Unknown");
        loadingText = this.getString("text.loading", "...");
        
        final RecordLoader loader = new RecordLoader(libertyBans, this.getInt("history-limit", 250));
        cache = new RecordCache(libertyBans, loader, this.getPlaceholderAPI().getLogger(),
            Duration.ofSeconds(this.getInt("cache-seconds", 15)));
        return true;
    }
    
    @Override
    public void clear() {
        if (cache != null) cache.clear();
    }
    
    @Override
    public String onRequest(OfflinePlayer player, @NotNull String params) {
        String target = null;
        
        final int marker = params.lastIndexOf(':');
        if (marker >= 0) {
            target = params.substring(marker + 1);
            params = params.substring(0, marker);
        }
        
        if (params.equalsIgnoreCase("version")) return LibertyBansVersion.VERSION;
        
        final Optional<PlayerRecord> lookup = this.lookup(player, target);
        if (params.equalsIgnoreCase("loaded")) return formats.bool(lookup.isPresent());
        
        if (lookup.isEmpty()) return loadingText;
        return this.resolve(lookup.get(), params.toLowerCase());
    }
    
    private Optional<PlayerRecord> lookup(OfflinePlayer player, String target) {
        if (target != null && !target.isBlank()) {
            if (target.charAt(0) == '@') {
                target = this.indirect(player, target.substring(1));
                if (target == null) return Optional.empty();
            }
            
            try {
                return cache.get(UUID.fromString(target));
            } catch (IllegalArgumentException notAUuid) {
                return cache.get(target);
            }
        }
        return player == null ? Optional.empty() : cache.get(player.getUniqueId());
    }
    
    private @Nullable String indirect(OfflinePlayer player, String placeholder) {
        if (placeholder.isBlank()) return null;
        
        final String resolved = PlaceholderAPI.setPlaceholders(player, '%' + placeholder + '%');
        if (resolved.isBlank()) return null;
        
        return resolved.indexOf('%') >= 0 ? null : resolved;
    }
    
    private String resolve(PlayerRecord record, String params) {
        if (params.startsWith("track_count_")) {
            return String.valueOf(record.trackCount(params.substring("track_count_".length())));
        }
        
        if (params.startsWith("track_stage_")) {
            return String.valueOf(record.trackCount(params.substring("track_stage_".length())) + 1);
        }
        
        if (params.startsWith("history_count_")) {
            return this.typeCount(record, params.substring("history_count_".length()), false);
        }
        
        if (params.startsWith("active_count_")) {
            return this.typeCount(record, params.substring("active_count_".length()), true);
        }
        
        final PlayerRecord.Entry ban = record.activeBan();
        final PlayerRecord.Entry mute = record.activeMute();
        final PlayerRecord.Entry latest = record.latest();
        
        return switch (params) {
            case "uuid" -> record.uuid().toString();
            case "name" -> this.orUnknown(record.name());
            case "address" -> this.orUnknown(record.address());
            case "first_seen" -> formats.date(record.firstSeen());
            
            case "punished" -> formats.bool(ban != null || mute != null);
            case "banned" -> formats.bool(ban != null);
            case "muted" -> formats.bool(mute != null);
            
            case "ban_id" -> ban == null ? formats.never() : String.valueOf(ban.id());
            case "ban_reason" -> ban == null ? formats.never() : ban.reason();
            case "ban_operator" -> ban == null ? formats.never() : ban.operator();
            case "ban_track" -> ban == null ? formats.never() : this.orUnknown(ban.track());
            case "ban_start" -> ban == null ? formats.never() : formats.date(ban.start());
            case "ban_end" -> ban == null ? formats.never() : formats.endDate(ban.end(), ban.permanent());
            case "ban_remaining" -> ban == null ? formats.never() : formats.remaining(ban.end(), ban.permanent());
            case "ban_permanent" -> formats.bool(ban != null && ban.permanent());
            
            case "mute_id" -> mute == null ? formats.never() : String.valueOf(mute.id());
            case "mute_reason" -> mute == null ? formats.never() : mute.reason();
            case "mute_operator" -> mute == null ? formats.never() : mute.operator();
            case "mute_track" -> mute == null ? formats.never() : this.orUnknown(mute.track());
            case "mute_start" -> mute == null ? formats.never() : formats.date(mute.start());
            case "mute_end" -> mute == null ? formats.never() : formats.endDate(mute.end(), mute.permanent());
            case "mute_remaining" -> mute == null ? formats.never() : formats.remaining(mute.end(), mute.permanent());
            case "mute_permanent" -> formats.bool(mute != null && mute.permanent());
            
            case "latest_id" -> latest == null ? formats.never() : String.valueOf(latest.id());
            case "latest_type" -> latest == null ? formats.never() : latest.type().name();
            case "latest_reason" -> latest == null ? formats.never() : latest.reason();
            case "latest_operator" -> latest == null ? formats.never() : latest.operator();
            case "latest_track" -> latest == null ? formats.never() : this.orUnknown(latest.track());
            case "latest_date" -> latest == null ? formats.never() : formats.date(latest.start());
            
            case "total" -> String.valueOf(record.total());
            case "history_bans" -> String.valueOf(record.historyCount(PunishmentType.BAN));
            case "history_mutes" -> String.valueOf(record.historyCount(PunishmentType.MUTE));
            case "history_warns" -> String.valueOf(record.historyCount(PunishmentType.WARN));
            case "history_kicks" -> String.valueOf(record.historyCount(PunishmentType.KICK));
            case "active_bans" -> String.valueOf(record.activeCount(PunishmentType.BAN));
            case "active_mutes" -> String.valueOf(record.activeCount(PunishmentType.MUTE));
            case "active_warns" -> String.valueOf(record.activeCount(PunishmentType.WARN));
            
            case "alts_count" -> String.valueOf(record.alts().size());
            case "alts_list" -> formats.join(record.alts());
            case "alts_punished" -> String.valueOf(record.punishedAlts());
            case "has_alts" -> formats.bool(!record.alts().isEmpty());
            case "has_punished_alts" -> formats.bool(record.punishedAlts() > 0);
            
            default -> null;
        };
    }
    
    private @Nullable String typeCount(PlayerRecord record, String rawType, boolean activeOnly) {
        final PunishmentType type;
        
        try {
            type = PunishmentType.valueOf(rawType.toUpperCase());
        } catch (IllegalArgumentException unknownType) {
            return null;
        }
        
        return String.valueOf(activeOnly ? record.activeCount(type) : record.historyCount(type));
    }
    
    private String orUnknown(String value) {
        return value == null || value.isBlank() ? unknown : value;
    }
}
