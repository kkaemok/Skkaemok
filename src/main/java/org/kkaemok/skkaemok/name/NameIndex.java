package org.kkaemok.skkaemok.name;

import net.kyori.adventure.text.Component;

import java.text.Normalizer;
import java.util.*;

/** Immutable, viewer-specific identities, safe to read from packet and suggestion callbacks. */
public final class NameIndex {
    public record Identity(UUID id, String account, String preferred, Set<String> aliases, Component output, boolean visible,
                           boolean customProfile, String plainLabel) {
        public Identity(UUID id, String account, String preferred, Set<String> aliases, Component output, boolean visible) {
            this(id, account, preferred, aliases, output, visible,
                    !account.equals(preferred) || !Component.text(account).equals(output), preferred);
        }

        public Identity {
            // Keep the original spelling usable, but never insert invisible joiners, emoji
            // tags or variation selectors into a command. Both spellings must be unique.
            Set<String> inputs = new HashSet<>(aliases);
            for (String name : aliases) inputs.add(commandText(name));
            aliases = Set.copyOf(inputs);
            preferred = commandText(preferred);
        }
    }

    private static final java.util.regex.Pattern INVISIBLE = java.util.regex.Pattern.compile(
            "[\\p{Cf}\\p{Cc}\\p{Zl}\\p{Zp}\\uFE00-\\uFE0F\\x{E0100}-\\x{E01EF}]");

    public static String commandText(String value) {
        return INVISIBLE.matcher(value).replaceAll("");
    }

    /** A styled account name or ambiguous nickname can still have a synthetic client profile. */
    public boolean usesCustomProfiles() {
        return customProfiles;
    }

    private final boolean customProfiles;
    private final boolean hiddenAccounts;
    private final Map<UUID, Identity> identities;
    private final Map<String, UUID> accounts;
    private final Map<String, UUID> aliases;

    public NameIndex(Collection<Identity> values) {
        Map<UUID, Identity> identities = new LinkedHashMap<>();
        Map<String, UUID> accounts = new HashMap<>();
        Map<String, UUID> aliases = new HashMap<>();
        Set<String> ambiguous = new HashSet<>();
        boolean profiles = false;
        boolean hidden = false;
        for (Identity identity : values) {
            identities.put(identity.id(), identity);
            accounts.put(key(identity.account()), identity.id());
            if (!identity.visible()) {
                hidden = true;
                continue;
            }
            profiles |= identity.customProfile();
            for (String alias : identity.aliases()) {
                if (reserved(alias)) continue;
                String key = key(alias);
                if (ambiguous.contains(key)) continue;
                UUID previous = aliases.putIfAbsent(key, identity.id());
                if (previous != null && !previous.equals(identity.id())) { aliases.remove(key); ambiguous.add(key); }
            }
        }
        this.customProfiles = profiles;
        this.hiddenAccounts = hidden;
        this.identities = Map.copyOf(identities);
        this.accounts = Map.copyOf(accounts);
        this.aliases = Map.copyOf(aliases);
    }

    /** Built on first use; the index is immutable, so every reader may share it. */
    private volatile Map<String, String> visibleNicknames;

    /**
     * The visible players whose preferred name differs from their account name: lower-case account
     * name to preferred name. Command trees and suggestions read this on every send and keystroke.
     */
    public Map<String, String> visibleNicknames() {
        Map<String, String> result = visibleNicknames;
        if (result == null) {
            Map<String, String> built = new HashMap<>();
            for (Identity identity : identities.values()) {
                if (!identity.visible()) continue;
                String preferred = preferred(identity);
                if (!preferred.equals(identity.account()))
                    built.put(identity.account().toLowerCase(Locale.ROOT), preferred);
            }
            visibleNicknames = result = Map.copyOf(built);
        }
        return result;
    }

    public Identity identity(UUID id) { return identities.get(id); }
    public Collection<Identity> identities() { return identities.values(); }
    public UUID accountId(String account) { return accounts.get(key(account)); }

    public boolean hasHiddenAccounts() { return hiddenAccounts; }

    public boolean hiddenAccount(String account) {
        UUID id = accountId(account);
        return id != null && !identities.get(id).visible();
    }

    public Identity resolve(String input) {
        return resolve(input, true);
    }

    private Identity resolve(String input, boolean includeUuids) {
        if (input == null || reserved(input)) return null;
        // UUID.fromString needs exactly four dashes; checking first avoids an exception per name.
        if (dashes(input) == 4) {
            try {
                UUID id = UUID.fromString(input);
                return includeUuids ? identities.get(id) : null;
            }
            catch (IllegalArgumentException ignored) { }
        }
        String key = key(input);
        UUID id = accounts.get(key);
        if (id == null) id = aliases.get(key);
        return id == null ? null : identities.get(id);
    }

    public String aliasAccount(String input) {
        // UUIDs and real accounts must reach the native parser unchanged.
        Identity identity = resolve(input, false);
        return identity == null || !identity.visible() || identity.account().equalsIgnoreCase(input) ? null : identity.account();
    }

    public String preferred(Identity identity) {
        Identity resolved = resolve(identity.preferred());
        return resolved != null && resolved.id().equals(identity.id()) ? identity.preferred() : identity.account();
    }

    public static boolean reserved(String input) {
        return input == null || input.isBlank() || input.indexOf('§') >= 0 || input.startsWith("@") || input.startsWith("#") || input.equals("*");
    }
    public static String key(String name) {
        if (name == null) return "";
        // ASCII text is already in NFKC form, and most names are ASCII.
        for (int i = 0; i < name.length(); i++)
            if (name.charAt(i) >= 0x80) return Normalizer.normalize(name, Normalizer.Form.NFKC).toLowerCase(Locale.ROOT);
        return name.toLowerCase(Locale.ROOT);
    }

    private static int dashes(String text) {
        int count = 0;
        for (int i = 0; i < text.length(); i++) if (text.charAt(i) == '-') count++;
        return count;
    }
}
