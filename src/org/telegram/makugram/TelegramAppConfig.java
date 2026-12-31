// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.makugram;

import android.content.Context;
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
import java.util.Arrays;
import javax.crypto.Cipher;
import javax.crypto.KeyGenerator;
import javax.crypto.SecretKey;
import javax.crypto.spec.GCMParameterSpec;

/** Local developer configuration for a sample build. No phone number, password or login code. */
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

    private static String[] parse(byte[] value) {
        String[] parts=new String(value,StandardCharsets.US_ASCII).split("\n",-1);
        if(parts.length!=2 || !valid(parts[0],parts[1]))throw new IllegalStateException();
        return parts;
    }

    // Read only from the installed base APK. No external files, intent data or backups.
    static String[] bundled(String source) throws Exception {
        try(ZipFile apk=new ZipFile(source)){
            ZipEntry entry=apk.getEntry("assets/ventry/telegram-api-v1");
            if(entry==null)return null;
            if(entry.getSize()<34 || entry.getSize()>43)throw new IllegalStateException();
            byte[] data=new byte[(int)entry.getSize()];
            try(DataInputStream input=new DataInputStream(apk.getInputStream(entry))){
                input.readFully(data);
                if(input.read()!=-1)throw new IllegalStateException();
            }
            return parse(data);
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
        byte[] data=cipher.doFinal((id+"\n"+hash).getBytes(StandardCharsets.US_ASCII));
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
        return parse(cipher.doFinal(data,12,data.length-12));
    }
}
