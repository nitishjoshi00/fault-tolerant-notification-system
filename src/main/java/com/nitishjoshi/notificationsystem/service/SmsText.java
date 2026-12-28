package com.nitishjoshi.notificationsystem.service;

/**
 * Keeps every SMS inside one text. Phone companies cut a longer one into several and bill each part, so
 * without this rule one message could cost as much as fifteen and the monthly cap would not hold.
 *
 * One text is 160 characters of the plain phone alphabet. A single emoji, or a letter from outside that
 * alphabet, switches the whole text to a bigger encoding with room for only 70.
 */
final class SmsText {

    private static final String PLAIN = "@£$¥èéùìòÇ\nØø\rÅåΔ_ΦΓΛΩΠΨΣΘΞÆæßÉ !\"#¤%&'()*+,-./0123456789:;<=>?"
            + "¡ABCDEFGHIJKLMNOPQRSTUVWXYZÄÖÑÜ§¿abcdefghijklmnopqrstuvwxyzäöñüà";
    /** These are in the plain alphabet too, but take the room of two. */
    private static final String PLAIN_BUT_DOUBLE = "^{}\\[~]|€";

    private SmsText() {
    }

    /** Returns what is wrong, or null if it fits. */
    static String problem(String text) {
        int plainLength = 0;
        for (char c : text.toCharArray()) {
            if (PLAIN.indexOf(c) >= 0) {
                plainLength++;
            } else if (PLAIN_BUT_DOUBLE.indexOf(c) >= 0) {
                plainLength += 2;
            } else {
                return text.length() <= 70 ? null
                        : "A text with emoji or special letters has room for 70 characters, this one has " + text.length();
            }
        }
        return plainLength <= 160 ? null : "A text has room for 160 characters, this one has " + plainLength;
    }
}
