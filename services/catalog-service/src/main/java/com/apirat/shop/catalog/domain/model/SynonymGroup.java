package com.apirat.shop.catalog.domain.model;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

/** Words, or a few words together, that mean the same. All are in small letters. */
public record SynonymGroup(UUID id, List<String> words) {

    /**
     * The text itself, and the same with a word replaced by the others of its group, {@code limit} texts at most. A
     * word counts also inside a longer one, because Thai has no spaces, but not within Latin letters: "tv" is not in
     * "cctv".
     */
    public static List<String> expand(String text, List<SynonymGroup> groups, int limit) {
        List<String> texts = new ArrayList<>(List.of(text.toLowerCase(Locale.ROOT)));
        for (SynonymGroup group : groups) {
            for (String known : List.copyOf(texts)) {
                for (String other : group.replacements(known)) {
                    if (texts.size() >= limit) {
                        return texts;
                    }
                    if (!texts.contains(other)) {
                        texts.add(other);
                    }
                }
            }
        }
        return texts;
    }

    private List<String> replacements(String text) {
        for (String word : words) {
            int start = find(text, word);
            if (start >= 0) {
                String before = text.substring(0, start);
                String after = text.substring(start + word.length());
                return words.stream()
                        .filter(other -> !other.equals(word))
                        .map(other -> before + other + after)
                        .toList();
            }
        }
        return List.of();
    }

    private static int find(String text, String word) {
        int start = text.indexOf(word);
        while (start >= 0) {
            int end = start + word.length();
            if (!joined(text, start) && !joined(text, end)) {
                return start;
            }
            start = text.indexOf(word, start + 1);
        }
        return -1;
    }

    /** Whether the characters before and after this place belong to the same Latin word or number. */
    private static boolean joined(String text, int place) {
        return place > 0 && place < text.length() && isLatin(text.charAt(place - 1)) && isLatin(text.charAt(place));
    }

    private static boolean isLatin(char character) {
        return character < 0x250 && Character.isLetterOrDigit(character);
    }
}
