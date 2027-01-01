/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

import java.util.ArrayList;
import java.util.Arrays;

public final class VentryDialogPolicyTest {
    static void require(boolean good) {
        if (!good) throw new AssertionError();
    }
    public static void main(String[] args) throws Exception {
        VentryDialogPolicy.Access grant = new VentryDialogPolicy.Access(41, -18, 7);
        require(grant.matches(41, -18, 7, false));
        require(!grant.matches(41, -18, 7, true));
        require(!grant.matches(42, -18, 7, false));
        require(!grant.matches(41, 18, 7, false));
        require(!grant.matches(41, -18, 8, false));
        require(!VentryDialogPolicy.folderCandidate(11, 11, true, false));
        require(!VentryDialogPolicy.folderCandidate(11, 777000, true, false));
        require(!VentryDialogPolicy.folderCandidate(11, -7, true, true));
        require(!VentryDialogPolicy.folderCandidate(11, -8, false, false));
        require(VentryDialogPolicy.folderCandidate(11, -7, true, false));
        require(VentryDialogPolicy.comparePeers(0,1,1,999,"Z","A") < 0);
        require(VentryDialogPolicy.comparePeers(1,1,101,12,"Z","A") < 0);
        require(VentryDialogPolicy.comparePeers(2,2,0,0,"an","Bo") < 0);
        ArrayList<Long> peers = VentryDialogPolicy.decode("11,-22,11,0,broken,17");
        require(peers.equals(Arrays.asList(11L, -22L, 17L)));
        require(VentryDialogPolicy.encode(peers).equals("11,-22,17"));
        require(VentryDialogPolicy.columns(1, 320) == 2);
        require(VentryDialogPolicy.columns(6, 156) == 2);
        require(VentryDialogPolicy.columns(6, 600) == 6);
        require(VentryDialogPolicy.columns(8, 920) == 6);
        require(VentryDialogPolicy.move(peers, 11L, 17L));
        require(VentryDialogPolicy.encode(peers).equals("-22,17,11"));
        require(VentryDialogPolicy.move(peers, 11L, -22L));
        require(!VentryDialogPolicy.move(peers, 22L, 11L));
        require(!VentryDialogPolicy.move(peers, 11L, 11L));
        require(VentryDialogPolicy.encode(peers).equals("11,-22,17"));
        for (int i = 0; i < 64; i++) {
            require(VentryDialogPolicy.showGrid((i&1)!=0, (i&2)!=0, (i&4)!=0, (i&8)!=0, (i&16)!=0, (i&32)!=0)
                    == (i == (1|8|32)));
        }
        for (long did : new long[]{0, 7, 9, -17}) {
            require(VentryDialogPolicy.hideStoryRing(7, did, false, false) == (did == 9 || did == -17));
            require(!VentryDialogPolicy.hideStoryRing(7, did, false, true));
            require(!VentryDialogPolicy.hideStoryRing(7, did, true, false));
            require(!VentryDialogPolicy.hideStoryRing(0, did, false, false));
        }
        long[] accounts = {14, 0, 76, 80};
        require(VentryDialogPolicy.previousAccount(0, 80, accounts) == 3);
        require(VentryDialogPolicy.previousAccount(3, 14, accounts) == 0);
        require(VentryDialogPolicy.previousAccount(0, 0, accounts) == 2);
        require(VentryDialogPolicy.previousAccount(1, 0, accounts) == -1);
        require(VentryDialogPolicy.previousAccount(0, 80, new long[]{14,0,76,45}) == -1);
        for (long id : new long[]{7, -7}) {
            require(VentryDialogPolicy.canList(id, false, false, false, false));
            require(!VentryDialogPolicy.canList(id, false, true, false, false));
            require(!VentryDialogPolicy.canList(id, false, true, true, false));
            require(VentryDialogPolicy.canList(id, false, true, true, true));
            require(!VentryDialogPolicy.canList(id, true, true, true, true));
            require(!VentryDialogPolicy.canList(id, true, false, false, false));
        }
        for (long protectedId : new long[]{0, 777000, 489000, 489001}) {
            require(!VentryDialogPolicy.canList(protectedId, false, false, false, false));
        }
        String hash = VentryDialogPolicy.enroll("346203".toCharArray());
        require(hash.length() == 97 && VentryDialogPolicy.matches("346203".toCharArray(), hash));
        require(!VentryDialogPolicy.matches("346204".toCharArray(), hash));
        require(!VentryDialogPolicy.matches("346203".toCharArray(), "bad"));
        require(!VentryDialogPolicy.matches("346203".toCharArray(), hash + "1"));
        require(!hash.equals(VentryDialogPolicy.enroll("346203".toCharArray())));
    }
}
