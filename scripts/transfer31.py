"""Throttle regular document requests through Telegram's cancellable request timer."""
from features120 import JAVA, once


def requests(source):
    mark = '        if (downloadRequestPacer != null) {\n            long delay = downloadRequestPacer.remainingDelay(SystemClock.uptimeMillis());'
    source = once(source, mark, '''        final org.telegram.ventrygram.VentryBandwidth ventryLimit =
                count > 0 && !isStory && !isPreloadVideoOperation && streamPriorityStartOffset == 0
                && (streamListeners == null || streamListeners.isEmpty())
                && parentObject instanceof MessageObject && ((MessageObject) parentObject).getDocument() != null
                && !((MessageObject) parentObject).isVoice() && !((MessageObject) parentObject).isRoundVideo()
                && !((MessageObject) parentObject).isSticker() && !((MessageObject) parentObject).isAnimatedSticker()
                ? org.telegram.ventrygram.VentryBandwidth.active(currentAccount) : null;
        if (ventryLimit != null) {
            long wait = ventryLimit.remaining(SystemClock.uptimeMillis());
            if (wait > 0) {
                Utilities.stageQueue.postRunnable(pacedDownloadRequest, wait);
                return;
            }
            count = 1;
        }

''' + mark)
    sent = '            requestsCount++;\n            if (downloadRequestPacer != null) {'
    return once(source, sent, '''            requestsCount++;
            if (ventryLimit != null) {
                long sentAt = SystemClock.uptimeMillis();
                ventryLimit.sent(requestInfo.chunkSize, sentAt);
                if (downloadRequestPacer == null)
                    Utilities.stageQueue.postRunnable(pacedDownloadRequest, ventryLimit.remaining(sentAt));
            }
            if (downloadRequestPacer != null) {''')


def apply(root):
    path = root / JAVA / 'messenger/FileLoadOperation.java'
    path.write_text(requests(path.read_text(encoding='utf-8')), encoding='utf-8')
