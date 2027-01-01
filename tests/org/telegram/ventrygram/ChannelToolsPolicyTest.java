/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.ventrygram;

public final class ChannelToolsPolicyTest {
    private static void check(boolean b) { if (!b) throw new AssertionError(); }
    public static void main(String[] args) {
        check(ChannelToolsPolicy.safeName("АБ\nВГ\u202e").equals("АБ ВГ"));
        check(ChannelToolsPolicy.safeName(null).isEmpty());
        check(ChannelToolsPolicy.similar(1920,1080,11000,1280,720,10500,true));
        check(!ChannelToolsPolicy.similar(1920,1080,11000,1280,720,10500,false));
        check(!ChannelToolsPolicy.similar(1920,1080,11000,1920,1080,9000,true));
        check(ChannelToolsPolicy.similar(1920,1080,0,1080,1920,0,true));
        check(!ChannelToolsPolicy.similar(1920,1080,0,512,512,0,true));
        check(ChannelToolsPolicy.similar(1920,1080,10300,1280,720,11799,true));
        check(!ChannelToolsPolicy.similar(1920,1080,10300,1280,720,12799,true));
        check(ChannelToolsPolicy.emojiKey(" ⭐\ufe0f ").equals("⭐"));
        check(!ChannelToolsPolicy.botReply("/start", false));
        check(!ChannelToolsPolicy.botReply(" /start query ", false));
        check(ChannelToolsPolicy.botReply("/start", true));
        check(ChannelToolsPolicy.botReply("/starter", false));
        check(ChannelToolsPolicy.staleBot(10000000,200,0,30,false,false,false));
        check(!ChannelToolsPolicy.staleBot(10000000,200,0,30,false,false,true));
        check(ChannelToolsPolicy.staleBot(10000000,9999999,100,30,false,true,true));
        check(!ChannelToolsPolicy.staleBot(10000000,9999999,0,30,true,false,false));
        check(ChannelToolsPolicy.staleBot(10000000,0,0,30,true,false,false));
        int[] sample = new int[256], changed = new int[256], inverted = new int[256];
        for (int i=0;i<256;i++) {
            int value = ((i / 16 * 3 + i % 16 * 5) * 2) % 221 + 8;
            sample[i] = value * 0x10101;
            changed[i] = (value+8) * 0x10101;
            inverted[i] = (255-value) * 0x10101;
        }
        ChannelToolsPolicy.Frame a = new ChannelToolsPolicy.Frame(sample);
        check(a.useful() && a.similarity(a) == 100);
        check(a.similarity(new ChannelToolsPolicy.Frame(changed)) >= 94);
        check(a.similarity(new ChannelToolsPolicy.Frame(inverted)) == 0);
        check(a.similarity(new ChannelToolsPolicy.Frame(new int[256])) == 0);
        check(a.similarity(null) == 0);
        check(!ChannelToolsPolicy.similar(40,40,0,40,40,900,true));
        check(!ChannelToolsPolicy.similar(0,0,0,0,0,0,false));
        check(ChannelToolsPolicy.similar(40,40,0,40,40,0,false));
        ChannelToolsPolicy.KeywordHits hits = new ChannelToolsPolicy.KeywordHits();
        check(!hits.matches(2, false));
        hits.accept(0, 0, 8, "invalid");
        hits.accept(0, 8, 0, "invalid");
        check(!hits.matches(2,false));
        hits.accept(0, 8, 8, "8");
        check(hits.matches(2,false) && !hits.matches(2,true));
        hits.accept(1, 8, 8, "8");
        check(hits.matches(2,true) && hits.preview.size() == 1);
        hits.accept(1, 11, 12, "11");
        hits.accept(1, 12, 12, "12");
        hits.accept(1, 10, 10, "10");
        hits.accept(1, 1, 1, "1");
        check(hits.preview.equals(java.util.Arrays.asList("12","11","10")));
        check(hits.firstId() == 12 && hits.firstDate() == 12);
        String[] words = ChannelToolsPolicy.terms(" АА ,,, BB , aa, аа ");
        check(words.length == 3 && ChannelToolsPolicy.matches(words, "вот аа"));
        check(!ChannelToolsPolicy.matches(words, "Слова"));
        check(!ChannelToolsPolicy.matches(ChannelToolsPolicy.terms(", ,"), "text"));
        check(ChannelToolsPolicy.inScope(ChannelToolsPolicy.terms("-12, музыка"), "Спорт", -12));
        check(!ChannelToolsPolicy.inScope(ChannelToolsPolicy.terms("-12"), "Спорт", -123));
        check(ChannelToolsPolicy.inScope(ChannelToolsPolicy.terms("-12, музыка"), "Музыка", 777));
        check(ChannelToolsPolicy.stale(86401, 1, 1));
        check(!ChannelToolsPolicy.stale(86400, 1, 1));
        check(!ChannelToolsPolicy.stale(86400, 0, 1));
        check(!ChannelToolsPolicy.stale(10000000, 1, 50000));
        check(ChannelToolsPolicy.unchanged(5,5,-12,-12,8,8,0,false));
        check(!ChannelToolsPolicy.unchanged(5,6,-12,-12,8,8,0,false));
        check(!ChannelToolsPolicy.unchanged(5,5,5,5,8,8,0,false));
        check(!ChannelToolsPolicy.unchanged(5,5,777000,777000,8,8,0,false));
        check(!ChannelToolsPolicy.unchanged(5,5,-12,-12,8,8,10,false));
        check(!ChannelToolsPolicy.unchanged(5,5,12,12,8,9,0,false));
        check(!ChannelToolsPolicy.unchanged(5,5,12,13,8,8,0,false));
        check(!ChannelToolsPolicy.unchanged(5,5,12,12,8,8,8,true));
        System.out.println("ChannelToolsPolicyTest PASS");
    }
}
