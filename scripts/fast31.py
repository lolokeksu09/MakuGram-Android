"""Limit dialog thumbnail work and keep optional warmup out of the first frame."""
from features120 import JAVA, once

TOOLS = 'org.telegram.makugram.VentryTools'

def dialogs(source):
    avatar = 'avatarImage.setForUserOrChat(user, avatarDrawable, null, true, VectorAvatarThumbDrawable.TYPE_SMALL, false);'
    source = once(source, avatar, avatar.replace('null, true,', 'null, !' + TOOLS + '.spareMedia(currentAccount),'))
    thumb = 'TLRPC.PhotoSize bigThumb = FileLoader.getClosestPhotoSizeWithSize(photoThumbs, AndroidUtilities.getPhotoSize(), false, null, true);'
    if source.count(thumb) != 2:
        raise ValueError('DialogCell photo/paid preview anchors changed')
    return source.replace(thumb, '''TLRPC.PhotoSize bigThumb = TOOLS.spareMedia(currentAccount) ? null :
                FileLoader.getClosestPhotoSizeWithSize(photoThumbs, Math.min(160, dp(36)), false, null, true);'''.replace('TOOLS', TOOLS))


def launch(source):
    mark = '    protected void onCreate(Bundle savedInstanceState) {'
    source = once(source, mark, mark + '\n        final long ventryStarted = android.os.SystemClock.uptimeMillis();')
    mark = '        setContentView(frameLayout);'
    source = once(source, mark, mark + '\n        ' + TOOLS + '.observeStart(frameLayout, ventryStarted);')
    selection = '        UserConfig.selectedAccount = account;\n        UserConfig.getInstance(0).saveConfig(false);'
    return once(source, selection, selection.replace('        UserConfig.getInstance', '        ' + TOOLS + '.switchedTo(account);\n        UserConfig.getInstance'))


def app(source):
    # This is optional pre-warming only. Never defer account, push or renderer setup.
    mark = '            org.telegram.utils.twidget.WidgetSandboxSession.prewarmEngine(applicationContext);'
    return once(source, mark, '''            if (TOOLS.canPrewarm(applicationContext, UserConfig.selectedAccount)) {
                org.telegram.utils.twidget.WidgetSandboxSession.prewarmEngine(applicationContext);
            }'''.replace('TOOLS', TOOLS))


def apply(root):
    for name, patch in [('ui/IntroActivity', intro), ('ui/Cells/DialogCell', dialogs), ('ui/LaunchActivity', launch),
                        ('messenger/ApplicationLoader', app)]:
        path = root / JAVA / (name + '.java')
        path.write_text(patch(path.read_text(encoding='utf-8')), encoding='utf-8')


def intro(source):
    # The Ventry mark covers the welcome page. Do not even attach the native texture
    # until a second page is requested. Keep the pager's measured height unchanged.
    attach = 'frameLayout2.addView(textureView, LayoutHelper.createFrame(ICON_WIDTH_DP, ICON_HEIGHT_DP, Gravity.CENTER));'
    source = once(source, attach, 'frameLayout2.setMinimumHeight(dp(ICON_HEIGHT_DP));')
    source = once(source, '    private EGLThread eglThread;', '''    private EGLThread eglThread;
    private boolean ventryResumed, ventryFirstTexture;
    private float ventryReveal;''')
    source = once(source, '        TextureView textureView = new TextureView(context);',
        '''        ventryFirstTexture = false;
        ventryReveal = 0f;
        TextureView textureView = new TextureView(context);''')
    source = once(source, '''                ventryMark.setAlpha(1f - reveal);
                textureView.setAlpha(reveal);''','''                ventryReveal = reveal;
                if (ventryReveal > 0f && textureView.getParent() == null) {
                    frameLayout2.addView(textureView, 0, LayoutHelper.createFrame(ICON_WIDTH_DP, ICON_HEIGHT_DP, Gravity.CENTER));
                }
                if (eglThread != null) eglThread.ventrySetDrawing(ventryResumed && ventryReveal > 0f);
                ventryMark.setAlpha(ventryFirstTexture ? 1f - reveal : 1f);
                textureView.setAlpha(reveal);''')
    source = once(source, '            public void onSurfaceTextureUpdated(@NonNull SurfaceTexture surface) {',
            '''            public void onSurfaceTextureUpdated(@NonNull SurfaceTexture surface) {
                if (!ventryFirstTexture && textureView.getSurfaceTexture() == surface) {
                    ventryFirstTexture = true;
                    ventryMark.setAlpha(1f - ventryReveal);
                }''')
    source = once(source, '            public boolean onSurfaceTextureDestroyed(@NonNull SurfaceTexture surface) {',
            '''            public boolean onSurfaceTextureDestroyed(@NonNull SurfaceTexture surface) {
                ventryFirstTexture = false;
                ventryMark.setAlpha(1f);''')
    # DispatchQueue.postRunnable waits for its Looper. Start the queue with all fields
    # initialized, then enqueue EGL creation ahead of resize and first draw.
    source = once(source, '''        public EGLThread(SurfaceTexture surface) {
            super("EGLThread");
            surfaceTexture = surface;
        }''', '''        private final Activity ventryHost;
        private volatile boolean ventryClosing;

        public EGLThread(SurfaceTexture surface) {
            super("EGLThread", false);
            surfaceTexture = surface;
            ventryHost = getParentActivity();
            start();
            postRunnable(() -> {
                if (ventryClosing || ventryHost == null) return;
                try {
                    initied = initGL();
                } catch (RuntimeException lostSurface) {
                    if (BuildVars.LOGS_ENABLED) FileLog.e(lostSurface);
                    finish();
                }
            });
        }''')
    source = once(source, 'EmuDetector.with(getParentActivity()).detect()', 'EmuDetector.with(ventryHost).detect()')
    source = once(source, 'Drawable drawable = getParentActivity().getResources().getDrawable(resId);',
                  'Drawable drawable = ventryHost.getResources().getDrawable(resId);')
    source = once(source, '''            Intro.onSurfaceChanged(width, height, Math.min(width / 150.0f, height / 150.0f), 0);
        }

        @Override
        public void run() {
            initied = initGL();
            super.run();
        }''', '''            postRunnable(() -> {
                if (initied && !ventryClosing) {
                    Intro.onSurfaceChanged(width, height, Math.min(width / 150.0f, height / 150.0f), 0);
                }
            });
        }''')
    source = once(source, '''        if (fromTheme) {
            if (eglThread != null) {
                eglThread.postRunnable(()->{''','''        if (fromTheme) {
            final EGLThread eglThread = this.eglThread;
            if (eglThread != null) {
                eglThread.postRunnable(()->{
                    if (eglThread.ventryClosing || !eglThread.initied) return;''')
    source = once(source, '''            eglThread.postRunnable(() -> {
                eglThread.loadTexture''', '''            eglThread.postRunnable(() -> {
                if (eglThread.ventryClosing || !eglThread.initied) return;
                eglThread.loadTexture''')
    # One queue-owned loop. Clearing the request stops already-posted draws; the queue
    # command removes stale posts before a resume so rapid swipes cannot multiply loops.
    source = once(source, '        private Runnable drawRunnable = new Runnable() {',
        '''        private volatile boolean ventryDrawing;
        private void ventrySetDrawing(boolean active) {
            if (ventryDrawing == active) return;
            ventryDrawing = active;
            postRunnable(() -> {
                cancelRunnable(drawRunnable);
                if (ventryDrawing && initied) postRunnable(drawRunnable);
            });
        }

        private Runnable drawRunnable = new Runnable() {''')
    source = once(source, '                if (!initied) {','                if (!initied || !ventryDrawing) {')
    start = '                    eglThread.postRunnable(()->{'
    end = '                    eglThread.postRunnable(eglThread.drawRunnable);'
    i, j = source.index(start), source.index(end)
    if i >= j or source.count(end) != 1 or 'Intro.onDrawFrame(0);' not in source[i:j]:
        raise ValueError('Intro texture startup changed')
    source = source[:i] + '                    eglThread.ventrySetDrawing(ventryResumed && ventryReveal > 0f);' + source[j+len(end):]
    source = once(source, '        super.onResume();', '''        super.onResume();
        ventryResumed = true;
        if (eglThread != null) eglThread.ventrySetDrawing(ventryResumed && ventryReveal > 0f);''')
    source = once(source, '        super.onPause();', '''        ventryResumed = false;
        if (eglThread != null) eglThread.ventrySetDrawing(false);
        super.onPause();''')
    source = once(source, '        public void shutdown() {', '''        public void shutdown() {
            ventryClosing = true;
            ventryDrawing = false;''')
    source = once(source, '                    maxRefreshRate = maxRate;',
            '                    maxRefreshRate = maxRate > 0 ? Math.min(60f, maxRate) : 60f;')
    source = once(source, 'postRunnable(drawRunnable, Math.max((long) (1000 / maxRefreshRate) - drawMs, 0));',
        'if (ventryDrawing) postRunnable(drawRunnable, Math.max(Math.round(1000f / maxRefreshRate) - drawMs, 1L));')
    # Stop asking for redrawing the entire view tree when the initial sheen completes.
    source = once(source, '            private final CellFlickerDrawable cellFlickerDrawable',
        '''            private final long ventryShineUntil = android.os.SystemClock.uptimeMillis() + 1050L;
            private final CellFlickerDrawable cellFlickerDrawable''')
    return once(source, '''                AndroidUtilities.rectTmp.set(0, 0, getMeasuredWidth(), getMeasuredHeight());
                cellFlickerDrawable.draw(canvas, AndroidUtilities.rectTmp, getMeasuredHeight() / 2f, null);
                invalidate();''','''                if (ventryResumed && android.os.SystemClock.uptimeMillis() < ventryShineUntil
                        && (android.os.Build.VERSION.SDK_INT < 26 || android.animation.ValueAnimator.areAnimatorsEnabled())) {
                    AndroidUtilities.rectTmp.set(0, 0, getMeasuredWidth(), getMeasuredHeight());
                    cellFlickerDrawable.draw(canvas, AndroidUtilities.rectTmp, getMeasuredHeight() / 2f, null);
                    postInvalidateOnAnimation();
                }''')
