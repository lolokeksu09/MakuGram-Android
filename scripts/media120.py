"""MakuGram 1.2 media menu, backdrop lifecycle and system file picker callbacks."""
from pathlib import Path

JAVA = Path('TMessagesProj/src/main/java/org/telegram')
MENU = '            translateItem = headerItem.lazilyAddSubItem(translate, R.drawable.msg_translate, LocaleController.getString(R.string.TranslateMessage));'
CLICK = '                } else if (id == bot_settings) {'
RESULT = '    public void onActivityResultFragment(int requestCode, int resultCode, Intent data) {'
RESUME = '        activityResumeTime = System.currentTimeMillis();'
REMOVE = '    public void onFragmentDestroy() {'
PAUSE = '    public void onPause() {'
INSETS = '            return child != null && (child == backgroundView\n                || child == blurredView || child == searchViewPager'
TOPICS_PUSH = 'child != topicsPanel && !isBackgroundChild(child) && child != chatActivityFadeView'
CLIP = '            contentView.backgroundView.setClipBounds(clipBoundsTmp);'
VISIBLE = '        contentView.backgroundView.setVisibility(visible ? View.VISIBLE : View.INVISIBLE);'
CHAT = [
    (MENU, '''            if (chatMode == MODE_DEFAULT && !isSecretChat() && !isInPreviewMode()) {
                boolean makuRuMedia = "ru".equals(LocaleController.getInstance().getCurrentLocale().getLanguage());
                if (org.telegram.makugram.LiveWallpaper.enabled(currentAccount)) headerItem.lazilyAddSubItem(21812, android.R.drawable.ic_menu_gallery, makuRuMedia ? "Живые обои" : "Live wallpaper");
                if (!isPeerNoForwards()) {
                    headerItem.lazilyAddSubItem(21813, android.R.drawable.ic_menu_edit, makuRuMedia ? "Создать картинку" : "Create quote image");
                }
            }
''' + MENU),
    (CLICK, '''                } else if (id == 21812 || id == 21813) {
                    if (chatMode == MODE_DEFAULT && !isSecretChat() && !isInPreviewMode()) {
                        if (id == 21812) org.telegram.makugram.LiveWallpaper.show(ChatActivity.this,currentAccount);
                        else org.telegram.makugram.QuoteCreator.open(ChatActivity.this);
                    }
''' + CLICK),
    (RESULT, RESULT + '\n        if (org.telegram.makugram.LiveWallpaper.result(this,requestCode,resultCode,data)) return;'),
    (RESUME, RESUME + '\n        if (chatMode == MODE_DEFAULT && !isInPreviewMode()) org.telegram.makugram.LiveWallpaper.attach(this);'),
    (REMOVE, REMOVE + '\n        org.telegram.makugram.LiveWallpaper.detach(this);'),
    (PAUSE, PAUSE + '\n        org.telegram.makugram.LiveWallpaper.pause(this);'),
    (INSETS, INSETS.replace('== backgroundView', '== backgroundView || child instanceof org.telegram.makugram.LiveBackdrop')),
    (TOPICS_PUSH, TOPICS_PUSH + ' && !(child instanceof org.telegram.makugram.LiveBackdrop)'),
    (CLIP, CLIP + '''
            for (int i = 0; i < contentView.getChildCount(); i++) {
                View makuChild = contentView.getChildAt(i);
                if (makuChild instanceof org.telegram.makugram.LiveBackdrop) {
                    makuChild.setClipBounds(clipBoundsTmp);
                    break;
                }
            }'''),
    (VISIBLE, VISIBLE + '''
        for (int i = 0; i < contentView.getChildCount(); i++) {
            View makuChild = contentView.getChildAt(i);
            if (makuChild instanceof org.telegram.makugram.LiveBackdrop && makuChild.getVisibility() != View.GONE)
                makuChild.setVisibility(visible ? View.VISIBLE : View.INVISIBLE);
        }'''),
]

SET = 'public final class MakuSettingsActivity extends BaseFragment {'
SETTINGS = [(SET, SET + '''
    @Override public void onActivityResultFragment(int requestCode, int resultCode, android.content.Intent data) {
        if (org.telegram.makugram.VentryBackup.result(this,requestCode,resultCode,data)) return;
        if (org.telegram.makugram.PortUpdater.result(this,requestCode,resultCode,data)) return;
        if (!org.telegram.makugram.LiveWallpaper.result(this,requestCode,resultCode,data))
            super.onActivityResultFragment(requestCode,resultCode,data);
    }''')]


def patch(text, operations):
    if 'org.telegram.makugram.LiveWallpaper.result(' in text:
        raise ValueError('Media overlay already applied')
    for before, after in operations:
        if text.count(before) != 1:
            raise ValueError('Unexpected media hook count for ' + before[:90])
        text = text.replace(before, after)
    return text


SETTINGS.extend([
    ('небольшие обычные фотографии открываются', 'небольшие фото и видео открываются'),
    ('Видео и редактор работают штатно.', 'Для редактора и видео в отдельном окне сохраняется штатный масштаб.'),
    ('ordinary small photos do not upscale', 'small photos and videos do not upscale'),
    ('Video and editor keep native behavior.', 'The editor and picture-in-picture keep native behavior.'),
])


def fit_video(text):
    helper = '        return org.telegram.makugram.MakuSettings.photoFitScale(parentActivity, currentAccount, message, bitmapWidth, bitmapHeight, nativeFit);'
    text = patch(text, [(helper, '''        if (message != null && message.type == MessageObject.TYPE_VIDEO) {
            if (usedSurfaceView || pipAnimationInProgress || switchingInlineMode) return nativeFit;
            return org.telegram.makugram.LiveWallpaper.videoFit(parentActivity,currentAccount,message,bitmapWidth,bitmapHeight,nativeFit);
        }
''' + helper)])
    old = 'if (!isCurrentVideo && !drawTextureView) '
    for suffix,count in [('scale = makuPhotoFitScale(currentMessageObject, width, height, scale);',1),
                         ('scale = makuPhotoFitScale(currentMessageObject, originalWidth, originalHeight, scale);',2),
                         ('S = makuPhotoFitScale(currentMessageObject, W, H, S);',1)]:
        if text.count(old + suffix) != count:
            raise ValueError('Unexpected media viewer anchors: ' + suffix)
        text = text.replace(old + suffix, suffix)
    return text


# The gallery and the preview use the same inset-adjusted anchor. Leave the
# camera, permission request, and compact/occluded sheets at the native height.
GRID_ANCHOR = '''        paddingTop += insetsTop;
        paddingTop -= dp(52);
        paddingTop += listAdditionalH;'''
GRID = [(GRID_ANCHOR, '''        if (!cameraOpened && !noGalleryPermissions && parentAlert.makuExpandMediaSendDialog()) {
            int freeHeight = Math.min(availableHeight, parentAlert.makuMediaAvailableHeight(parentAlert.getWindowHeight()));
            paddingTop = org.telegram.makugram.MediaSendLayoutPolicy.previewPadding(
                    paddingTop, availableWidth, availableHeight, freeHeight, parentAlert.isLandscapeSheet(),
                    dp(420), dp(600));
        }
''' + GRID_ANCHOR)]

# Video selection through the grid can skip PhotoViewer entirely. Capture the
# per-account default while creating the native send request, not in the worker.
QUALITY = '    private static VideoEditedInfo createCompressionSettings(String videoPath, long videoOffset) {'
VIDEO = 'videoEditedInfo = info.videoEditedInfo != null ? info.videoEditedInfo : createCompressionSettings(info.path, info.livePhotoVideoOffset);'
COMPRESSION = 'int selectedCompression = Math.round(DownloadController.getInstance(UserConfig.selectedAccount).getMaxVideoBitrate() / (100f / compressionsCount));'
SENDER = [
    ('        public boolean highQuality;', '        public boolean highQuality;\n        public boolean makuBestVideoPreset;'),
    (QUALITY, QUALITY + '''
        return createCompressionSettings(videoPath,videoOffset,false);
    }

    private static VideoEditedInfo createCompressionSettings(String videoPath, long videoOffset, boolean makuBestVideoPreset) {'''),
    (VIDEO,VIDEO.replace('info.livePhotoVideoOffset);','info.livePhotoVideoOffset, info.makuBestVideoPreset);')),
    (COMPRESSION,COMPRESSION.replace('= Math.round(', '= makuBestVideoPreset ? compressionsCount : Math.round(')),
]

ATTACH = '                                    info.highQuality = !isStickerMode && photoEntry.isHighQuality();'
GROUP = '                info.highQuality = entry.isHighQuality();'
ENTRY = [
    (ATTACH, ATTACH + '''
                                    info.makuBestVideoPreset = isVideo && !isStickerMode && !info.isLivePhoto
                                            && !forceDocument && button != 4 && editingMessageObject == null
                                            && chatMode == MODE_DEFAULT && currentEncryptedChat == null
                                            && info.videoEditedInfo == null && info.ttl == 0 && info.stars == 0
                                            && photoEntry.path != null && !photoEntry.isFiltered && !photoEntry.isCropped && !photoEntry.isPainted
                                            && org.telegram.makugram.MakuSettings.sendMediaHighQuality(getContext(),getUserConfig().getClientUserId());'''),
    (GROUP, GROUP + '''
                if (!forceDocument && chatMode == MODE_DEFAULT && currentEncryptedChat == null && editingMessageObject == null
                        && entry.editedInfo == null && !info.isLivePhoto && entry.path != null && entry.ttl == 0
                        && !entry.isFiltered && !entry.isPainted && !entry.isCropped
                        && org.telegram.makugram.MakuSettings.sendMediaHighQuality(getContext(),getUserConfig().getClientUserId())) {
                    if (entry.isVideo) info.makuBestVideoPreset = true;
                    else if (entry.highQuality == null) info.highQuality = true;
                }'''),
]


SETTINGS.extend([
    ('Расширяет предпросмотр и поле подписи', 'Расширяет галерею, предпросмотр и поле подписи'),
    ('Expands the preview and caption', 'Expands the gallery, preview and caption'),
    ('для нового обычного видео в предпросмотре чата', 'для обычного видео из галереи и предпросмотра чата'),
    ('for a new ordinary video in chat preview', 'for ordinary video from the gallery and chat preview'),
])


def apply(root):
    chat = root / JAVA / 'ui/ChatActivity.java'
    settings = root / JAVA / 'makugram/MakuSettingsActivity.java'
    chat_text = patch(chat.read_text(), CHAT + ENTRY)
    settings_text = patch(settings.read_text(), SETTINGS)
    viewer = root / JAVA / 'ui/PhotoViewer.java'
    viewer_text = fit_video(viewer.read_text())
    sender = root / JAVA / 'messenger/SendMessagesHelper.java'
    sender_text = patch(sender.read_text(), SENDER)
    gallery = root / JAVA / 'ui/Components/ChatAttachAlertPhotoLayout.java'
    gallery_text = patch(gallery.read_text(), GRID)
    sender.write_text(sender_text)
    gallery.write_text(gallery_text)
    viewer.write_text(viewer_text)
    chat.write_text(chat_text)
    settings.write_text(settings_text)
