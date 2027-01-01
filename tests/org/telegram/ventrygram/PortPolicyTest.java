// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;
public final class PortPolicyTest {
    static void check(boolean value){ if(!value)throw new AssertionError(); }
    public static void main(String[] args) {
        java.util.ArrayList<Integer> ids = new java.util.ArrayList<>();
        check(PortPolicy.deleteBatches(null).isEmpty());
        for (int count=1;count<=1001;count++) {
            ids.add(2000-count);
            if (count != 100 && count != 101 && count != 1000 && count != 1001) continue;
            var batches = PortPolicy.deleteBatches(ids);
            if (count<=100 || count>1000) check(batches.isEmpty());
            else {
                check(batches.size()==(count+99)/100);
                java.util.ArrayList<Integer> copy = new java.util.ArrayList<>();
                for (var batch : batches) {
                    check(!batch.isEmpty() && batch.size()<=100);
                    copy.addAll(batch);
                }
                check(copy.equals(ids));
            }
        }
        ids.remove(1000);
        for (Integer bad : new Integer[]{null, -1, 0, ids.get(0)}) {
            ids.set(999,bad);
            check(PortPolicy.deleteBatches(ids).isEmpty());
        }
        check(PortPolicy.year(0).isEmpty());
        check(PortPolicy.year(49999999).equals("2013–14"));
        check(PortPolicy.year(50000000).equals("2015"));
        check(PortPolicy.year(3800000000L).equals("2026+"));
        check(PortPolicy.hours(72)==72 && PortPolicy.hours(24)==24 && PortPolicy.hours(-1)==168);
        check(!PortPolicy.muted(100,100));
        check(PortPolicy.muted(1800100,100));
        check(!PortPolicy.muted(1800101,100));
        check(!PortPolicy.trustedHost("github.com.evil.example"));
        check(!PortPolicy.trustedHost(null));
        check(PortPolicy.trustedHost("release-assets.githubusercontent.com"));
        check(PortPolicy.newer("a",1,"a",2));
        check(!PortPolicy.newer("a",1,"b",2));
        check(!PortPolicy.newer("a",3,"a",2));
        check(!PortPolicy.newer("a",1,"a",1));
        System.out.println("Port 1.2 policy PASS");
    }
}
