package me.santio.lbpapi.bans;

import org.jspecify.annotations.Nullable;
import space.arim.libertybans.api.*;
import space.arim.libertybans.api.punish.Punishment;
import space.arim.libertybans.api.select.SelectionBase;
import space.arim.libertybans.api.select.SortPunishments;
import space.arim.libertybans.api.user.AltAccount;
import space.arim.libertybans.api.user.KnownAccount;

import java.time.Instant;
import java.util.*;
import java.util.concurrent.CompletableFuture;

public final class RecordLoader {
    
    private final LibertyBans libertyBans;
    private final int historyLimit;
    
    public RecordLoader(LibertyBans libertyBans, int historyLimit) {
        this.libertyBans = libertyBans;
        this.historyLimit = historyLimit;
    }
    
    public CompletableFuture<PlayerRecord> load(UUID uuid) {
        return libertyBans.getAccountSupervisor()
            .findAccountsMatching(uuid)
            .toCompletableFuture()
            .thenCompose(accounts -> this.loadWithAccounts(uuid, accounts));
    }
    
    private CompletableFuture<PlayerRecord> loadWithAccounts(UUID uuid,
                                                             List<? extends KnownAccount> accounts) {
        final KnownAccount newest = accounts.stream()
            .max(Comparator.comparing(KnownAccount::recorded))
            .orElse(null);
        
        final NetworkAddress address = newest == null ? null : newest.address();
        final String name = newest == null ? null : newest.latestUsername().orElse(null);
        final Instant firstSeen = accounts.stream()
            .map(KnownAccount::recorded)
            .min(Comparator.naturalOrder())
            .orElse(null);
        
        final CompletableFuture<Integer> total = this.selection(uuid, address, false)
            .countNumberOfPunishments().toCompletableFuture();
        final CompletableFuture<List<Punishment>> history = this.selection(uuid, address, false)
            .getAllSpecificPunishments(SortPunishments.NEWEST_FIRST).toCompletableFuture();
        final CompletableFuture<List<Punishment>> active = this.selection(uuid, address, true)
            .getAllSpecificPunishments(SortPunishments.NEWEST_FIRST).toCompletableFuture();
        final CompletableFuture<List<? extends AltAccount>> alts = this.detectAlts(uuid, address);
        
        return CompletableFuture.allOf(total, history, active, alts).thenCompose(ignored -> {
            final List<Punishment> historyList = history.join();
            final List<Punishment> activeList = active.join();
            
            final Punishment ban = firstOfType(activeList, PunishmentType.BAN);
            final Punishment mute = firstOfType(activeList, PunishmentType.MUTE);
            final Punishment latest = historyList.isEmpty() ? null : historyList.get(0);
            
            return this.describe(ban).thenCompose(banEntry ->
                this.describe(mute).thenCompose(muteEntry ->
                    this.describe(latest).thenApply(latestEntry -> this.assemble(
                        uuid, name, address, firstSeen, total.join(), historyList, activeList,
                        banEntry, muteEntry, latestEntry, alts.join()))));
        });
    }
    
    private PlayerRecord assemble(UUID uuid, String name, NetworkAddress address, Instant firstSeen,
                                  int total, List<Punishment> history, List<Punishment> active,
                                  PlayerRecord.Entry ban, PlayerRecord.Entry mute,
                                  PlayerRecord.Entry latest, List<? extends AltAccount> alts) {
        final Map<PunishmentType, Integer> historyCounts = countByType(history);
        final Map<PunishmentType, Integer> activeCounts = countByType(active);
        
        final Map<String, Integer> trackCounts = new HashMap<>();
        for (Punishment punishment : history) {
            punishment.getEscalationTrack().ifPresent(track ->
                trackCounts.merge(track.getValue().toLowerCase(), 1, Integer::sum));
        }
        
        final List<String> altNames = new ArrayList<>();
        int punishedAlts = 0;
        for (AltAccount alt : alts) {
            altNames.add(alt.latestUsername().orElseGet(() -> alt.uuid().toString()));
            if (alt.hasActivePunishment(PunishmentType.BAN)
                || alt.hasActivePunishment(PunishmentType.MUTE)) {
                punishedAlts++;
            }
        }
        
        return new PlayerRecord(uuid, name, address == null ? null : address.toString(), firstSeen,
            total, historyCounts, activeCounts, trackCounts, ban, mute, latest, altNames,
            punishedAlts, Instant.now());
    }
    
    private SelectionBase selection(UUID uuid, NetworkAddress address, boolean activeOnly) {
        if (address == null) {
            return libertyBans.getSelector().selectionBuilder()
                .victim(PlayerVictim.of(uuid))
                .selectActiveOnly(activeOnly)
                .limitToRetrieve(activeOnly ? 0 : historyLimit)
                .build();
        }
        
        return libertyBans.getSelector().selectionByApplicabilityBuilder(uuid, address)
            .selectActiveOnly(activeOnly)
            .limitToRetrieve(activeOnly ? 0 : historyLimit)
            .build();
    }
    
    private CompletableFuture<List<? extends AltAccount>> detectAlts(UUID uuid, NetworkAddress address) {
        if (address == null) return CompletableFuture.completedFuture(List.of());
        return libertyBans.getAccountSupervisor()
            .detectAlts(uuid, address)
            .punishmentTypes(PunishmentType.values())
            .build()
            .detect()
            .toCompletableFuture();
    }
    
    private CompletableFuture<PlayerRecord.Entry> describe(Punishment punishment) {
        if (punishment == null) return CompletableFuture.completedFuture(null);
        
        return this.operatorName(punishment.getOperator()).thenApply(operator -> new PlayerRecord.Entry(
            punishment.getIdentifier(),
            punishment.getType(),
            punishment.getReason(),
            operator,
            punishment.getStartDate(),
            punishment.getEndDate(),
            punishment.getEscalationTrack().map(track -> track.getValue()).orElse(null),
            punishment.isPermanent()
        ));
    }
    
    private CompletableFuture<String> operatorName(Operator operator) {
        if (!(operator instanceof PlayerOperator player)) {
            return CompletableFuture.completedFuture("Console");
        }
        
        return libertyBans.getUserResolver()
            .lookupName(player.getUUID())
            .toCompletableFuture()
            .thenApply(name -> name.orElseGet(() -> player.getUUID().toString()));
    }
    
    private static @Nullable Punishment firstOfType(List<? extends Punishment> punishments, PunishmentType type) {
        for (Punishment punishment : punishments) {
            if (punishment.getType() == type) return punishment;
        }
        
        return null;
    }
    
    private static Map<PunishmentType, Integer> countByType(List<? extends Punishment> punishments) {
        final Map<PunishmentType, Integer> counts = new EnumMap<>(PunishmentType.class);
        
        for (Punishment punishment : punishments) {
            counts.merge(punishment.getType(), 1, Integer::sum);
        }
        
        return counts;
    }
}
