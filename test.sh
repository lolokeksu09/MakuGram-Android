#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
javac --release 17 -encoding UTF-8 -d "$work" src/org/telegram/ventrygram/SpamFilter.java tests/org/telegram/ventrygram/SpamFilterTest.java src/org/telegram/ventrygram/SearchProjection.java tests/org/telegram/ventrygram/SearchProjectionTest.java
java -cp "$work" org.telegram.ventrygram.SpamFilterTest

java -cp "$work" org.telegram.ventrygram.SearchProjectionTest

javac --release 17 -encoding UTF-8 -d "$work" src/org/telegram/ventrygram/PrivacyPolicy.java tests/org/telegram/ventrygram/PrivacyPolicyTest.java
java -cp "$work" org.telegram.ventrygram.PrivacyPolicyTest

javac --release 17 -encoding UTF-8 -d "$work" src/org/telegram/ventrygram/MessageClock.java tests/org/telegram/ventrygram/MessageClockTest.java
java -cp "$work" org.telegram.ventrygram.MessageClockTest

javac --release 17 -encoding UTF-8 -d "$work" src/org/telegram/ventrygram/CompactDialogPolicy.java tests/org/telegram/ventrygram/CompactDialogPolicyTest.java
java -cp "$work" org.telegram.ventrygram.CompactDialogPolicyTest

javac --release 17 -encoding UTF-8 -d "$work" src/org/telegram/ventrygram/HiddenUsers.java tests/org/telegram/ventrygram/HiddenUsersTest.java
java -cp "$work" org.telegram.ventrygram.HiddenUsersTest

javac --release 17 -encoding UTF-8 -cp "$work" -d "$work" src/org/telegram/ventrygram/HistoryFilter.java tests/org/telegram/ventrygram/HistoryFilterTest.java
java -cp "$work" org.telegram.ventrygram.HistoryFilterTest

javac --release 17 -encoding UTF-8 -d "$work" src/org/telegram/ventrygram/CurrencyAmounts.java tests/org/telegram/ventrygram/CurrencyAmountsTest.java
java -cp "$work" org.telegram.ventrygram.CurrencyAmountsTest

# Port 032: pure membership-period boundary checks.
javac --release 17 -encoding UTF-8 -d "$work" src/org/telegram/ventrygram/NewbiePeriod.java tests/org/telegram/ventrygram/NewbiePeriodTest.java
java -cp "$work" org.telegram.ventrygram.NewbiePeriodTest

# Port 033: fit without enlarging known small photos.
javac --release 17 -encoding UTF-8 -d "$work" src/org/telegram/ventrygram/MediaFitPolicy.java tests/org/telegram/ventrygram/MediaFitPolicyTest.java
java -cp "$work" org.telegram.ventrygram.MediaFitPolicyTest

# Port 034: date/identity rules for bounded deletion.
javac --release 17 -encoding UTF-8 -d "$work" src/org/telegram/ventrygram/DiscoveryPolicy.java src/org/telegram/ventrygram/OwnMessagePeriod.java tests/org/telegram/ventrygram/OwnMessagePeriodTest.java
java -cp "$work" org.telegram.ventrygram.OwnMessagePeriodTest

# Port 044: available room and adaptive caption/preview bounds.
javac --release 17 -encoding UTF-8 -d "$work" src/org/telegram/ventrygram/MediaSendLayoutPolicy.java tests/org/telegram/ventrygram/MediaSendLayoutPolicyTest.java
java -cp "$work" org.telegram.ventrygram.MediaSendLayoutPolicyTest

# Port 048: subscriber refresh cadence and scope boundaries.
javac --release 17 -encoding UTF-8 -d "$work" src/org/telegram/ventrygram/SubscriberRefreshPolicy.java tests/org/telegram/ventrygram/SubscriberRefreshPolicyTest.java
java -cp "$work" org.telegram.ventrygram.SubscriberRefreshPolicyTest

# Port 063: distinguish acknowledged, uncertain and unsent moderation results.
javac --release 17 -encoding UTF-8 -d "$work" src/org/telegram/ventrygram/ModerationResult.java tests/org/telegram/ventrygram/ModerationResultTest.java
java -cp "$work" org.telegram.ventrygram.ModerationResultTest

# Port 065: local category search.
javac --release 17 -encoding UTF-8 -d "$work" src/org/telegram/ventrygram/SettingsCategorySearch.java tests/org/telegram/ventrygram/SettingsCategorySearchTest.java
java -cp "$work" org.telegram.ventrygram.SettingsCategorySearchTest

# 1.2 settings, media geometry, channel queries and account-local lists.
for name in PortPolicy ChannelToolsPolicy VentryDialogPolicy; do
    javac --release 17 -encoding UTF-8 -d "$work" "src/org/telegram/ventrygram/$name.java" "tests/org/telegram/ventrygram/${name}Test.java"
    java -cp "$work" "org.telegram.ventrygram.${name}Test"
done
javac --release 17 -encoding UTF-8 -d "$work" src/org/telegram/ventrygram/{LiveCrop,WallpaperCache}.java tests/org/telegram/ventrygram/WallpaperCacheTest.java
java -cp "$work" org.telegram.ventrygram.WallpaperCacheTest

# Discover every module, including ones without a __main__ block. This list must not be hand-maintained.
python3 -m unittest discover -s tests -p 'test_*.py' -v
