#!/usr/bin/env bash
set -euo pipefail
cd "$(dirname "$0")"
work=$(mktemp -d)
trap 'rm -rf "$work"' EXIT
javac --release 17 -encoding UTF-8 -d "$work" src/org/telegram/makugram/SpamFilter.java tests/org/telegram/makugram/SpamFilterTest.java src/org/telegram/makugram/SearchProjection.java tests/org/telegram/makugram/SearchProjectionTest.java
java -cp "$work" org.telegram.makugram.SpamFilterTest

java -cp "$work" org.telegram.makugram.SearchProjectionTest

javac --release 17 -encoding UTF-8 -d "$work" src/org/telegram/makugram/PrivacyPolicy.java tests/org/telegram/makugram/PrivacyPolicyTest.java
java -cp "$work" org.telegram.makugram.PrivacyPolicyTest

javac --release 17 -encoding UTF-8 -d "$work" src/org/telegram/makugram/MessageClock.java tests/org/telegram/makugram/MessageClockTest.java
java -cp "$work" org.telegram.makugram.MessageClockTest

javac --release 17 -encoding UTF-8 -d "$work" src/org/telegram/makugram/CompactDialogPolicy.java tests/org/telegram/makugram/CompactDialogPolicyTest.java
java -cp "$work" org.telegram.makugram.CompactDialogPolicyTest

javac --release 17 -encoding UTF-8 -d "$work" src/org/telegram/makugram/HiddenUsers.java tests/org/telegram/makugram/HiddenUsersTest.java
java -cp "$work" org.telegram.makugram.HiddenUsersTest

javac --release 17 -encoding UTF-8 -cp "$work" -d "$work" src/org/telegram/makugram/HistoryFilter.java tests/org/telegram/makugram/HistoryFilterTest.java
java -cp "$work" org.telegram.makugram.HistoryFilterTest

javac --release 17 -encoding UTF-8 -d "$work" src/org/telegram/makugram/CurrencyAmounts.java tests/org/telegram/makugram/CurrencyAmountsTest.java
java -cp "$work" org.telegram.makugram.CurrencyAmountsTest

# Port 032: pure membership-period boundary checks.
javac --release 17 -encoding UTF-8 -d "$work" src/org/telegram/makugram/NewbiePeriod.java tests/org/telegram/makugram/NewbiePeriodTest.java
java -cp "$work" org.telegram.makugram.NewbiePeriodTest

# Port 033: fit without enlarging known small photos.
javac --release 17 -encoding UTF-8 -d "$work" src/org/telegram/makugram/MediaFitPolicy.java tests/org/telegram/makugram/MediaFitPolicyTest.java
java -cp "$work" org.telegram.makugram.MediaFitPolicyTest

# Port 034: date/identity rules for bounded deletion.
javac --release 17 -encoding UTF-8 -d "$work" src/org/telegram/makugram/OwnMessagePeriod.java tests/org/telegram/makugram/OwnMessagePeriodTest.java
java -cp "$work" org.telegram.makugram.OwnMessagePeriodTest

# Port 044: available room and adaptive caption/preview bounds.
javac --release 17 -encoding UTF-8 -d "$work" src/org/telegram/makugram/MediaSendLayoutPolicy.java tests/org/telegram/makugram/MediaSendLayoutPolicyTest.java
java -cp "$work" org.telegram.makugram.MediaSendLayoutPolicyTest

# Port 048: subscriber refresh cadence and scope boundaries.
javac --release 17 -encoding UTF-8 -d "$work" src/org/telegram/makugram/SubscriberRefreshPolicy.java tests/org/telegram/makugram/SubscriberRefreshPolicyTest.java
java -cp "$work" org.telegram.makugram.SubscriberRefreshPolicyTest

# Port 063: distinguish acknowledged, uncertain and unsent moderation results.
javac --release 17 -encoding UTF-8 -d "$work" src/org/telegram/makugram/ModerationResult.java tests/org/telegram/makugram/ModerationResultTest.java
java -cp "$work" org.telegram.makugram.ModerationResultTest

# Port 065: local category search.
javac --release 17 -encoding UTF-8 -d "$work" src/org/telegram/makugram/SettingsCategorySearch.java tests/org/telegram/makugram/SettingsCategorySearchTest.java
java -cp "$work" org.telegram.makugram.SettingsCategorySearchTest

# 1.2 settings, media geometry, channel queries and account-local lists.
for name in PortPolicy ChannelToolsPolicy MakuDialogPolicy; do
    javac --release 17 -encoding UTF-8 -d "$work" "src/org/telegram/makugram/$name.java" "tests/org/telegram/makugram/${name}Test.java"
    java -cp "$work" "org.telegram.makugram.${name}Test"
done
python3 tests/test_ventry_icon.py
python3 tests/test_media120.py
python3 tests/test_dialogs120.py
python3 tests/test_filter120.py
python3 tests/test_selection120.py
python3 tests/test_own120.py
python3 tests/test_chat120.py
python3 tests/test_menu120.py
python3 tests/test_author120.py
python3 tests/test_notices120.py
python3 tests/test_recent120.py
python3 tests/test_desktop121.py
javac --release 17 -encoding UTF-8 -d "$work" src/org/telegram/makugram/{LiveCrop,WallpaperCache}.java tests/org/telegram/makugram/WallpaperCacheTest.java
java -cp "$work" org.telegram.makugram.WallpaperCacheTest
python3 tests/test_privacy121.py
python3 tests/test_selection121.py
python3 tests/test_delivery097.py
python3 tests/test_ghost098.py
python3 tests/test_signals098.py
python3 tests/test_ventry_profiles.py
python3 tests/test_ventry_backup.py
python3 tests/test_ventry_release.py
python3 tests/test_visual3.py
python3 tests/test_runtime3.py
python3 tests/test_ventry_search.py
python3 tests/test_settings34.py
python3 tests/test_ventry35.py

# Regression suites for the current client, including native overlay hooks.
python3 tests/test_studio30.py
python3 tests/test_chat_actions30.py
python3 tests/test_personal30.py
python3 tests/test_release30.py
python3 tests/test_amoled.py
python3 tests/test_compact_preview.py
python3 tests/test_currency_source.py
python3 tests/test_studio31.py
python3 tests/test_chat31.py
python3 tests/test_privacy31.py
python3 tests/test_delivery31.py
python3 tests/test_studio32.py
python3 tests/test_privacy32.py
python3 tests/test_chat32.py
python3 tests/test_feed32.py
python3 tests/test_ventry33.py
python3 tests/test_chat33.py
python3 tests/test_studio33.py
python3 tests/test_feed33.py
