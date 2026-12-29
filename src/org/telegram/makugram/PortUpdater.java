// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.makugram;

import android.app.*;
import android.content.*;
import android.content.pm.*;
import android.net.Uri;
import android.os.Build;
import android.widget.Toast;
import androidx.core.content.FileProvider;
import java.io.*;
import java.net.*;
import java.util.Arrays;
import java.util.concurrent.*;
import org.json.*;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.ui.ActionBar.BaseFragment;

public final class PortUpdater {
    private static final String API="https://api.github.com/repos/lolokeksu09/MakuGram-Android/releases/latest";
    private static final ExecutorService queue=Executors.newSingleThreadExecutor();
    private static final long LIMIT=512L*1024*1024;
    private static final java.util.concurrent.atomic.AtomicBoolean busy=new java.util.concurrent.atomic.AtomicBoolean();

    private static boolean valid(BaseFragment p,long id,Activity host) {
        return !host.isFinishing() && p.getParentActivity()==host && !p.isPaused() && id==Port120.owner(p.getCurrentAccount());
    }
    private static long transfer(String address,OutputStream output,long limit) throws IOException {
        URL url=new URL(address);
        for(int i=0;i<5;i++){
            if(!"https".equals(url.getProtocol()) || !PortPolicy.trustedHost(url.getHost()) || url.getUserInfo()!=null ||
                    (url.getPort()!=-1 && url.getPort()!=443)) throw new IOException("Unexpected release URL");
            HttpURLConnection c=(HttpURLConnection)url.openConnection();
            try{
                c.setConnectTimeout(12000);c.setReadTimeout(30000);c.setInstanceFollowRedirects(false);
                c.setRequestProperty("User-Agent","MakuGram-Android");
                int code=c.getResponseCode();
                if(code==404) return -1;
                if(code==301 || code==302 || code==307 || code==308){
                    url=new URL(url,c.getHeaderField("Location")); continue;
                }
                if(code!=200) throw new IOException("HTTP "+code);
                try(InputStream in=c.getInputStream()){
                    byte[] buf=new byte[65536]; int n;long size=0;
                    while((n=in.read(buf))!=-1) {
                        size+=n;if(size>limit)throw new IOException("Too large");
                        output.write(buf,0,n);
                    }
                    return size;
                }
            }finally{c.disconnect();}
        }
        throw new IOException("Redirect loop");
    }
    public static void check(BaseFragment p,boolean manual) {
        int a=p.getCurrentAccount(); long user=Port120.owner(a);
        Activity host=p.getParentActivity();
        if(host==null||user<=0)return;
        SharedPreferences pref=MakuSettings.prefs(host,user);
        if(!manual && (!Port120.flag(a,"autoUpdate",false)
                || System.currentTimeMillis()-pref.getLong("updateCheck",0)<86400000L))return;
        if(!busy.compareAndSet(false,true)){if(manual)notice(host,"Проверка уже идёт","Update in progress");return;}
        if(manual)notice(host,"Проверяю релизы…","Checking releases…");
        queue.execute(()->{
            try {
                ByteArrayOutputStream body=new ByteArrayOutputStream();
                long bytes=transfer(API,body,1048576);
                if(bytes<0){if(manual)notice(host,"Релизов для Android пока нет","No Android releases yet");return;}
                JSONObject rel=new JSONObject(body.toString("UTF-8"));
                JSONArray files=rel.getJSONArray("assets");
                JSONObject file=null;
                for(int i=0;i<files.length();i++){
                    JSONObject f=files.getJSONObject(i);
                    String name=f.getString("name").toLowerCase(java.util.Locale.ROOT);
                    if(!name.endsWith(".apk")||!name.contains("makugram")||f.getLong("size")>LIMIT)continue;
                    if(name.contains("x86")||name.contains("armeabi")||name.contains("arm64") && !Arrays.asList(Build.SUPPORTED_ABIS).contains("arm64-v8a"))continue;
                    file=f;break;
                }
                if(file==null){if(manual)notice(host,"Подходящего APK в релизе нет","No compatible APK in this release");return;}
                String tag=rel.getString("tag_name");
                String url=file.getString("browser_download_url");
                if(!url.startsWith("https://github.com/lolokeksu09/MakuGram-Android/releases/download/")) throw new IOException();
                long size=file.getLong("size");
                String current=host.getPackageManager().getPackageInfo(host.getPackageName(),0).versionName;
                if(tag.equals(current)||tag.equals("v"+current)||(!manual && tag.equals(pref.getString("updateSeen","")))){
                    if(manual)notice(host,"Эта версия уже установлена","Already installed");return;
                }
                AndroidUtilities.runOnUIThread(()->{
                    if(!valid(p,user,host))return;
                    pref.edit().putString("updateSeen",tag).apply();
                    p.showDialog(new AlertDialog.Builder(host).setTitle("MakuGram · "+tag)
                            .setMessage(Port120.tr("Скачать и проверить обновление? ","Download and verify the update? ")+(size/1048576)+" MB")
                            .setNegativeButton(android.R.string.cancel,null)
                            .setPositiveButton(android.R.string.ok,(d,w)->{
                                if(valid(p,user,host)&&busy.compareAndSet(false,true)){
                                    notice(host,"Загрузка APK…","Downloading APK…");
                                    queue.execute(()->download(p,user,host,url,size));
                                }
                            }).create());
                });
            }catch(Exception e){if(manual)notice(host,"Не удалось проверить релиз","Unable to check release");}
            finally{pref.edit().putLong("updateCheck",System.currentTimeMillis()).apply();busy.set(false);}
        });
    }
    @SuppressWarnings("deprecation")
    private static void download(BaseFragment p,long user,Activity host,String url,long size){
        File file=new File(host.getFilesDir(),"cache/maku-update.apk");
        try{
            file.getParentFile().mkdirs();
            try(FileOutputStream output=new FileOutputStream(file)){
                if(size<=0||transfer(url,output,size)!=size)throw new IOException();
            }
            PackageManager pm=host.getPackageManager();
            PackageInfo old=pm.getPackageInfo(host.getPackageName(),PackageManager.GET_SIGNATURES);
            PackageInfo fresh=pm.getPackageArchiveInfo(file.getPath(),PackageManager.GET_SIGNATURES);
            if(fresh==null||!PortPolicy.newer(old.packageName,version(old),fresh.packageName,version(fresh))
                    ||old.signatures==null||old.signatures.length==0||!Arrays.equals(old.signatures,fresh.signatures))throw new SecurityException();
            AndroidUtilities.runOnUIThread(()->{
                if(!valid(p,user,host))return;
                try{
                    Uri uri=FileProvider.getUriForFile(host,ApplicationLoader.getApplicationId()+".provider",file);
                    host.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri,"application/vnd.android.package-archive")
                            .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                }catch(RuntimeException e){notice(host,"Установщик Android недоступен","Android installer unavailable");}
            });
        }catch(Exception e){
            file.delete();
            notice(host,"APK не загружен или не прошёл проверку версии и подписи","Download failed or version/signature check failed");
        }finally{busy.set(false);}
    }
    private static long version(PackageInfo p){return Build.VERSION.SDK_INT>=28?p.getLongVersionCode():p.versionCode;}
    private static void notice(Context c,String ru,String en){
        AndroidUtilities.runOnUIThread(()->Toast.makeText(c,Port120.tr(ru,en),Toast.LENGTH_LONG).show());
    }
}
