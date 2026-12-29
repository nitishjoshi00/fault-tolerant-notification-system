package com.nitishjoshi.notificationsystem.service;

import com.nitishjoshi.notificationsystem.model.Account;
import com.nitishjoshi.notificationsystem.model.NotificationChannel;
import com.nitishjoshi.notificationsystem.provider.DraftWriter;
import com.nitishjoshi.notificationsystem.provider.SimulatedDraftWriter;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.Set;
import java.util.regex.MatchResult;
import java.util.regex.Pattern;
import java.util.stream.Collectors;
import java.util.stream.Stream;

/** The AI may write, but it is not believed: every time, date, number and link that the person didn't type is marked. */
@Service
public class Drafts {

    /** @param added what stands in the text and not in the wish. The page highlights it and asks for a look. */
    public record Suggestion(NotificationChannel channel, String subject, String text, List<String> added) {
    }

    private static final Pattern FACT = Pattern.compile("(?:https?://|www\\.)[^\\s]*[^\\s.,;:!?)]"
            + "|[^\\s(]*\\d(?:[^\\s]*[^\\s.,;:!?)])?"
            + "|\\b(?:mon|tues|wednes|thurs|fri|satur|sun)day\\b"
            + "|\\b(?:january|february|march|april|june|july|august|september|october|november|december)\\b"
            + "|\\b(?:today|tomorrow|tonight|noon|midnight)\\b", Pattern.CASE_INSENSITIVE);

    private final DraftWriter rules = new SimulatedDraftWriter();
    private final DraftWriter writer;
    private final UsageLimits limits;

    /** Spring finds no DraftWriter unless a real one is switched on. */
    public Drafts(Optional<DraftWriter> real, UsageLimits limits) {
        this.writer = real.orElse(rules);
        this.limits = limits;
    }

    /** A demo account always gets the plain rules, because anybody can open one and each real draft costs money. */
    public Suggestion suggest(Account account, String wish) {
        limits.checkDraft(account.getId());
        DraftWriter.Draft draft = (account.isDemo() ? rules : writer).write(wish);
        return new Suggestion(draft.channel(), draft.subject(), draft.text(), added(wish, draft.text()));
    }

    static List<String> added(String wish, String text) {
        Set<String> said = facts(wish).map(fact -> fact.toLowerCase(Locale.ROOT)).collect(Collectors.toSet());
        return facts(text).filter(fact -> !said.contains(fact.toLowerCase(Locale.ROOT))).distinct().toList();
    }

    private static Stream<String> facts(String text) {
        return FACT.matcher(text).results().map(MatchResult::group);
    }
}
