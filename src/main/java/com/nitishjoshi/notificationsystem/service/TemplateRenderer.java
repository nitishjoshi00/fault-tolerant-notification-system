package com.nitishjoshi.notificationsystem.service;

import java.util.Map;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

/** Fills {{name}} from the request's data. A missing value is an error: nobody should get "Hi {{name}}". */
public final class TemplateRenderer {

    private static final Pattern GAP = Pattern.compile("\\{\\{\\s*(\\w+)\\s*}}");

    private TemplateRenderer() {
    }

    public static String render(String text, Map<String, String> data) {
        return text == null ? null : GAP.matcher(text).replaceAll(gap -> {
            String value = data.get(gap.group(1));
            if (value == null) {
                throw new IllegalArgumentException("The template needs a value for " + gap.group(1));
            }
            return Matcher.quoteReplacement(value);
        });
    }
}
