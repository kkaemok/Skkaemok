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
        // Serialize the snapshot read with changed(): a first packet racing a join
        // must not overwrite the notification with a stale vanilla tree.
        return sent.compute(viewer, (id, previous) -> Needs.of(names.apply(id)));
    }

    /** What the viewer's current tree was built for, or null before one was sent. */
    public Needs sent(UUID viewer) {
        return sent.get(viewer);
    }

    /** The viewers among {@code viewers} whose tree must be sent again; they are recorded as sent. */
    public List<UUID> changed(Collection<UUID> viewers) {
        List<UUID> result = new ArrayList<>();
        for (UUID viewer : viewers) {
            sent.computeIfPresent(viewer, (id, previous) -> {
                Needs now = Needs.of(names.apply(id));
                if (!previous.equals(now)) result.add(id);
                return now;
            });
        }
        return result;
    }

    public void forget(UUID viewer) {
        sent.remove(viewer);
    }
}
