# SPDX-License-Identifier: GPL-3.0-only
from pathlib import Path
import tempfile
import subprocess
import unittest

SRC = Path(__file__).resolve().parents[1] / 'src/org/telegram/ventrygram'


class EditorReady36(unittest.TestCase):
    def test_submit_first_visible_frame_before_posted_show_callback(self):
        # Android posts the OnShow message. The positive button created with
        # a null callback otherwise dismisses the form without running commit.
        source = (SRC / 'VentryChatActions.java').read_text()
        body = source[source.index('    private void editor('):source.index('    private void templates()')]
        java = '''import java.util.function.Consumer;
class EditorProbe {
    static class LinearLayout {View getParent(){return new View();}}
    static class View {
        Runnable action;
        void setOnClickListener(Consumer<View> click){action=()->click.accept(this);}
    }
    static class AlertDialog {
        final static int BUTTON_POSITIVE=1;
        View button=new View();
        boolean visible;
        Runnable pending;
        static class Builder {
            Builder setView(View v){return this;}
            Builder setPositiveButton(String label,Object cb){return this;}
            AlertDialog create(){return new AlertDialog();}
        }
        void setOnShowListener(Consumer<AlertDialog> callback){pending=()->callback.accept(this);}
        void dismiss(){visible=false;}
        boolean isShowing(){return visible;}
        View getButton(int id){assert visible;return button;}
    }
    boolean valid=true, show=true;
    AlertDialog current;
    int commits;
    String tr(String ru,String en){return ru;}
    boolean valid(){return valid;}
    void showPrivate(AlertDialog d){
        current=d;
        if(!show)return;
        d.visible=true;
        d.button.action=d::dismiss;
    }
''' + body + '''
    void verify(boolean delayed) {
        editor(new AlertDialog.Builder(),new LinearLayout(),()->++commits==2);
        if(!delayed && current.pending!=null)current.pending.run();
        current.button.action.run();
        assert current.visible && commits==1:"validation must run before dismiss";
        if(delayed && current.pending!=null)current.pending.run();
        current.button.action.run();
        assert !current.visible && commits==2;
        editor(new AlertDialog.Builder(),new LinearLayout(),()->++commits==3);
        valid=false;
        current.button.action.run();
        assert !current.visible && commits==2:"stale account";
        valid=true;
        show=false;
        editor(new AlertDialog.Builder(),new LinearLayout(),()->++commits==3);
        assert !current.visible && commits==2;
    }
    public static void main(String[] args) {
        new EditorProbe().verify(true);
        new EditorProbe().verify(false);
    }
}'''
        with tempfile.TemporaryDirectory() as work:
            path = Path(work) / 'EditorProbe.java'
            path.write_text(java, encoding='utf-8')
            subprocess.run(['javac','--release','17','-d',work,path],check=True)
            subprocess.run(['java','-ea','-cp',work,'EditorProbe'],check=True)

if __name__ == '__main__':
    unittest.main()
