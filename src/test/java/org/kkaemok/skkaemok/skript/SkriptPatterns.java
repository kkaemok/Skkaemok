package org.kkaemok.skkaemok.skript;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;
import java.util.stream.Collectors;

/**
 * A small model of Skript's pattern syntax ([optional], (a|b), %type%) for overlap tests.
 * Placeholders are filled from a fixed vocabulary; variables stand in for any type, which is
 * where real ambiguity comes from.
 */
final class SkriptPatterns {
    static final Map<String, List<String>> ATOMS = Map.of(
            "offlineplayer", List.of("player", "{_target}", "{_viewer}", "arg-1"),
            "offlineplayers", List.of("player", "all players", "{_targets::*}"),
            "player", List.of("player", "{_viewer}"),
            "players", List.of("player", "all players", "{_viewers::*}"),
            "string", List.of("\"Knight\"", "{_nick}"),
            "timespan", List.of("30 seconds", "{_time}"));

    private SkriptPatterns() {}

    /** Every concrete sentence a pattern accepts with the vocabulary above. */
    static List<String> expand(String pattern) {
        List<String> out = new ArrayList<>();
        for (String raw : expand(pattern, 0, pattern.length())) out.add(normalize(raw));
        return out.stream().distinct().toList();
    }

    static Pattern regex(String pattern) {
        return Pattern.compile("^" + toRegex(pattern, 0, pattern.length()) + "$");
    }

    static boolean matches(String pattern, String input) {
        return regex(pattern).matcher(normalize(input)).matches();
    }

    static List<Integer> matching(String[] patterns, String input) {
        List<Integer> result = new ArrayList<>();
        for (int i = 0; i < patterns.length; i++) if (matches(patterns[i], input)) result.add(i);
        return result;
    }

    private static String normalize(String text) {
        return text.trim().replaceAll("\\s+", " ");
    }

    private static List<String> expand(String p, int from, int to) {
        List<List<String>> sequence = new ArrayList<>();
        int i = from;
        StringBuilder literal = new StringBuilder();
        while (i < to) {
            char c = p.charAt(i);
            if (c == '[' || c == '(') {
                if (!literal.isEmpty()) { sequence.add(List.of(literal.toString())); literal.setLength(0); }
                int end = close(p, i);
                List<String> inner = new ArrayList<>();
                for (int[] option : options(p, i + 1, end)) inner.addAll(expand(p, option[0], option[1]));
                if (c == '[') inner.add("");
                sequence.add(inner);
                i = end + 1;
            } else if (c == '%') {
                if (!literal.isEmpty()) { sequence.add(List.of(literal.toString())); literal.setLength(0); }
                int end = p.indexOf('%', i + 1);
                sequence.add(atoms(p.substring(i + 1, end)));
                i = end + 1;
            } else {
                literal.append(c);
                i++;
            }
        }
        if (!literal.isEmpty()) sequence.add(List.of(literal.toString()));
        List<String> result = List.of("");
        for (List<String> choices : sequence) {
            List<String> next = new ArrayList<>();
            for (String prefix : result) for (String choice : choices) next.add(prefix + choice);
            result = next;
        }
        return result;
    }

    private static String toRegex(String p, int from, int to) {
        StringBuilder out = new StringBuilder();
        int i = from;
        while (i < to) {
            char c = p.charAt(i);
            if (c == '[' || c == '(') {
                int end = close(p, i);
                out.append("(?:");
                List<String> parts = new ArrayList<>();
                for (int[] option : options(p, i + 1, end)) parts.add(toRegex(p, option[0], option[1]));
                out.append(String.join("|", parts)).append(c == '[' ? ")?" : ")");
                i = end + 1;
            } else if (c == '%') {
                int end = p.indexOf('%', i + 1);
                out.append("(?:").append(atoms(p.substring(i + 1, end)).stream()
                        .map(SkriptPatterns::quote).collect(Collectors.joining("|"))).append(")");
                i = end + 1;
            } else {
                out.append(c == ' ' ? "\\s*" : Pattern.quote(String.valueOf(c)));
                i++;
            }
        }
        return out.toString();
    }

    private static String quote(String atom) {
        return java.util.Arrays.stream(atom.split(" ")).map(Pattern::quote)
                .collect(Collectors.joining("\\s+"));
    }

    private static List<String> atoms(String placeholder) {
        String type = placeholder.replaceAll("^[-~*]+", "");
        List<String> atoms = ATOMS.get(type);
        if (atoms == null) throw new IllegalArgumentException("No test atoms for %" + placeholder + "%");
        return atoms;
    }

    private static int close(String p, int open) {
        int depth = 0;
        for (int i = open; i < p.length(); i++) {
            char c = p.charAt(i);
            if (c == '[' || c == '(') depth++;
            if ((c == ']' || c == ')') && --depth == 0) return i;
        }
        throw new IllegalArgumentException("Unbalanced pattern: " + p);
    }

    private static List<int[]> options(String p, int from, int to) {
        List<int[]> result = new ArrayList<>();
        int depth = 0, start = from;
        for (int i = from; i < to; i++) {
            char c = p.charAt(i);
            if (c == '[' || c == '(') depth++;
            else if (c == ']' || c == ')') depth--;
            else if (c == '|' && depth == 0) { result.add(new int[] {start, i}); start = i + 1; }
        }
        result.add(new int[] {start, to});
        return result;
    }
}
