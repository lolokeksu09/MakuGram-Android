// SPDX-License-Identifier: GPL-3.0-only
package org.telegram.ventrygram;

import java.io.File;
import java.io.IOException;
import java.util.ArrayList;
import java.util.Map;
import java.util.HashSet;

/** A frozen list for the confirmation dialog. An import made later is never in the list. */
final class WallpaperCache {
    static final String PREFIX="live.wallpaper.";
    static final class Entry {
        final File file;
        final long size, changed;
        final boolean used;
        Entry(File file,boolean used){
            this.file=file;this.used=used;size=file.length();changed=file.lastModified();
        }
    }
    final ArrayList<Entry> entries=new ArrayList<>();
    long used,unused;

    static HashSet<String> names(Map<String,?> p) {
        HashSet<String> names=new HashSet<>();
        for(Map.Entry<String,?> item:p.entrySet()) {
            if(!item.getKey().startsWith(PREFIX)||!(item.getValue() instanceof String))continue;
            String value=(String)item.getValue();
            if(LiveCrop.parse(value)!=null) names.add(value.substring(0,value.indexOf('|')));
        }
        return names;
    }
    static WallpaperCache scan(File dir,Map<String,?> prefs) throws IOException {
        WallpaperCache result=new WallpaperCache();
        HashSet<String> used=names(prefs);
        File[] files=dir.listFiles();
        if(files==null)return result;
        for(File f:files) {
            if(!f.isFile() || !f.getName().matches("[0-9a-f-]{36}\\.(mp4|gif)") ||
                    !f.getCanonicalFile().equals(new File(dir.getCanonicalFile(),f.getName())))continue;
            Entry e=new Entry(f,used.contains(f.getName()));
            if(e.used)result.used+=e.size; else result.unused+=e.size;
            result.entries.add(e);
        }
        return result;
    }
    int remove(boolean all, Map<String,?> latest) {
        HashSet<String> keep=names(latest);
        int failed=0;
        for(Entry e:entries) {
            if(!all && e.used || keep.contains(e.file.getName())) continue;
            if(e.file.isFile() && e.size==e.file.length() && e.changed==e.file.lastModified()
                    && !e.file.delete())failed++;
        }
        return failed;
    }
}
