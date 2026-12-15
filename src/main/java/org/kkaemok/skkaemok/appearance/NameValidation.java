package org.kkaemok.skkaemok.appearance;

import org.kkaemok.skkaemok.name.NameIndex;

import java.util.function.Function;

public final class NameValidation {
    public static final int MAX_LENGTH = 1024;

    private NameValidation() {}

    public static ChangeResult validate(
            AppearanceField field,
            String raw,
            Function<String, String> plain,
            boolean rejectReserved) {
        if (raw == null || raw.isBlank()) return ChangeResult.ok();
        if (raw.length() > MAX_LENGTH)
            return new ChangeResult(
                    ChangeResult.Status.TOO_LONG, "Names must be 1024 UTF-16 units or fewer.");
        String visible;
        try {
            visible = plain.apply(raw);
        } catch (RuntimeException ex) {
            return new ChangeResult(
                    ChangeResult.Status.INVALID_NAME, "The name could not be formatted.");
        }
        String command = NameIndex.commandText(visible);
        if (command.codePoints().noneMatch(c -> !Character.isWhitespace(c)
                        && !Character.isSpaceChar(c))
                || visible.codePoints().anyMatch(NameValidation::invalid))
            return new ChangeResult(
                    ChangeResult.Status.INVALID_NAME,
                    "Names must contain visible text and no control or invisible format"
                        + " characters.");
        if (rejectReserved && field != AppearanceField.TABLIST
                && (NameIndex.reserved(visible) || NameIndex.reserved(command)))
            return new ChangeResult(
                    ChangeResult.Status.RESERVED_ALIAS,
                    "Names starting with @ or #, and *, are reserved for native command"
                        + " arguments.");
        return ChangeResult.ok();
    }

    private static boolean invalid(int codePoint) {
        int type = Character.getType(codePoint);
        return Character.isISOControl(codePoint) || type == Character.SURROGATE
                || type == Character.LINE_SEPARATOR || type == Character.PARAGRAPH_SEPARATOR
                || (type == Character.FORMAT && !joinControl(codePoint));
    }

    private static boolean joinControl(int codePoint) {
        return codePoint == 0x200C || codePoint == 0x200D
                || (codePoint >= 0xE0020 && codePoint <= 0xE007F);
    }
}
