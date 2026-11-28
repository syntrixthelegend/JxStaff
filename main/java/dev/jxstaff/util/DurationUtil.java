package dev.jxstaff.util;

import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

public final class DurationUtil {

    private static final Pattern TOKEN = Pattern.compile("(\\d+)([smhdwy])", Pattern.CASE_INSENSITIVE);

    private DurationUtil() {}

    /**
     * Parses durations like "30m", "1h30m", "7d", "2w", "1y".
     * Returns -1 if input is not a valid duration.
     */
    public static long parseMillis(String input) {
        if (input == null || input.isBlank()) return -1L;
        String clean = input.trim().toLowerCase(Locale.ROOT);
        if (clean.equals("perm") || clean.equals("permanent")) return 0L;

        Matcher m = TOKEN.matcher(clean);
        long total = 0L;
        int matchedLen = 0;
        while (m.find()) {
            matchedLen += m.group().length();
            long val = Long.parseLong(m.group(1));
            char unit = m.group(2).charAt(0);
            long mult = switch (unit) {
                case 's' -> 1_000L;
                case 'm' -> 60_000L;
                case 'h' -> 3_600_000L;
                case 'd' -> 86_400_000L;
                case 'w' -> 604_800_000L;
                case 'y' -> 31_536_000_000L;
                default -> 0L;
            };
            total += val * mult;
        }
        return (matchedLen == clean.length() && total > 0) ? total : -1L;
    }

    public static String formatRemaining(long millisRemaining, String permLabel) {
        if (millisRemaining <= 0) return permLabel;
        long sec = millisRemaining / 1000L;
        long days = sec / 86400L;
        long hours = (sec % 86400L) / 3600L;
        long mins = (sec % 3600L) / 60L;
        long s = sec % 60L;

        StringBuilder sb = new StringBuilder();
        if (days > 0) sb.append(days).append("d ");
        if (hours > 0) sb.append(hours).append("h ");
        if (mins > 0) sb.append(mins).append("m ");
        if (s > 0 || sb.isEmpty()) sb.append(s).append("s");
        return sb.toString().trim();
    }
}
