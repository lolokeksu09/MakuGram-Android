/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

import java.util.ArrayList;
import java.util.Arrays;

public final class MakuDialogPolicyTest {
    static void require(boolean good) {
        if (!good) throw new AssertionError();
    }
    public static void main(String[] args) throws Exception {
        MakuDialogPolicy.Access grant = new MakuDialogPolicy.Access(41, -18, 7);
        require(grant.matches(41, -18, 7, false));
        require(!grant.matches(41, -18, 7, true));
        require(!grant.matches(42, -18, 7, false));
        require(!grant.matches(41, 18, 7, false));
        require(!grant.matches(41, -18, 8, false));
        require(!MakuDialogPolicy.folderCandidate(11, 11, true, false));
        require(!MakuDialogPolicy.folderCandidate(11, 777000, true, false));
        require(!MakuDialogPolicy.folderCandidate(11, -7, true, true));
        require(!MakuDialogPolicy.folderCandidate(11, -8, false, false));
        require(MakuDialogPolicy.folderCandidate(11, -7, true, false));
        require(MakuDialogPolicy.comparePeers(0,1,1,999,"Z","A") < 0);
        require(MakuDialogPolicy.comparePeers(1,1,101,12,"Z","A") < 0);
        require(MakuDialogPolicy.comparePeers(2,2,0,0,"an","Bo") < 0);
        ArrayList<Long> peers = MakuDialogPolicy.decode("11,-22,11,0,broken,17");
        require(peers.equals(Arrays.asList(11L, -22L, 17L)));
        require(MakuDialogPolicy.encode(peers).equals("11,-22,17"));
        require(MakuDialogPolicy.columns(1, 320) == 2);
        require(MakuDialogPolicy.columns(6, 156) == 2);
        require(MakuDialogPolicy.columns(6, 600) == 6);
        require(MakuDialogPolicy.columns(8, 920) == 6);
        require(MakuDialogPolicy.move(peers, 11L, 17L));
        require(MakuDialogPolicy.encode(peers).equals("-22,17,11"));
        require(MakuDialogPolicy.move(peers, 11L, -22L));
        require(!MakuDialogPolicy.move(peers, 22L, 11L));
        require(!MakuDialogPolicy.move(peers, 11L, 11L));
        require(MakuDialogPolicy.encode(peers).equals("11,-22,17"));
        for (int i = 0; i < 64; i++) {
            require(MakuDialogPolicy.showGrid((i&1)!=0, (i&2)!=0, (i&4)!=0, (i&8)!=0, (i&16)!=0, (i&32)!=0)
                    == (i == (1|8|32)));
        }
        for (long did : new long[]{0, 7, 9, -17}) {
            require(MakuDialogPolicy.hideStoryRing(7, did, false, false) == (did == 9 || did == -17));
            require(!MakuDialogPolicy.hideStoryRing(7, did, false, true));
            require(!MakuDialogPolicy.hideStoryRing(7, did, true, false));
            require(!MakuDialogPolicy.hideStoryRing(0, did, false, false));
        }
        long[] accounts = {14, 0, 76, 80};
        require(MakuDialogPolicy.previousAccount(0, 80, accounts) == 3);
        require(MakuDialogPolicy.previousAccount(3, 14, accounts) == 0);
        require(MakuDialogPolicy.previousAccount(0, 0, accounts) == 2);
        require(MakuDialogPolicy.previousAccount(1, 0, accounts) == -1);
        require(MakuDialogPolicy.previousAccount(0, 80, new long[]{14,0,76,45}) == -1);
        for (long id : new long[]{7, -7}) {
            require(MakuDialogPolicy.canList(id, false, false, false, false));
            require(!MakuDialogPolicy.canList(id, false, true, false, false));
            require(!MakuDialogPolicy.canList(id, false, true, true, false));
            require(MakuDialogPolicy.canList(id, false, true, true, true));
            require(!MakuDialogPolicy.canList(id, true, true, true, true));
            require(!MakuDialogPolicy.canList(id, true, false, false, false));
        }
        for (long protectedId : new long[]{0, 777000, 489000, 489001}) {
            require(!MakuDialogPolicy.canList(protectedId, false, false, false, false));
        }
        String hash = MakuDialogPolicy.enroll("346203".toCharArray());
        require(hash.length() == 97 && MakuDialogPolicy.matches("346203".toCharArray(), hash));
        require(!MakuDialogPolicy.matches("346204".toCharArray(), hash));
        require(!MakuDialogPolicy.matches("346203".toCharArray(), "bad"));
        require(!MakuDialogPolicy.matches("346203".toCharArray(), hash + "1"));
        require(!hash.equals(MakuDialogPolicy.enroll("346203".toCharArray())));
    }
}
