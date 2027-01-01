// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

import java.util.LinkedHashMap;
import org.telegram.messenger.DialogObject;
import org.telegram.messenger.MessagesController;
import org.telegram.tlgen.TLGen_Dialog;
import org.telegram.tlgen.TLGen_Dialog_dialog;

/** Loaded ordinary dialogs only. Each caller must still check its own visibility and permissions. */
final class LoadedDialogs {
    private LoadedDialogs() {}

    static long id(TLGen_Dialog row) {
        if (!(row instanceof TLGen_Dialog_dialog)) return 0;
        // Storage can restore just id. A network row can instead have only peer.
        long remote = DialogObject.getPeerDialogId(row.peer);
        if (row.id != 0 && remote != 0 && row.id != remote) return 0;
        long did = row.id != 0 ? row.id : remote;
        return DialogObject.isChatDialog(did) || DialogObject.isUserDialog(did) ? did : 0;
    }

    static LinkedHashMap<Long, TLGen_Dialog> collect(MessagesController mc) {
        var result = new LinkedHashMap<Long, TLGen_Dialog>();
        for (int folder = 0; folder <= 1; folder++) {
            for (var row : mc.getDialogs(folder)) {
                long did = id(row);
                if (did != 0) result.putIfAbsent(did, row);
            }
        }
        // Telegram excludes News channels from both folder lists. Do not unfold other communities.
        for (var row : mc.getAllDialogs()) {
            long did = id(row);
            if (did < 0 && !result.containsKey(did) && mc.isNewsOnlyDialog(did)) result.put(did, row);
        }
        return result;
    }
}
