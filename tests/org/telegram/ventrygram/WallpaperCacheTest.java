package org.telegram.ventrygram;
import java.io.*;
import java.util.*;
import java.nio.file.Files;
public final class WallpaperCacheTest {
    public static void main(String[] args) throws Exception {
        File root=Files.createTempDirectory("live").toFile();
        try {
            File[] files=new File[5];
            for(int i=0;i<5;i++){
                files[i]=new File(root,i==4?"work.part":UUID.randomUUID()+".mp4");
                Files.write(files[i].toPath(),new byte[]{(byte)i});
            }
            LiveCrop crop=new LiveCrop(0,30,40,50);
            Map<String,String> p=new HashMap<>();
            p.put("live.wallpaper.0",crop.encode(files[0].getName()));
            WallpaperCache cache=WallpaperCache.scan(root,p);
            if(cache.used!=1 || cache.unused!=3)throw new AssertionError();
            p.put("live.wallpaper.-7",crop.encode(files[1].getName()));
            Files.write(files[2].toPath(),new byte[8]);
            if(cache.remove(false,p)!=0 || files[3].exists())throw new AssertionError();
            if(!files[0].exists()||!files[1].exists()||!files[2].exists()||!files[4].exists())throw new AssertionError();
            cache.remove(true,Collections.emptyMap());
            if(files[0].exists() || files[1].exists() || !files[2].exists() || !files[4].exists())throw new AssertionError();
        } finally {
            for(File f:root.listFiles())f.delete();
            root.delete();
        }
        System.out.println("Wallpaper cache confirmation and changed-file protection PASS");
    }
}
