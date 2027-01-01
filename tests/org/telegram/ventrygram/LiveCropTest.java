package org.telegram.ventrygram;
public final class LiveCropTest {
    public static void main(String[] args) {
        for (int w : new int[]{240,720,1920})
            for (int h : new int[]{360,1080,1800})
                for (int z : new int[]{0,50,100})
                    for (int p : new int[]{0,25,100}) {
                        LiveCrop crop = new LiveCrop(z, p, 100-p, 40);
                        float[] a = crop.fit(w,h,1920,1080);
                        if (a[0]<w-.01f || a[1]<h-.01f || a[2]>.01f || a[3]>.01f
                                || a[0]+a[2]<w-.01f || a[1]+a[3]<h-.01f
                                || Math.abs(a[0]/a[1]-1920f/1080f)>.001f) throw new AssertionError();
                        String name="12345678-9abc-4def-8456-789abcdef012.mp4";
                        String key=crop.encode(name);
                        if (!key.equals(LiveCrop.parse(key).encode(name))) throw new AssertionError();
                    }
        String media = "12345678-9abc-4def-8456-789abcdef012.gif";
        String raw = new LiveCrop(80, 5, 65, 50).encode(media);
        String caption = LiveCrop.caption(raw);
        if (!caption.equals("/ventrygram_wallpaper 80|5|65|50")) throw new AssertionError(caption);
        for (String valid : new String[]{caption, "/makugram_wallpaper 80|5|65|50"}) {
            if (!raw.equals(LiveCrop.parseCaption(media, valid).encode(media))) throw new AssertionError();
        }
        for (String invalid : new String[]{null, "80|5|65|50", "/ventrygram_wallpaper 80|5|65|76"}) {
            if (LiveCrop.parseCaption(media, invalid) != null) throw new AssertionError();
        }
        for (String invalid : new String[]{null, "", "../x|1|1|1|1", "12345678-9abc-4def-8456-789abcdef012.mp4|1|1|1|99"}) {
            if (LiveCrop.parse(invalid) != null) throw new AssertionError();
        }
        System.out.println("Live crop, bounds and persistence passed");
    }
}
