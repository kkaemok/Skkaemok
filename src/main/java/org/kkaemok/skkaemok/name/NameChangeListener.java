package org.kkaemok.skkaemok.name;

import java.util.UUID;

/** Reports which scope a stored name change affects. A null target means "everything". */
@FunctionalInterface
public interface NameChangeListener {
    NameChangeListener NONE = (target, viewer) -> {};

    void changed(UUID target, UUID viewer);

    static NameChangeListener of(Runnable listener) {
        return listener == null ? NONE : (target, viewer) -> listener.run();
    }
}
