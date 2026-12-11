package org.kkaemok.skkaemok.command.nickname;

import org.kkaemok.skkaemok.command.nickname.NicknameCommandTree.Needs;
import org.kkaemok.skkaemok.name.NameIndex;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Function;

/**
 * Remembers what each viewer's command tree was built for, and finds the viewers whose visible
 * nicknames now need a different tree. Only the viewers a name change touched are checked.
 */
public final class CommandTreeNeeds {
    private final Map<UUID, Needs> sent = new ConcurrentHashMap<>();
    private final Function<UUID, NameIndex> names;

    public CommandTreeNeeds(Function<UUID, NameIndex> names) {
        this.names = names;
    }

    /** Records and returns what a tree about to be sent to {@code viewer} must allow for. */
    public Needs record(UUID viewer) {
        Needs needs = Needs.of(names.apply(viewer));
        sent.put(viewer, needs);
        return needs;
    }

    /** What the viewer's current tree was built for, or null before one was sent. */
    public Needs sent(UUID viewer) {
        return sent.get(viewer);
    }

    /** The viewers among {@code viewers} whose tree must be sent again; they are recorded as sent. */
    public List<UUID> changed(Collection<UUID> viewers) {
        List<UUID> result = new ArrayList<>();
        for (UUID viewer : viewers) {
            Needs previous = sent.get(viewer);
            if (previous == null) continue;
            Needs now = Needs.of(names.apply(viewer));
            if (!previous.equals(now)) {
                sent.put(viewer, now);
                result.add(viewer);
            }
        }
        return result;
    }

    public void forget(UUID viewer) {
        sent.remove(viewer);
    }
}
