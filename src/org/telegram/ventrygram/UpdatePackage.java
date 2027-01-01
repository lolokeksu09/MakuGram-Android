// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import java.io.*;
import java.util.Arrays;

final class UpdatePackage {
    static final long LIMIT = 512L * 1024 * 1024;
    private UpdatePackage() {}

    static long copy(InputStream input, OutputStream output, long max) throws IOException {
        if (input == null || max <= 0 || max > LIMIT) throw new IOException("Missing or invalid package");
        byte[] buffer = new byte[65536];
        long count = 0;
        for (int n; (n = input.read(buffer)) != -1;) {
            if (n == 0 || n > max - count) throw new IOException("Invalid download size");
            output.write(buffer, 0, n);
            count += n;
        }
        if (count == 0) throw new IOException("Empty file");
        return count;
    }

    @SuppressWarnings("deprecation")
    private static Signature[] signers(PackageInfo p) {
        if (Build.VERSION.SDK_INT >= 28) {
            return p.signingInfo == null ? null : p.signingInfo.getApkContentsSigners();
        }
        return p.signatures;
    }

    static long version(PackageInfo p) {
        return Build.VERSION.SDK_INT >= 28 ? p.getLongVersionCode() : p.versionCode;
    }

    @SuppressWarnings("deprecation")
    static long inspect(Context context, File apk) throws PackageManager.NameNotFoundException {
        PackageManager pm = context.getPackageManager();
        int flags = Build.VERSION.SDK_INT >= 28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
        PackageInfo old = pm.getPackageInfo(context.getPackageName(), flags);
        PackageInfo candidate = pm.getPackageArchiveInfo(apk.getAbsolutePath(), flags);
        if (candidate == null || !old.packageName.equals(candidate.packageName)) throw new SecurityException();
        Signature[] installed = signers(old);
        if (installed == null || installed.length == 0 || !Arrays.equals(installed, signers(candidate))) {
            throw new SecurityException();
        }
        return PortPolicy.newer(old.packageName, version(old), candidate.packageName, version(candidate))
                ? version(candidate) : 0;
    }
}
