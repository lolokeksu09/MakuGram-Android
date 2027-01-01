# SPDX-License-Identifier: GPL-3.0-only
from pathlib import Path
import tempfile
import subprocess
import unittest

ROOT = Path(__file__).resolve().parents[1]
J = ROOT / 'src/org/telegram/ventrygram'
ACTION = (J/'VentryChatActions.java').read_text(encoding="utf-8")


class Chat32(unittest.TestCase):
    def test_activity_rules(self):
        rules = ACTION[ACTION.index('    static final class Rules'):ACTION.index('    private static int number(')]
        with tempfile.TemporaryDirectory() as work:
            (Path(work) / 'Test.java').write_text('import java.util.*; class Test {\n' + rules + """
    public static void main(String[] args) {
        long now = 2200000000L;
        assert Rules.activity(0,0,now);
        assert !Rules.activity(1,0,now);
        assert !Rules.activity(5,0,now);
        assert Rules.activity(1,now+1,now);
        assert Rules.activity(1,now-86399,now);
        assert !Rules.activity(1,now-86400,now);
        assert Rules.activity(2,now-86400,now);
        assert !Rules.activity(2,now-7*86400,now);
        assert Rules.activity(3,now-7*86400,now);
        assert !Rules.activity(3,now-30*86400,now);
        assert Rules.activity(4,now-30*86400,now);
        assert !Rules.activity(5,now-30*86400,now);
        assert Rules.activity(5,now-90*86400,now);
        assert !Rules.activity(6,now-90*86400,now);
    }
}""", encoding='utf-8')
            subprocess.run(['javac','--release','17','Test.java'], cwd=work, check=True)
            subprocess.run(['java','-ea','Test'], cwd=work, check=True)


    def test_inline_toggle_reserve_space_and_recycle(self):
        # Exercise the actual decoration with a deterministic UI queue and transport.
        inline = (J/'VentryInline.java').read_text(encoding="utf-8")
        src = """import java.util.*;
import java.util.function.*;
class Probe {
    static int dp(int value) { return value; }
    static class View {
        interface OnLayoutChangeListener {void onLayoutChange(View view,int a,int b,int c,int d,int e,int f,int g,int h);}
        interface OnAttachStateChangeListener {
            void onViewAttachedToWindow(View view); void onViewDetachedFromWindow(View view);
        }
        static class MeasureSpec {
            static final int EXACTLY=1, UNSPECIFIED=0;
            static int makeMeasureSpec(int size,int spec) { return size; }
        }
        static final int TEXT_DIRECTION_FIRST_STRONG=1;
        int getWidth(){return 350;} int getHeight(){return 640;}
        float getAlpha(){return 1;} float getY(){return 0;} float getTranslationX(){return 0;}
    }
    static class RecyclerView extends View {
        static class State {}
        static class ItemDecoration {
            public void getItemOffsets(Rect r, View c, RecyclerView p, State s){}
            public void onDraw(Canvas c, RecyclerView p, State s){}
        }
        void addOnLayoutChangeListener(OnLayoutChangeListener l){} void removeOnLayoutChangeListener(OnLayoutChangeListener l){}
        int reserved=51;
        RecyclerView getLayoutManager(){return this;} int getBottomDecorationHeight(View child){return reserved;}
        ItemDecoration overlay; Set<Runnable> timers=new HashSet<>();
        View child; int count; boolean computing;
        void addItemDecoration(ItemDecoration d){assert overlay==null;overlay=d;}
        void removeItemDecoration(ItemDecoration d){assert overlay==d;overlay=null;}
        Object getContext(){return this;} boolean isComputingLayout(){return computing;}
        void invalidateItemDecorations(){count++;}
        void addOnAttachStateChangeListener(Object o){} void removeOnAttachStateChangeListener(Object o){}
        void postDelayed(Runnable job,int t){timers.add(job);}
        void post(Runnable job){job.run();} void removeCallbacks(Runnable t){timers.remove(t);}
        boolean isAttachedToWindow(){return true;}
        int getChildCount(){return 1;} View getChildAt(int i){return child;}
    }
    static class Rect {int bottom;void setEmpty(){bottom=0;}}
    static class ChatMessageCell extends View {
        MessageObject m; Object getCurrentMessagesGroup(){return null;}
        MessageObject getMessageObject(){return m;} int getBackgroundDrawableLeft(){return 8;}
        @Override int getHeight(){return 50;}
    }
    static class Canvas {
        String rendered; int depth;
        void save(){depth++;} void translate(float x,float y){assert y>=50;}
        void restore(){depth--;}
    }
    static class TextView extends View {
        int width; Object value; TextView(Object c){}
        void setTextDirection(int i){} void setTextSize(int i){} void setPaddingRelative(int a,int b,int c,int d){}
        void setTextColor(int i){} void setBackground(Object o){} void setText(Object o){value=o;}
        void measure(int w,int h){width=w;} int getMeasuredHeight(){return 43;}
        void layout(int a,int b,int c,int d){assert c==width && d==43;}
        void draw(Canvas c){c.rendered=value.toString();}
        @Override int getWidth(){return width;} @Override int getHeight(){return 43;}
        boolean isLayoutRequested(){return false;}
    }
    static class Theme {
        static int key_windowBackgroundWhiteBlackText, key_windowBackgroundWhite, key_windowBackgroundWhiteBlueText;
        static int getColor(int i){return 0;}
    }
    static class TextUtils {
        static boolean equals(String a,String b){return Objects.equals(a,b);}
        static boolean isEmpty(String s){return s==null||s.isEmpty();}
    }
    static class Typeface {static int BOLD;}
    static class GradientDrawable {void setColor(int n){} void setCornerRadius(float f){}}
    static class SpannableString {
        String text; SpannableString(String s){text=s;}
        void setSpan(Object s,int a,int b,int f){}
        public String toString(){return text;}
    }
    static class StyleSpan {StyleSpan(int i){}}
    static class RelativeSizeSpan {RelativeSizeSpan(float f){}}
    static class ForegroundColorSpan {ForegroundColorSpan(int i){}}
    static class Spanned {static int SPAN_EXCLUSIVE_EXCLUSIVE;}
    static class SharedPreferences {
        interface OnSharedPreferenceChangeListener{void onChange(SharedPreferences p,String k);}
        OnSharedPreferenceChangeListener observer;
        void registerOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener v){observer=v;}
        void unregisterOnSharedPreferenceChangeListener(OnSharedPreferenceChangeListener v){assert observer==v;observer=null;}
    }
    static class MessageObject {
        int id; MessageObject(int i){id=i;} int getId(){return id;} long getDialogId(){return -9;}
        static class Source {int ttl,ttl_period,destroyTime,destroyTimeMillis,edit_date; String message="hello"; boolean noforwards;}
        Source messageOwner=new Source(); String messageText="hello"; boolean deleted,translated;
        boolean isOutOwner(){return false;}
    }
    static class SharedConfig {static boolean appLocked,isWaitingForPasscodeEnter;}
    static class UserConfig {static int selectedAccount=2;}
    static class BaseFragment {int getCurrentAccount(){return 2;} int getThemedColor(int c){return 1;}}
    static class Port120 {static long owner(int a){return 123;} static String tr(String a,String b){return b;}}
    static class VentryChatActions {
        static class Rules {static boolean privacyChanged(String k){return "hidden".equals(k);}}
    }
    static class VentryMessagePanel {
        static Consumer<String> response;
        static int cancelled;
        static Runnable request(int a,long p,int id,String lang,Consumer<String> done){
            assert a==2 && p==-9 && "ru".equals(lang);
            response=done; return ()->cancelled++;
        }
    }
""" + inline[inline.index('public final class VentryInline'):].replace('public final class','static final class') + """
    public static void main(String[] args) {
        RecyclerView list=new RecyclerView();
        SharedPreferences p=new SharedPreferences();
        ChatMessageCell cell=new ChatMessageCell();list.child=cell;
        MessageObject m=cell.m=new MessageObject(1);
        VentryInline panel=new VentryInline();
        Runnable toggle=()->{ assert panel.toggle(list,new BaseFragment(),m,p,"ru","Russian",()->true);};
        toggle.run();
        Consumer<String> stale=VentryMessagePanel.response;
        toggle.run();
        assert list.timers.size()==0 && VentryMessagePanel.cancelled==1;
        toggle.run();
        stale.accept("stale");
        VentryMessagePanel.response.accept("Привет");
        Rect rect=new Rect();
        panel.getItemOffsets(rect,cell,list,null);
        assert rect.bottom==51;
        Canvas canvas=new Canvas();
        list.reserved=0;
        panel.onDraw(canvas,list,null);
        assert canvas.rendered==null;
        list.reserved=51;
        panel.onDraw(canvas,list,null);
        assert canvas.rendered.endsWith("Привет") && canvas.depth==0 && "hello".equals(m.messageText);
        cell.m=new MessageObject(1);
        panel.getItemOffsets(rect,cell,list,null);
        assert rect.bottom==0;
        cell.m=m;
        UserConfig.selectedAccount=3;
        panel.getItemOffsets(rect,cell,list,null);
        assert rect.bottom==0;
        UserConfig.selectedAccount=2;
        m.messageOwner.edit_date++;
        panel.getItemOffsets(rect,cell,list,null);
        assert rect.bottom==0;
        toggle.run();
        assert list.timers.size()==1;
        panel.removed(List.of(1));
        assert list.timers.isEmpty();
        toggle.run();
        p.observer.onChange(p,"hidden");
        assert list.overlay==null && list.timers.isEmpty() && p.observer==null;
        for(int i=1;i<=10;i++) assert panel.toggle(list,new BaseFragment(),new MessageObject(i),p,"ru","Russian",()->true);
        assert list.timers.size()==8;
        panel.onViewDetachedFromWindow(list);
        assert list.timers.isEmpty() && list.overlay==null;
    }
}
"""
        with tempfile.TemporaryDirectory() as work:
            (Path(work) / 'Probe.java').write_text(src, encoding='utf-8')
            subprocess.run(['javac','--release','17','Probe.java'], cwd=work, check=True)
            subprocess.run(['java','-ea','Probe'], cwd=work, check=True)

    def test_inline_lifecycle_hooks(self):
        hook = (ROOT / 'scripts/chat_actions30.py').read_text()
        source = (J/'VentryInline.java').read_text()
        for token in ('ventryInline.removed(', 'ventryInline.clear()', 'ventryInline.remove(', 'return chatListView;'):
            self.assertIn(token,hook)
        for token in ('extends RecyclerView.ItemDecoration', 'getItemOffsets(', 'onDraw(',
                      'cell.getMessageObject()', 'message.messageOwner == source',
                      'Rules.privacyChanged(', 'removeCallbacks(', 'cancel.run()',
                      'isAttachedToWindow()', 'isComputingLayout()', 'text.draw(canvas)'):
            self.assertIn(token,source)
        self.assertNotIn('.edit().',source)
        self.assertNotIn('.messageText = ', source)
        self.assertIn('bridge.inline().toggle(',ACTION)
        self.assertIn('activity.getSystemService(Context.ACCESSIBILITY_SERVICE)',ACTION)

    def test_gestures_and_folders(self):
        self.assertIn('action >= 11 && action <= 17', ACTION)
        self.assertIn('case 7: folders()', ACTION)
        self.assertIn('row.last_message_date', ACTION)
        self.assertIn('rule.optInt(5, 0)', ACTION)
        self.assertIn('FOLDERS.equals(key) && item.length() == 6', ACTION)
        self.assertIn('rows.sort(', ACTION)

if __name__ == '__main__':
    unittest.main()
