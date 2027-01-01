"""Drive the real numeric/HSV draft callbacks with synthetic rapid input."""
from pathlib import Path
import re
import shutil
import subprocess

import pytest

from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main/java/app/exteraless"


@pytest.fixture(scope="module")
def compiled(tmp_path_factory):
    if not shutil.which("javac") or not shutil.which("java"):
        pytest.skip("JDK required")
    root = tmp_path_factory.mktemp("dock-preview-cadence")
    source = (JAVA / "settings/FloatingDockSettingsActivity.java").read_text()
    config = (JAVA / "appearance/FloatingDockConfig.java").read_text()
    helper = (java_block(source, "private static final class PreviewUpdateThrottle")
              if "private static final class PreviewUpdateThrottle" in source else "")
    validate = java_block(source, "private static boolean validNumber(")
    parse_hex = re.search(r"private static final Pattern HEX = [^;]+;", config).group() + java_block(config, "public static Integer parseHex(")

    def callbacks(method, watcher, marker):
        section = java_block(source, method)
        update = java_block(section, "Runnable update = () -> {")
        rest = section[section.index(update) + len(update) + 1:]
        declaration = rest[:rest.index(marker)]
        after = java_block(section, watcher)
        cleanup = re.search(r"showDialog\(dialog, dismissed -> (.*)\);", section).group(1).strip()
        if cleanup.startswith("{"):
            cleanup = cleanup[1:-1]
        else:
            cleanup += ";"
        return update + ";\n" + declaration + "\n" + after + "\nvoid dismiss(){" + cleanup + "}"

    numeric = callbacks("private void showInput(", "public void afterTextChanged(Editable value)", "if (slider != null)")
    color = callbacks("private void editColor(", "public void afterTextChanged(Editable text)", "String[] labels")
    probe = root / "DockCadenceProbe.java"
    probe.write_text(r'''
import java.util.*;
import java.util.regex.*;

class DockCadenceProbe {
    static long now;
    static int dp(int n){return n;}
    static class Editable {
        final String text;
        Editable(String s){text=s;}
        public String toString(){return text;}
    }
    static class Edit {
        String text="";
        Editable getText(){return new Editable(text);}
    }
    record Task(Runnable action,long deadline) {}
    static class View {
        Task pending, awaitingAttach;
        boolean attached=true;
        boolean isAttachedToWindow(){return attached;}
        void detach(){attached=false;}
        void attach(){
            attached=true;
            if(awaitingAttach!=null){
                Task queued=awaitingAttach;
                awaitingAttach=null;
                postDelayed(queued.action(),queued.deadline());
            }
        }
        boolean postDelayed(Runnable action,long delay){
            // View uses its Handler when attached; otherwise it queues the relative delay for attach.
            if(pending!=null || awaitingAttach!=null)throw new AssertionError("multiple pending draft callbacks");
            if(attached)pending=new Task(action,now+delay);
            else awaitingAttach=new Task(action,delay);
            return true;
        }
        void removeCallbacks(Runnable action){
            if(attached && pending!=null && pending.action()==action)pending=null;
            if(awaitingAttach!=null && awaitingAttach.action()==action)awaitingAttach=null;
        }
        void advance(long time){
            if(pending!=null && pending.deadline()<=time){
                now=Math.max(now,pending.deadline());
                Runnable task=pending.action();
                pending=null;
                task.run();
            }
            now=time;
        }
    }
    static class NativeDockPreview extends View {
        List<Object> drafts=new ArrayList<>();
        List<Long> timestamps=new ArrayList<>();
        void setDraft(Map<String,Object> value){
            drafts.add(value.values().iterator().next());
            timestamps.add(now);
        }
    }
    static class SeekBar {void setProgress(int n){}}
    static class Row {String key;Row(String k){key=k;}}
    static class Sample {void setBackground(Object o){}}
    static class FloatingDockStyle {static Object pill(int c,int dp){return null;}}
    static class Color {static void colorToHSV(int c,float[] hsv){}}
    static class FloatingDockConfig {
''' + parse_hex + r'''
    }
''' + validate + "\n" + helper + r'''
    interface Editor {
        NativeDockPreview preview();
        void input(String value);
        void dismiss();
    }
    static class NumericEditor implements Editor {
        final Row r=new Row("height_dp");
        final int[] limits={0,160};
        final Edit edit=new Edit();
        final NativeDockPreview preview=new NativeDockPreview();
        final SeekBar slider=new SeekBar();
        public NativeDockPreview preview(){return preview;}
        public void input(String value){edit.text=value;afterTextChanged(edit.getText());}
''' + numeric.replace("void dismiss()", "public void dismiss()") + r'''
    }
    static class ColorEditor implements Editor {
        final Row row=new Row("background_color");
        final Edit hex=new Edit();
        final NativeDockPreview live=new NativeDockPreview();
        final Sample sample=new Sample();
        boolean[] writing={true};
        float[] hsv={0,0,0};
        SeekBar[] sliders={new SeekBar(),new SeekBar(),new SeekBar()};
        public NativeDockPreview preview(){return live;}
        public void input(String value){hex.text=value;afterTextChanged(hex.getText());}
''' + color.replace("void dismiss()", "public void dismiss()") + r'''
    }
    static void check(boolean yes,String label){if(!yes)throw new AssertionError(label);}
    static String value(boolean color,int i){return color?String.format("#%06x",0x112200+i):Integer.toString(40+i);}
    static Object expected(boolean color,int i){return color?value(true,i):Integer.valueOf(40+i);}
    static void scenario(boolean color,String mode){
        now=0;
        Editor editor=color?new ColorEditor():new NumericEditor();
        NativeDockPreview preview=editor.preview();
        switch(mode){
        case "drag":
            for(int i=0;i<61;i++){
                preview.advance(i*16);
                editor.input(value(color,i));
            }
            check(preview.drafts.size()>=8 && preview.drafts.size()<=10,
                    "continuous drag preview updates="+preview.drafts.size()+", expected bounded live cadence");
            preview.advance(1100);
            check(preview.drafts.get(preview.drafts.size()-1).equals(expected(color,60)),"latest draft not delivered");
            for(int i=1;i<preview.timestamps.size();i++)
                check(preview.timestamps.get(i)-preview.timestamps.get(i-1)>=100,"update cadence too expensive");
            check(preview.pending==null,"trailing callback did not settle");
            break;
        case "burst":
            editor.input(value(color,0));
            preview.advance(20);
            editor.input(value(color,1));
            preview.advance(99);
            editor.input(value(color,2));
            preview.advance(100);
            check(preview.drafts.equals(List.of(expected(color,2))),"latest burst did not render by initial deadline");
            break;
        case "invalid":
            editor.input(value(color,1));
            preview.advance(80);
            editor.input(color?"#not-color":"12");
            preview.advance(200);
            check(preview.drafts.isEmpty(),"invalid draft rendered");
            editor.input(value(color,3));
            preview.advance(320);
            check(preview.drafts.equals(List.of(expected(color,3))),"valid draft after invalid input not rendered");
            break;
        case "dismiss":
            editor.input(value(color,3));
            preview.advance(50);
            editor.dismiss();
            preview.advance(500);
            check(preview.drafts.isEmpty() && preview.pending==null,"dismissal left a pending render");
            editor.input(value(color,4));
            preview.advance(700);
            check(preview.drafts.isEmpty() && preview.pending==null,"dismissed editor accepted new render");
            break;
        case "dismiss-race":
            editor.input(value(color,1));
            // The UI thread was busy past the deadline. The window detaches before
            // the pending Handler task and the later OnDismiss message can execute.
            now=150;
            preview.detach();
            preview.advance(150);
            check(preview.drafts.isEmpty(),"due draft rendered on detached view before OnDismiss");
            check(preview.pending==null,"detached retry kept an active Handler callback");
            editor.dismiss();
            check(preview.pending==null && preview.awaitingAttach==null,"OnDismiss did not remove the parked retry");
            preview.attach();
            preview.advance(500);
            check(preview.drafts.isEmpty() && preview.pending==null && preview.awaitingAttach==null,
                    "dismissed draft survived reattachment");
            break;
        case "before-attach":
            preview.detach();
            editor.input(value(color,1));
            preview.advance(200);
            editor.input(value(color,2));
            check(preview.drafts.isEmpty() && preview.pending==null,"pre-attach draft ran without an attached View");
            preview.attach();
            preview.advance(299);
            check(preview.drafts.isEmpty(),"pre-attach delay was not retained");
            preview.advance(300);
            check(preview.drafts.equals(List.of(expected(color,2))),"latest pre-attach draft lost");
            preview.advance(600);
            check(preview.drafts.size()==1 && preview.pending==null && preview.awaitingAttach==null,"pre-attach draft ran twice");
            break;
        case "dismiss-before-attach":
            preview.detach();
            editor.input(value(color,1));
            check(preview.pending==null && preview.awaitingAttach!=null,"initial draft not parked");
            editor.dismiss();
            check(preview.pending==null && preview.awaitingAttach==null,"dismissal did not remove initial queued draft");
            preview.attach();
            preview.advance(500);
            check(preview.drafts.isEmpty(),"closed initially detached editor rendered");
            break;
        case "dismiss-before-due-detached":
            editor.input(value(color,1));
            preview.advance(50);
            preview.detach();
            editor.dismiss();
            // The old Handler callback can still be dispatched; the closed guard must not retry.
            preview.advance(150);
            check(preview.drafts.isEmpty() && preview.pending==null && preview.awaitingAttach==null,
                    "closed detached callback ran or retried");
            break;
        case "detach-then-reattach":
            editor.input(value(color,1));
            preview.advance(50);
            editor.input(value(color,2));
            preview.detach();
            preview.advance(150);
            check(preview.drafts.isEmpty(),"detached open preview rendered");
            preview.advance(300);
            check(preview.drafts.isEmpty() && preview.pending==null,"detached view kept running Handler callbacks");
            preview.attach();
            preview.advance(399);
            check(preview.drafts.isEmpty(),"reattached view rendered before the retained delay");
            preview.advance(400);
            check(preview.drafts.equals(List.of(expected(color,2))),"open reattached preview lost latest valid draft");
            preview.advance(700);
            check(preview.drafts.size()==1 && preview.pending==null && preview.awaitingAttach==null,
                    "reattached view rendered same pending draft more than once");
            break;
        case "reattach-before-deadline":
            editor.input(value(color,1));
            preview.advance(50);
            preview.detach();
            editor.input(value(color,2));
            preview.advance(90);
            preview.attach();
            preview.advance(100);
            check(preview.drafts.equals(List.of(expected(color,2))),"valid reattached view missed original deadline");
            break;
        default:throw new AssertionError(mode);
        }
    }
    public static void main(String[] args){scenario(args[0].equals("color"),args[1]);}
}
''', encoding="utf-8")
    subprocess.run(["javac", "-encoding", "UTF-8", "-d", str(root), str(probe)], check=True)
    return root


@pytest.mark.parametrize("kind", ["numeric", "color"])
@pytest.mark.parametrize("scenario", [
    "drag", "burst", "invalid", "dismiss", "dismiss-race", "before-attach",
    "dismiss-before-attach", "dismiss-before-due-detached",
    "detach-then-reattach", "reattach-before-deadline",
])
def test_dock_preview_cadence(compiled, kind, scenario):
    subprocess.run(["java", "-cp", str(compiled), "DockCadenceProbe", kind, scenario], check=True)
