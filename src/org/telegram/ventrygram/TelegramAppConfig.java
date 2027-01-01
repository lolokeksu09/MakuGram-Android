// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

import android.content.Context;
import android.content.pm.PackageInfo;
import android.content.pm.PackageManager;
import android.content.pm.Signature;
import android.os.Build;
import android.security.keystore.KeyGenParameterSpec;
import android.security.keystore.KeyProperties;
import android.util.AtomicFile;
import java.io.File;
import java.io.FileOutputStream;
import java.io.DataInputStream;
import java.util.zip.ZipFile;
import java.util.zip.ZipEntry;
import java.nio.charset.StandardCharsets;
import java.security.KeyStore;
import java.security.MessageDigest;
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;
import javax.crypto.spec.SecretKeySpec;

/** Local overrides use Android Keystore. An offline APK can only obscure its shared app identity. */
public final class TelegramAppConfig {
    private static final String ALIAS="makugram.local.api.v1";
    private static final String PROVIDER="AndroidKeyStore";
    private TelegramAppConfig() {}

    static AtomicFile file(Context c) {
        return new AtomicFile(new File(c.getNoBackupFilesDir(),"makugram-api.v1"));
    }

    static boolean valid(String id,String hash) {
        return id!=null && id.matches("[1-9][0-9]{0,9}") && Long.parseLong(id)<=Integer.MAX_VALUE
                && !id.equals("4") && hash!=null && hash.matches("[A-Fa-f0-9]{32}")
                && !hash.equalsIgnoreCase("014b35b6184100b085b0d0572f9b5103");
    }

    private static String[] parse(byte[] value,int length) {
        String[] parts=new String(value,0,length,StandardCharsets.US_ASCII).split("\n",-1);
        if(parts.length!=2 || !valid(parts[0],parts[1]))throw new IllegalStateException();
        return parts;
    }

    @SuppressWarnings("deprecation")
    static String[] bundled(Context app) throws Exception {
        String pkg=app.getPackageName();
        int flags=Build.VERSION.SDK_INT>=28 ? PackageManager.GET_SIGNING_CERTIFICATES : PackageManager.GET_SIGNATURES;
        PackageInfo info=app.getPackageManager().getPackageInfo(pkg,flags);
        Signature[] signers=Build.VERSION.SDK_INT>=28 ? info.signingInfo.getApkContentsSigners() : info.signatures;
        if(signers==null || signers.length!=1)throw new SecurityException();
        long code=Build.VERSION.SDK_INT>=28 ? info.getLongVersionCode() : info.versionCode;
        byte[] cert=MessageDigest.getInstance("SHA-256").digest(signers[0].toByteArray());
        return bundled(app.getApplicationInfo().sourceDir,pkg,info.versionName,code,cert);
    }

    // Both the envelope and the per-build class are part of the installed, signed base APK.
    // No network endpoint, executable downloads, external paths or private signing keys.
    static String[] bundled(String source,String pkg,String version,long code,byte[] cert) throws Exception {
        byte[] data=new byte[71]; // nonce, fixed-length padded pair, GCM tag
        try(ZipFile apk=new ZipFile(source)){
            if(apk.getEntry("assets/ventry/telegram-api-v1")!=null)throw new SecurityException();
            ZipEntry entry=apk.getEntry("assets/ventry/telegram-api-v2");
            if(entry==null)return null;
            if(entry.getSize()!=data.length || cert.length!=32)throw new SecurityException();
            try(DataInputStream input=new DataInputStream(apk.getInputStream(entry))){
                input.readFully(data);
                if(input.read()!=-1)throw new SecurityException();
            }
        }
        // This class is generated only during local packaging. Standard Android multidex
        // loads it from the signed app. The bootstrap key is not a hardware secret.
        byte[] material=(byte[])Class.forName("org.telegram.ventrygram.VentryBuildMaterial")
                .getMethod("key").invoke(null);
        byte[] clear=null;
        try {
            if(material.length!=32)throw new SecurityException();
            Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
            cipher.init(Cipher.DECRYPT_MODE,new SecretKeySpec(material,"AES"),new GCMParameterSpec(128,data,0,12));
            cipher.updateAAD(("VentryGram/v2\n"+pkg+"\n"+version+"\n"+code+"\n").getBytes(StandardCharsets.UTF_8));
            cipher.updateAAD(cert);
            clear=cipher.doFinal(data,12,data.length-12);
            int length=clear.length;
            while(length>0 && clear[length-1]==0)length--;
            if(length<34 || length>43)throw new SecurityException();
            return parse(clear,length);
        } finally {
            Arrays.fill(material,(byte)0);
            if(clear!=null)Arrays.fill(clear,(byte)0);
        }
    }

    private static SecretKey key(boolean create) throws Exception {
        KeyStore store=KeyStore.getInstance(PROVIDER);
        store.load(null);
        SecretKey existing=(SecretKey)store.getKey(ALIAS,null);
        if(existing!=null)return existing;
        if(!create)throw new IllegalStateException();
        KeyGenerator kg=KeyGenerator.getInstance(KeyProperties.KEY_ALGORITHM_AES,PROVIDER);
        kg.init(new KeyGenParameterSpec.Builder(ALIAS,KeyProperties.PURPOSE_ENCRYPT|KeyProperties.PURPOSE_DECRYPT)
                .setBlockModes(KeyProperties.BLOCK_MODE_GCM)
                .setEncryptionPaddings(KeyProperties.ENCRYPTION_PADDING_NONE).build());
        return kg.generateKey();
    }

    static synchronized void save(Context c,String id,String hash) throws Exception {
        if(!valid(id,hash))throw new IllegalArgumentException();
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.ENCRYPT_MODE,key(true));
        byte[] iv=cipher.getIV();
        if(iv.length!=12)throw new IllegalStateException();
        byte[] clear=(id+"\n"+hash).getBytes(StandardCharsets.US_ASCII);
        byte[] data;
        try { data=cipher.doFinal(clear); }
        finally { Arrays.fill(clear,(byte)0); }
        AtomicFile target=file(c);
        FileOutputStream out=target.startWrite();
        try {
            out.write(iv);
            out.write(data);
            target.finishWrite(out);
        } catch(Exception failure) {
            target.failWrite(out);
            throw failure;
        }
    }

    static synchronized String[] read(Context c) throws Exception {
        AtomicFile target=file(c);
        if(!target.getBaseFile().exists() && !new File(target.getBaseFile().getPath()+".bak").exists())return null;
        byte[] data=target.readFully();
        if(data.length<62 || data.length>71)throw new IllegalStateException();
        Cipher cipher=Cipher.getInstance("AES/GCM/NoPadding");
        cipher.init(Cipher.DECRYPT_MODE,key(false),new GCMParameterSpec(128,Arrays.copyOf(data,12)));
        byte[] clear=cipher.doFinal(data,12,data.length-12);
        try { return parse(clear,clear.length); }
        finally { Arrays.fill(clear,(byte)0); }
    }
}
