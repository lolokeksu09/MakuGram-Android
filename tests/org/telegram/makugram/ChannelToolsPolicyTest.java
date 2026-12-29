/* SPDX-License-Identifier: GPL-3.0-only */
package org.telegram.makugram;

public final class ChannelToolsPolicyTest {
    private static void check(boolean b) { if (!b) throw new AssertionError(); }
    public static void main(String[] args) {
        check(ChannelToolsPolicy.safeName("АБ\nВГ\u202e").equals("АБ ВГ"));
        check(ChannelToolsPolicy.safeName(null).isEmpty());
        check(ChannelToolsPolicy.similar(1920,1080,11000,1280,720,10500,true));
        check(!ChannelToolsPolicy.similar(1920,1080,11000,1280,720,10500,false));
        check(!ChannelToolsPolicy.similar(1920,1080,11000,1920,1080,9000,true));
        check(!ChannelToolsPolicy.similar(1920,1080,0,1080,1920,0,true));
        check(!ChannelToolsPolicy.similar(40,40,0,40,40,900,true));
        check(!ChannelToolsPolicy.similar(0,0,0,0,0,0,false));
        check(ChannelToolsPolicy.similar(40,40,0,40,40,0,false));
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
