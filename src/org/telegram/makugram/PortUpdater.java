// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.makugram;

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
    private static final String API="https://api.github.com/repos/lolokeksu09/MakuGram-Android/releases/latest";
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
    public static void check(BaseFragment p,boolean manual) {
        int a=p.getCurrentAccount(); long user=Port120.owner(a);
        Activity host=p.getParentActivity();
        if(host==null||user<=0)return;
        if(!VentryRelease.PACKAGE.equals(host.getPackageName())){
            if(manual)notice(host,"Обновления доступны в основной сборке VentryGram", "Use the main VentryGram build for updates");
            return;
        }
        SharedPreferences pref=MakuSettings.prefs(host,user);
        if (!manual && !Port120.flag(a,"autoUpdate",false)) return;
        if(!manual){
            try{
                long elapsed=System.currentTimeMillis()-pref.getLong("updateCheck",0);
                if(elapsed>=0 && elapsed<86400000L)return;
            }catch(ClassCastException invalid){return;}
        }
        if(!busy.compareAndSet(false,true)){if(manual)notice(host,"Проверка уже идёт","Update in progress");return;}
        if(manual)notice(host,"Проверяю релизы…","Checking releases…");
        queue.execute(()->{
            try {
                cleanup(host);
                ByteArrayOutputStream body=new ByteArrayOutputStream();
                long bytes=transfer(API,body,1048576);
                if(bytes==-1){
                    if(manual)notice(host,"Открытый релиз не найден. Репозиторий может быть закрыт. Можно выбрать подписанный APK на устройстве.",
                            "No public release found. The repository may be private. You can select a signed APK from this device.");
                    return;
                }
                if(bytes==-2){
                    if(manual)notice(host,"GitHub ограничил доступ. Повторите позже или выберите подписанный APK.",
                            "GitHub restricted access. Try later or choose a signed APK.");
                    return;
                }
                JSONObject rel=new JSONObject(body.toString("UTF-8"));
                String tag=rel.getString("tag_name");
                String current=host.getPackageManager().getPackageInfo(host.getPackageName(),0).versionName;
                if(rel.optBoolean("draft",true) || rel.optBoolean("prerelease",true)
                        || VentryRelease.version(tag).isEmpty() || VentryRelease.version(current).isEmpty()){
                    if(manual)notice(host,"Стабильный релиз не найден","No stable release found");
                    return;
                }
                if(!VentryRelease.newer(current,tag)){
                    if(manual)notice(host,"Установлена актуальная версия","Your version is up to date");
                    return;
                }
                if(!manual && VentryRelease.version(tag).equals(VentryRelease.version(pref.getString("updateSeen",""))))return;
                JSONArray files=rel.getJSONArray("assets");
                JSONObject file=null;
                boolean arm64=Arrays.asList(Build.SUPPORTED_ABIS).contains("arm64-v8a");
                for(int i=0;i<files.length();i++){
                    JSONObject f=files.getJSONObject(i);
                    long length=f.optLong("size",-1);
                    if(length>0 && length<=LIMIT && VentryRelease.asset(tag, f.optString("name"),
                            f.optString("browser_download_url"),arm64)){
                        file=f;
                        break;
                    }
                }
                if(file==null){if(manual)notice(host,"Подходящего APK в релизе нет","No compatible APK in this release");return;}
                String url=file.getString("browser_download_url");
                long size=file.getLong("size");
                String notes=VentryRelease.notes(rel.isNull("body") ? "" : rel.optString("body"));
                AndroidUtilities.runOnUIThread(()->{
                    if(!valid(p,user,host) || (!manual && !Port120.flag(a,"autoUpdate",false)))return;
                    String summary=Port120.tr("Скачать и проверить обновление? ","Download and verify the update? ")
                            +String.format(java.util.Locale.getDefault(),"%.1f MB",size/1048576.0);
                    String message=notes.isEmpty()?summary:Port120.tr("Что нового","What's new")
                            +"\n"+notes+"\n\n"+summary;
                    if(p.showDialog(new AlertDialog.Builder(host).setTitle("VentryGram · "+tag)
                            .setMessage(message)
                            .setNegativeButton(android.R.string.cancel,null)
                            .setPositiveButton(android.R.string.ok,(d,w)->{
                                if(valid(p,user,host)&&busy.compareAndSet(false,true)){
                                    notice(host,"Загрузка APK…","Downloading APK…");
                                    queue.execute(()->prepare(p,user,host,url,size,null,tag));
                                }
                            }).create())!=null)pref.edit().putString("updateSeen",tag).apply();
                });
            }catch(Exception e){if(manual)notice(host,"Не удалось получить релиз. Проверьте подключение или выберите подписанный APK.",
                    "Unable to fetch the release. Check your connection or choose a signed APK.");}
            finally{pref.edit().putLong("updateCheck",System.currentTimeMillis()).apply();busy.set(false);}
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
            notice(host,"Выбор APK недоступен","Cannot open package picker");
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
            notice(host,"Проверяю APK…","Checking package…");
            queue.execute(()->prepare(p,user,host,null,0,uri,null));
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

    private static void prepare(BaseFragment p,long user,Activity host,String url,long size,Uri local,String expected){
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
                notice(host,"Эта сборка уже установлена или устарела","Already installed or out of date");
                return;
            }
            android.content.pm.PackageManager pm=host.getPackageManager();
            android.content.pm.PackageInfo archive=pm.getPackageArchiveInfo(file.getAbsolutePath(),0);
            String current=pm.getPackageInfo(host.getPackageName(),0).versionName;
            if(archive==null || !VentryRelease.PACKAGE.equals(archive.packageName)
                    || !VentryRelease.candidate(current,archive.versionName,expected)){
                notice(host,"Версия APK не подходит для обновления","The APK version is not a compatible update");
                return;
            }
            File verified=file;
            AndroidUtilities.runOnUIThread(()->offer(p,user,host,verified,code));
            file=null; // The confirmation dialog now owns this private copy.
        }catch(SecurityException e){
            notice(host,"Проверьте доступ к APK, имя пакета и подпись. Установка отменена.","Check APK access, package and signing key. Install cancelled.");
        }catch(Exception e){
            notice(host,"Не удалось проверить APK","Unable to check APK");
        }finally{
            if(file!=null)file.delete();
            busy.set(false);
        }
    }

    private static void offer(BaseFragment p,long user,Activity host,File file,long version) {
        if(!valid(p,user,host)){file.delete();return;}
        boolean[] launched={false};
        AlertDialog confirm=new AlertDialog.Builder(host).setTitle("VentryGram · "+version)
                .setMessage(Port120.tr("Подпись совпадает. Открыть установщик Android?", "Signing key matches. Open Android installer?"))
                .setNegativeButton(android.R.string.cancel,null)
                .setPositiveButton(android.R.string.ok,(d,w)->{
                    if(!valid(p,user,host))return;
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
