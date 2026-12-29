// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.makugram;

public final class PortPolicy {
    private PortPolicy() {}
    public static String year(long id) {
        if (id <= 0) return "";
        long[] limits = {50,150,300,500,800,1100,1500,2000,2400,2800,3300,3800};
        String[] years = {"2013–14","2015","2016","2017","2018","2019","2020","2021","2022","2023","2024","2025"};
        for (int i=0;i<limits.length;i++) if (id < limits[i]*1000000L) return years[i];
        // IDs above the original estimator's range cannot reliably distinguish years.
        return "2026+";
    }
    public static int hours(int value) { return value==24 || value==72 ? value : 168; }
    public static boolean muted(long until,long now) { return until>now && until-now<=1800000L; }
    public static boolean trustedHost(String host) {
        return "github.com".equals(host) || "api.github.com".equals(host)
            || "release-assets.githubusercontent.com".equals(host) || "objects.githubusercontent.com".equals(host);
    }
    public static boolean newer(String installed,long code,String candidate,long update) {
        return installed!=null && installed.equals(candidate) && update>code && code>0;
    }
}
