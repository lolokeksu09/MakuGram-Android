# SPDX-License-Identifier: GPL-3.0-only
from pathlib import Path
from subprocess import run
from tempfile import TemporaryDirectory
import unittest

ROOT = Path(__file__).resolve().parents[1]
SOURCE = ROOT / 'src/org/telegram/makugram'
PROBE = """
package org.telegram.makugram;
import java.io.ByteArrayInputStream;
import java.util.*;

class Probe {
    static Map<String,Object> roundTrip(Map<String,Object> src) throws Exception {
        return VentryBackupData.decode(new ByteArrayInputStream(VentryBackupData.encode(src)));
    }
    public static void main(String[] args) throws Exception {
        TransferPace budget = new TransferPace();
        assert budget.remaining(11,256,100) == 0;
        budget.sent(65536,100);
        assert budget.remaining(11,256,200) == 150;
        assert budget.remaining(11,256,350) == 0;
        budget.sent(1048576,350);
        assert budget.remaining(11,256,351) == 500;
        assert budget.remaining(12,256,352) == 0;
        budget.sent(65536,352);
        assert budget.remaining(12,512,353) == 0;
        budget.sent(65536,353);
        assert budget.remaining(12,0,354) == 0;
        assert TransferPace.valid(-1) == 0 && TransferPace.valid(123) == 0;
        assert DiscoveryPolicy.inactive(1,2592001,30);
        assert !DiscoveryPolicy.inactive(2,2592001,30);
        assert !DiscoveryPolicy.inactive(0,2592001,30);
        assert DiscoveryPolicy.matches("Ёлки и снег",new String[]{"елки","снег"});
        Calendar date = Calendar.getInstance(TimeZone.getTimeZone("Europe/Berlin"));
        date.set(2026,Calendar.MARCH,29,14,30,0);
        long[] day = DiscoveryPolicy.day(date);
        assert day[1] + 1 - day[0] == 23 * 3600000L;
        assert date.get(Calendar.HOUR_OF_DAY) == 14;
        VentryMetrics m = new VentryMetrics();
        for (int i=1;i<20;i++) m.frame(i*1000000L,16000000L);
        m.frame(300000000L,16000000L);
        assert m.stalls() == 1 && m.p95Ms() == 19;
        for (int i=0;i<120;i++) m.frame(1000000L,16000000L);
        assert m.count() == 120 && m.stalls() == 0 && m.p95Ms() == 1 && m.slow() == 0;
        Map<String,Object> theme = new LinkedHashMap<>();
        theme.put("studioPreset",3); theme.put("studioRadius",10);
        theme.put("studioOpacity",90); theme.put("studioAvatar",48);
        theme.put("studioMotion",100); theme.put("v3Accent",1);
        assert theme.equals(roundTrip(theme));
        theme.put("studioInTint",0xffffff); theme.put("studioOutTint",-1);
        theme.put("studioNavTint",0); theme.put("studioPreviewSize",3);
        theme.put("studioRowGap",4); theme.put("v30Work.hold",5);
        assert theme.equals(roundTrip(theme));
        Map<String,Object> privateCopy = new HashMap<>(theme);
        privateCopy.put("v30Work.edits",true); privateCopy.put("v31PrivateRecents",false);
        assert theme.equals(roundTrip(privateCopy));
        for (String key : new String[]{"studioInTint","studioPreviewSize","studioRowGap","v30Work.hold"}) {
            Map<String,Object> bad = new HashMap<>(theme);
            bad.put(key,Integer.MAX_VALUE);
            try { VentryBackupData.encode(bad); throw new AssertionError(key); }
            catch (IllegalArgumentException expected) {}
        }
    }
}
"""


class DeliveryTest(unittest.TestCase):
    def test_pacing_dates_performance_and_settings(self):
        with TemporaryDirectory() as out:
            probe = Path(out) / 'Probe.java'
            probe.write_text(PROBE, encoding='utf-8')
            files = [SOURCE / (name + '.java') for name in (
                'VentryMetrics', 'DiscoveryPolicy', 'TransferPace', 'VentryBackupData', 'VentryShortcuts')]
            run(['javac', '--release', '17', '-encoding', 'UTF-8', '-d', out, *files, probe], check=True)
            run(['java', '-ea', '-cp', out, 'org.telegram.makugram.Probe'], check=True)


if __name__ == '__main__':
    unittest.main()
