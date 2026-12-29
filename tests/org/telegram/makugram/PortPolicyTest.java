// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.makugram;
public final class PortPolicyTest {
    static void check(boolean value){ if(!value)throw new AssertionError(); }
    public static void main(String[] args) {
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
