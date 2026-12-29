package com.nitishjoshi.notificationsystem.provider;

import com.nitishjoshi.notificationsystem.model.NotificationChannel;

import java.util.regex.Pattern;

/**
 * Stands in for the AI when there is no key, and for every demo account. A few plain rules, no intelligence.
 *
 * When the wish has no time in it, this one makes one up. Real ones do that now and then, and the check that
 * marks such things (see Drafts) should be seen working.
 */
public class SimulatedDraftWriter implements DraftWriter {

    private static final Pattern ASKING = Pattern.compile("^(please )?(tell|let|remind|inform|ask) (everyone|everybody|them|the \\w+|all)( know)?( that| to)? ", Pattern.CASE_INSENSITIVE);
    private static final Pattern URGENT = Pattern.compile("\\b(now|today|tonight|urgent|cancelled|late|closed|minutes?)\\b", Pattern.CASE_INSENSITIVE);

    @Override
    public Draft write(String wish) {
        String text = ASKING.matcher(wish.trim()).replaceFirst("");
        if (text.isEmpty()) {
            text = wish.trim();
        }
        text = Character.toUpperCase(text.charAt(0)) + text.substring(1);
        if (!text.matches("(?s).*[.!?]$")) {
            text += ".";
        }
        if (!text.matches("(?s).*\\d.*")) {
            text += " Please answer by 18:00.";
        }
        NotificationChannel channel = URGENT.matcher(wish).find() ? NotificationChannel.SMS
                : wish.length() > 120 ? NotificationChannel.EMAIL : NotificationChannel.PUSH;
        return new Draft(channel, null, text);
    }
}
