/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

import android.view.View;

/** Reset recycled reaction rows before resolving a peer, including missing peers. */
public final class StreamerIdentity {
    private StreamerIdentity() {}

    public static void bind(View row, View avatar, View preview, boolean masked, boolean resolved) {
        row.setContentDescription(null);
        row.setVisibility(resolved ? View.VISIBLE : View.INVISIBLE);
        int visibility = masked || !resolved ? View.INVISIBLE : View.VISIBLE;
        avatar.setVisibility(visibility);
        if (preview != null) preview.setVisibility(visibility);
    }

    public static String label(boolean masked, String name, String placeholder) {
        return masked ? placeholder : name;
    }
}
