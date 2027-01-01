"""One native pager for VentryGram. The exact upstream blob is pinned in features120.EXTRA."""
from features120 import once


def section(source, start, end, body=''):
    if source.count(start) != 1 or source.count(end, source.index(start) + len(start)) < 1:
        raise ValueError(f'IntroActivity anchors changed: {start}..{end}')
    i = source.index(start)
    j = source.index(end, i + len(start))
    return source[:i] + body + source[j:]


def intro(source):
    source = once(source, 'import org.telegram.messenger.Intro;', 'import org.telegram.ventrygram.VentryWelcome;')
    source = once(source, 'import android.view.TextureView;', 'import android.widget.ImageView;')
    source = section(source, 'import javax.microedition.khronos.egl.EGL10;', 'public class IntroActivity')
    source = once(source, 'ICON_WIDTH_DP = 200, ICON_HEIGHT_DP', 'ICON_HEIGHT_DP')
    source = once(source, '    private FrameLayout frameLayout2;\n', '')
    source = section(source, '    private int lastPage', '    private LocaleController.LocaleInfo', '''    private boolean justCreated, startPressed, ventryResumed;
    private VentryWelcome[] pages;

''')
    source = section(source, '        titles = new CharSequence[]{', '        return true;\n    }\n\n    @Override\n    public View createView')
    source = section(source, '        logoDrawable = context.', '        actionBar.setAddToContainer', '''        pages = VentryWelcome.pages("ru".equals(LocaleController.getInstance().getCurrentLocale().getLanguage()),
                LocaleController.isRTL);
''')
    source = section(source, '                frameLayout2.layout(', '                y += dp(ICON_HEIGHT_DP);')
    source = section(source, '        frameLayout2 = new FrameLayout(context);', '        viewPager = new ViewPager(context);')
    source = section(source, '        viewPager.addOnPageChangeListener(', '        startMessagingButtonBackground = new GradientDrawable', '''        viewPager.addOnPageChangeListener(new ViewPager.SimpleOnPageChangeListener() {
            @Override
            public void onPageScrolled(int position, float offset, int pixels) {
                bottomPages.setPageOffset(position, offset);
            }
        });

''')
    source = once(source, 'new BottomPagesView(context, viewPager, 6);', 'new BottomPagesView(context, viewPager, pages.length);')
    source = once(source, 'LayoutHelper.createFrame(66, 5,', 'LayoutHelper.createFrame(5 + (pages.length - 1) * 11, 5,')
    source = section(source, '            if (LocaleController.isRTL) {', '            justCreated = false;',
                     '            viewPager.setCurrentItem(LocaleController.isRTL ? pages.length - 1 : 0, false);\n')
    source = once(source, '        AndroidUtilities.cancelRunOnUIThread(reloadGlTexturesRunnable);\n        NotificationCenter',
                  '        NotificationCenter')
    source = once(source, 'return titles.length;', 'return pages.length;')
    source = once(source, '            TextView headerTextView = new TextView(container.getContext());', '''            VentryWelcome page = pages[position];
            ImageView image = new ImageView(container.getContext());
            image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            image.setImageResource(page.image);
            TextView headerTextView = new TextView(container.getContext());''')
    source = once(source, '                    int y = (oneFourth * 3 - dp(275)) / 2;\n                    y += dp(ICON_HEIGHT_DP);',
                  '''                    int y = (oneFourth * 3 - dp(275)) / 2;
                    int iconLeft = (right - left - image.getMeasuredWidth()) / 2;
                    int iconTop = y + (dp(ICON_HEIGHT_DP) - image.getMeasuredHeight()) / 2;
                    image.layout(iconLeft, iconTop, iconLeft + image.getMeasuredWidth(), iconTop + image.getMeasuredHeight());
                    y += dp(ICON_HEIGHT_DP);''')
    anchor = '            ThemeBind.textColor(headerTextView, Theme.key_windowBackgroundWhiteBlackText);'
    source = once(source, anchor, '''            frameLayout.addView(image, LayoutHelper.createFrame(134, 134, Gravity.CENTER));
            if (page.image == R.drawable.ventry_mark &&
                    (android.os.Build.VERSION.SDK_INT < 26 || android.animation.ValueAnimator.areAnimatorsEnabled())) {
                image.setScaleX(.83f);
                image.setScaleY(.83f);
                image.animate().scaleX(1f).scaleY(1f).setDuration(380)
                        .setInterpolator(new android.view.animation.DecelerateInterpolator()).start();
            }
''' + anchor)
    source = once(source, 'headerTextView.setText(titles[position]);', 'headerTextView.setText(page.title);')
    source = once(source, 'messageTextView.setText(AndroidUtilities.replaceTags(messages[position]));',
                  'messageTextView.setText(page.message);')
    source = once(source, '            currentViewPagerPage = position;\n', '')
    # No GL renderer, texture lifecycle, or theme-dependent texture uploads are needed.
    source = section(source, '    public class EGLThread extends DispatchQueue', '    @Override\n    public ArrayList<ThemeDescription>')
    source = section(source, '        startMessagingButtonBackground.setColors(new int[]{getThemedColor', '        fragmentView.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));\n        switchLanguageTextView',
                     '        startMessagingButtonBackground.setColors(new int[]{0xff234bd6, 0xff4860dd});\n')
    source = section(source, '        glTexturesColor = Theme.getColor(Theme.key_windowBackgroundWhite);\n        if (fromTheme)',
                     '            for (int i = 0; i < viewPager.getChildCount(); i++) {\n                View ch',
                     '        if (fromTheme) {\n')
    source = section(source, '        } else Intro.setBackgroundColor(', '    @Override\n    public void onThemeColorsChanged()', '''        }
    }

    private int lastDarkThemeColor;

''')
    source = section(source, '            final int buttonColor1 = getThemedColor', '            fragmentView.setBackgroundColor(Theme.getColor(Theme.key_windowBackgroundWhite));\n            if (switchLanguageTextView')
    source = section(source, '            if (eglThread != null && glTexturesColor', '    @Override\n    public boolean isLightStatusBar()', '''        } catch (Exception e) {
            FileLog.e(e);
        }
    }

''')
    for key in ('EGLThread', 'TextureView', 'Intro.', 'R.string.Page', 'telegram_logo', 'frameLayout2', 'glTexturesColor'):
        if key in source:
            raise ValueError('Stale welcome code: ' + key)
    source = once(source, '        super.onResume();', '        super.onResume();\n        ventryResumed = true;')
    source = once(source, '        super.onPause();', '        ventryResumed = false;\n        super.onPause();')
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
