/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

import java.lang.ref.WeakReference;
import java.util.Collections;
import java.util.HashSet;
import java.util.Set;

/** Never persist an authorization. Each opening is tied to exactly one screen and account. */
final class VentryVaultPolicy {
    private VentryVaultPolicy() {}

    static final class Grant<T> {
        final WeakReference<T> target;
        private final int account;
        private final long owner, peer;

        Grant(T target, int account, long owner, long peer) {
            this.target = new WeakReference<>(target);
            this.account = account;
            this.owner = owner;
            this.peer = peer;
        }

        boolean permits(T screen, int slot, long user, long did, boolean streaming) {
            return screen != null && target.get() == screen && !streaming && account == slot &&
                    user > 0 && user == owner && peer != 0 && peer == did;
        }

        void revoke() { target.clear(); }
    }

    static Set<String> combine(Set<String> legacy, Set<String> vault) {
        if (vault.isEmpty()) return legacy;
        if (legacy.isEmpty()) return vault;
        Set<String> both = new HashSet<>(legacy);
        both.addAll(vault);
        return Collections.unmodifiableSet(both);
    }

    static boolean fresh(long start, long now) {
        return start >= 0 && now >= start && now - start <= 120_000L;
    }
}
