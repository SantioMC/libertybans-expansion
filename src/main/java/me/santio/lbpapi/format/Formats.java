package me.santio.lbpapi.format;

import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.List;

public final class Formats {
    
    private final DateTimeFormatter dateFormat;
    private final String yes;
    private final String no;
    private final String never;
    private final String permanent;
    private final String separator;
    
    public Formats(String datePattern, ZoneId zone, String yes, String no, String never,
                   String permanent, String separator) {
        this.dateFormat = DateTimeFormatter.ofPattern(datePattern).withZone(zone);
        this.yes = yes;
        this.no = no;
        this.never = never;
        this.permanent = permanent;
        this.separator = separator;
    }
    
    public String bool(boolean value) {
        return value ? yes : no;
    }
    
    public String date(Instant instant) {
        return instant == null ? never : dateFormat.format(instant);
    }
    
    public String endDate(Instant instant, boolean permanentPunishment) {
        return permanentPunishment ? permanent : this.date(instant);
    }
    
    public String join(List<String> values) {
        return values.isEmpty() ? "" : String.join(separator, values);
    }
    
    public String permanent() {
        return permanent;
    }
    
    public String never() {
        return never;
    }
    
    public String duration(Duration duration) {
        if (duration == null) return never;
        if (duration.isNegative() || duration.isZero()) return "0s";
        
        final long days = duration.toDays();
        final long hours = duration.toHoursPart();
        final long minutes = duration.toMinutesPart();
        final long seconds = duration.toSecondsPart();
        
        final StringBuilder builder = new StringBuilder();
        int parts = 0;
        
        if (days > 0) {
            builder.append(days).append('d');
            parts++;
        }
        
        if (hours > 0) {
            if (parts > 0) builder.append(' ');
            builder.append(hours).append('h');
            parts++;
        }
        
        if (minutes > 0 && parts < 2) {
            if (parts > 0) builder.append(' ');
            builder.append(minutes).append('m');
            parts++;
        }
        
        if (seconds > 0 && parts < 2) {
            if (parts > 0) builder.append(' ');
            builder.append(seconds).append('s');
        }
        
        return builder.toString();
    }
    
    public String remaining(Instant end, boolean permanentPunishment) {
        if (permanentPunishment) return permanent;
        if (end == null) return never;
        
        return this.duration(Duration.between(Instant.now(), end));
    }
}
