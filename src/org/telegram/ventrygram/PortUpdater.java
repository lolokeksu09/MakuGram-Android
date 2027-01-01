// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

import android.app.*;
import android.content.*;
import org.telegram.messenger.UserConfig;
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
    private static final String API="https://api.github.com/repos/lolokeksu09/VentryGram/releases/latest";
    private static final String CHANNELS=API.substring(0,API.lastIndexOf('/'))+"?per_page=20";
    private static final ExecutorService queue=Executors.newSingleThreadExecutor();
    private static final long LIMIT=UpdatePackage.LIMIT;
    private static final String APK="application/vnd.android.package-archive";
    private static final int PICK=21817;
    private static final java.util.WeakHashMap<BaseFragment,Long> pending=new java.util.WeakHashMap<>();
    private static final java.util.concurrent.atomic.AtomicBoolean busy=new java.util.concurrent.atomic.AtomicBoolean();

    private static boolean valid(BaseFragment p,long id,Activity host) {
        return id>0 && UserConfig.selectedAccount==p.getCurrentAccount() && !host.isFinishing() && p.getParentActivity()==host && !p.isPaused() && id==Port120.owner(p.getCurrentAccount());
    }
    private static long transfer(String address,OutputStream output,long limit) throws IOException {
        URL url=new URL(address);
        for(int i=0;i<5;i++){
            if(!"https".equals(url.getProtocol()) || !PortPolicy.trustedHost(url.getHost()) || url.getUserInfo()!=null ||
                    (url.getPort()!=-1 && url.getPort()!=443)) throw new IOException("Unexpected release URL");
            HttpURLConnection c=(HttpURLConnection)url.openConnection();
            try{
                c.setConnectTimeout(12000);c.setReadTimeout(30000);c.setInstanceFollowRedirects(false);
                c.setRequestProperty("User-Agent","VentryGram-Android");
                int code=c.getResponseCode();
                if(code==404) return -1;
                if(code==401 || code==403 || code==429) return -2;
                if(code==301 || code==302 || code==307 || code==308){
                    url=new URL(url,c.getHeaderField("Location")); continue;
                }
                if(code!=200) throw new IOException("HTTP "+code);
                try(InputStream in=c.getInputStream()){
                    return UpdatePackage.copy(in,output,limit);
                }
            }finally{c.disconnect();}
        }
        throw new IOException("Redirect loop");
    }
    private static boolean sameChannel(Activity host,long id,Boolean beta) {
        return beta==null || VentrySettings.prefs(host,id).getBoolean("v20Beta",false)==beta;
    }

    // Beta is inclusive: a subsequent stable release also reaches beta participants.
    // Use GitHub's prerelease flag. Accept the same strictly numeric tags and APK names in both channels.
    static JSONObject selectRelease(JSONArray choices,boolean beta,boolean arm64) {
        JSONObject best=null;
        for(int i=0;i<choices.length();i++){
            JSONObject rel=choices.optJSONObject(i);
            if(rel==null || rel.optBoolean("draft",true) || (!beta && rel.optBoolean("prerelease",true)))continue;
            String tag=rel.optString("tag_name");
            if(VentryRelease.version(tag).isEmpty() || best!=null && !VentryRelease.newer(best.optString("tag_name"),tag))continue;
            JSONArray files=rel.optJSONArray("assets");
            if(files==null)continue;
            for(int j=0;j<files.length();j++){
                JSONObject f=files.optJSONObject(j);
                if(f==null || f.optLong("size",-1)<=0 || f.optLong("size",-1)>LIMIT)continue;
                if(VentryRelease.asset(tag,f.optString("name"),f.optString("browser_download_url"),arm64)){
                    best=rel;
                    break;
                }
            }
        }
        return best;
    }

    public static void check(BaseFragment p,boolean manual) {
        int a=p.getCurrentAccount(); long user=Port120.owner(a);
        Activity host=p.getParentActivity();
        if(host==null||user<=0)return;
        if(!VentryRelease.PACKAGE.equals(host.getPackageName())){
            if(manual)notice(host,"Обновления здесь недоступны", "Updates are unavailable here");
            return;
        }
        SharedPreferences pref=VentrySettings.prefs(host,user);
        if (!manual && !Port120.flag(a,"autoUpdate",false)) return;
        final boolean beta=pref.getBoolean("v20Beta",false);
        final String checked=beta?"updateCheckBeta":"updateCheck", seen=beta?"updateSeenBeta":"updateSeen";
        if(!manual){
            try{
                long now = System.currentTimeMillis();
                long success = now - pref.getLong(checked + "Success", 0);
                long elapsed = now - pref.getLong(checked, 0);
                if (success >= 0 && success < 86400000L) return;
                if (elapsed >= 0 && elapsed < 1800000L) return;
            }catch(ClassCastException invalid){return;}
        }
        if(!busy.compareAndSet(false,true)){if(manual)notice(host,"Проверка уже идёт","Update in progress");return;}
        if(manual)notice(host,"Проверяю релизы…","Checking releases…");
        queue.execute(()->{
            try {
                cleanup(host);
                ByteArrayOutputStream body=new ByteArrayOutputStream();
                // The latest GitHub release can be source-only. Look for an installable
                // package in either channel, without exposing drafts to stable clients.
                long bytes=transfer(CHANNELS,body,1048576);
                if(bytes==-1){
                    if(manual)notice(host,"Обновление не найдено. Можно выбрать файл на устройстве.", "No update found. You can choose a file on your device.");
                    return;
                }
                if(bytes==-2){
                    if(manual)notice(host,"Попробуйте позже или выберите файл на устройстве.", "Try again later or choose a file on your device.");
                    return;
                }
                boolean arm64=Arrays.asList(Build.SUPPORTED_ABIS).contains("arm64-v8a");
                String json=body.toString("UTF-8");
                JSONObject rel=selectRelease(new JSONArray(json),beta,arm64);
                if (user!=Port120.owner(a) || a!=UserConfig.selectedAccount || !sameChannel(host,user,beta)) return;
                pref.edit().putLong(checked + "Success", System.currentTimeMillis()).apply();
                AndroidUtilities.runOnUIThread(() -> {
                    if (valid(p, user, host) && p instanceof VentrySettingsActivity settings)
                        settings.updateCheckLabel();
                });
                if(rel==null){
                    if(manual)notice(host,"Подходящих обновлений нет", "No compatible updates available");
                    return;
                }
                String tag=rel.getString("tag_name");
                String current=host.getPackageManager().getPackageInfo(host.getPackageName(),0).versionName;
                if(rel.optBoolean("draft",true) || (!beta && rel.optBoolean("prerelease",true))
                        || VentryRelease.version(tag).isEmpty() || VentryRelease.version(current).isEmpty()){
                    if(manual)notice(host,"Новых версий нет", "No new versions available");
                    return;
                }
                if(!VentryRelease.newer(current,tag)){
                    if(manual)notice(host,"Установлена актуальная версия","Your version is up to date");
                    return;
                }
                if(!manual && VentryRelease.version(tag).equals(VentryRelease.version(pref.getString(seen,""))))return;
                JSONArray files=rel.getJSONArray("assets");
                JSONObject file=null;
                for(int i=0;i<files.length();i++){
                    JSONObject f=files.optJSONObject(i);
                    if(f==null)continue;
                    long length=f.optLong("size",-1);
                    if(length>0 && length<=LIMIT && VentryRelease.asset(tag, f.optString("name"),
                            f.optString("browser_download_url"),arm64)){
                        file=f;
                        break;
                    }
                }
                if(file==null){if(manual)notice(host,"Для этого устройства обновлений нет", "No update is available for this device");return;}
                String url=file.getString("browser_download_url");
                long size=file.getLong("size");
                String notes=VentryRelease.notes(rel.isNull("body") ? "" : rel.optString("body"));
                AndroidUtilities.runOnUIThread(()->{
                    if(!valid(p,user,host) || !sameChannel(host,user,beta) || (!manual && !Port120.flag(a,"autoUpdate",false)))return;
                    String summary=Port120.tr("Скачать и проверить обновление? ","Download and verify the update? ")
                            +String.format(java.util.Locale.getDefault(),"%.1f MB",size/1048576.0);
                    String message=notes.isEmpty()?summary:Port120.tr("Что нового","What's new")
                            +"\n"+notes+"\n\n"+summary;
                    if(p.showDialog(new AlertDialog.Builder(host).setTitle("VentryGram "+VentryRelease.version(tag)+(rel.optBoolean("prerelease",false)?" · Beta":""))
                            .setMessage(message)
                            .setNegativeButton(android.R.string.cancel,null)
                            .setPositiveButton(android.R.string.ok,(d,w)->{
                                if(valid(p,user,host)&&sameChannel(host,user,beta)&&busy.compareAndSet(false,true)){
                                    notice(host,"Загружаем обновление…", "Downloading update…");
                                    queue.execute(()->prepare(p,user,host,url,size,null,tag,beta));
                                }
                            }).create())!=null)pref.edit().putString(seen,tag).apply();
                });
            }catch(Exception e){if(manual)notice(host,"Не удалось проверить обновления. Проверьте подключение.", "Could not check for updates. Check your connection.");}
            finally {
                busy.set(false);
                if (user==Port120.owner(a)) pref.edit().putLong(checked,System.currentTimeMillis()).apply();
            }
        });
    }
    public static void pick(BaseFragment p) {
        long user=Port120.owner(p.getCurrentAccount());
        Activity host=p.getParentActivity();
        if(host==null || !valid(p,user,host))return;
        pending.put(p,user);
        try {
            p.startActivityForResult(new Intent(Intent.ACTION_OPEN_DOCUMENT).setType(APK)
                    .addCategory(Intent.CATEGORY_OPENABLE).addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION),PICK);
        } catch(RuntimeException e) {
            pending.remove(p);
            notice(host,"Не удалось открыть список файлов", "Could not open the file picker");
        }
    }

    public static boolean result(BaseFragment p,int request,int code,Intent data) {
        if(request!=PICK)return false;
        Long user=pending.remove(p);
        Activity host=p.getParentActivity();
        if(user==null || code!=Activity.RESULT_OK || host==null || data==null)return true;
        Uri uri=data.getData();
        if(uri==null || !"content".equals(uri.getScheme()))return true;
        host.getWindow().getDecorView().post(()->{
            if(!valid(p,user,host))return;
            if(!busy.compareAndSet(false,true)){notice(host,"Проверка уже идёт","Update in progress");return;}
            notice(host,"Проверяем файл…", "Checking file…");
            queue.execute(()->prepare(p,user,host,null,0,uri,null,null));
        });
        return true;
    }

    private static File cleanup(Context c) throws IOException {
        File dir=new File(c.getFilesDir(),"cache/maku-updates");
        if(!dir.isDirectory()&&!dir.mkdirs())throw new IOException();
        File[] entries=dir.listFiles();
        if(entries!=null)for(File entry:entries)
            if(entry.isFile() && entry.getName().startsWith("candidate-") && entry.getName().endsWith(".apk")
                    && System.currentTimeMillis()-entry.lastModified()>86400000L)entry.delete();
        return dir;
    }

    private static void prepare(BaseFragment p,long user,Activity host,String url,long size,Uri local,String expected,Boolean beta){
        File file=null;
        try{
            file=File.createTempFile("candidate-",".apk",cleanup(host));
            try(FileOutputStream output=new FileOutputStream(file)){
                if(local!=null){
                    try(InputStream input=host.getContentResolver().openInputStream(local)){
                        UpdatePackage.copy(input,output,LIMIT);
                    }
                } else if(size<=0||size>LIMIT||transfer(url,output,size)!=size)throw new IOException();
            }
            long code=UpdatePackage.inspect(host,file);
            if(code<=0){
                notice(host,"Уже установлена эта или более новая версия", "This version or a newer one is already installed");
                return;
            }
            android.content.pm.PackageManager pm=host.getPackageManager();
            android.content.pm.PackageInfo archive=pm.getPackageArchiveInfo(file.getAbsolutePath(),0);
            String current=pm.getPackageInfo(host.getPackageName(),0).versionName;
            if(archive==null || !VentryRelease.PACKAGE.equals(archive.packageName)
                    || !VentryRelease.candidate(current,archive.versionName,expected)){
                notice(host,"Этот файл не подходит для обновления", "This file is not a compatible update");
                return;
            }
            File verified=file;
            AndroidUtilities.runOnUIThread(()->offer(p,user,host,verified,VentryRelease.version(archive.versionName),beta));
            file=null; // The confirmation dialog now owns this private copy.
        }catch(SecurityException e){
            notice(host,"Файл не прошёл проверку. Не удаляйте приложение, чтобы не потерять данные.", "File verification failed. Keep the app installed to avoid losing data.");
        }catch(Exception e){
            notice(host,"Не удалось проверить файл", "Could not verify the file");
        }finally{
            if(file!=null)file.delete();
            busy.set(false);
        }
    }

    private static void offer(BaseFragment p,long user,Activity host,File file,String version,Boolean beta) {
        if(!valid(p,user,host)||!sameChannel(host,user,beta)){file.delete();return;}
        boolean[] launched={false};
        AlertDialog confirm=new AlertDialog.Builder(host).setTitle("VentryGram "+version)
                .setMessage(Port120.tr("Установить обновление?", "Install this update?"))
                .setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(android.R.string.ok,(d,w)->{
                    if(!valid(p,user,host)||!sameChannel(host,user,beta))return;
                    try{
                        Uri uri=FileProvider.getUriForFile(host,ApplicationLoader.getApplicationId()+".provider",file);
                        host.startActivity(new Intent(Intent.ACTION_VIEW).setDataAndType(uri,APK)
                                .addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION));
                        launched[0]=true;
                    }catch(RuntimeException e){notice(host,"Установщик Android недоступен","Android installer unavailable");}
                }).create();
        if(p.showDialog(confirm, d->{if(!launched[0])file.delete();})==null)file.delete();
    }
    private static void notice(Context c,String ru,String en){
        AndroidUtilities.runOnUIThread(()->Toast.makeText(c,Port120.tr(ru,en),Toast.LENGTH_LONG).show());
    }
}
