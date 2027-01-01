"""Exercise the production opening wave with more than 12 visible messages."""
from pathlib import Path
import re
import subprocess

SOURCE = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java/app/exteraless/features/MessageMotion.java'


def test_open_wave_includes_every_visible_message(tmp_path):
    text = SOURCE.read_text()
    constants = '\n'.join(re.findall(r'private static final int CASCADE_\w+ = \d+;', text))
    start = text.index('private static boolean cascade(RecyclerView list)')
    end = text.index('\n    // ---', start)
    code = text[start:end]
    harness = '''import java.util.*;
public class CascadeTest {
    static final int SIDE_IN=0, SIDE_OUT=1;
    static class View {
        static final int VISIBLE=0;
        int bottom, top, visibility;
        View(int t, int b) {top=t;bottom=b;}
        int getVisibility(){return visibility;}
        int getBottom(){return bottom;}
        int getTop(){return top;}
    }
    static class Message {boolean out; Message(boolean o){out=o;} boolean isOutOwner(){return out;}}
    static class ChatMessageCell extends View {
        Message msg;
        ChatMessageCell(int t,int b,boolean out){super(t,b);msg=new Message(out);}
        Message getMessageObject(){return msg;}
    }
    static class RecyclerView {
        ArrayList<View> children=new ArrayList<>();
        int getHeight(){return 1000;}
        int getChildCount(){return children.size();}
        View getChildAt(int i){return children.get(i);}
    }
    static final ArrayList<ChatMessageCell> played=new ArrayList<>();
    static final ArrayList<Long> delays=new ArrayList<>();
    static int style(int side){return side+1;}
    static int speed(int side){return side;}
    static void play(ChatMessageCell c,int style,int speed,long delay,boolean out){
        assert style==(out?2:1) && speed==(out?1:0);
        assert !played.contains(c);
        played.add(c);delays.add(delay);
    }
    // CONSTANTS
    // CASCADE
    static void check(int count){
        RecyclerView list=new RecyclerView();
        played.clear();delays.clear();
        for(int i=0;i<count;i++)list.children.add(new ChatMessageCell(i*20,i*20+20,i%2==0));
        list.children.add(new View(0,20));
        list.children.add(new ChatMessageCell(-40,0,false));
        list.children.add(new ChatMessageCell(1000,1040,true));
        ChatMessageCell hidden=new ChatMessageCell(20,40,true);hidden.visibility=4;list.children.add(hidden);
        ChatMessageCell unbound=new ChatMessageCell(50,60,false);unbound.msg=null;list.children.add(unbound);
        assert cascade(list)==(count>0);
        assert played.size()==count : "Missing messages: "+played.size()+"/"+count;
        for(int i=0;i<count;i++){
            assert played.get(i)==list.children.get(count-1-i);
            assert delays.get(i)==(long)Math.min((count-1)*35,385)*i/Math.max(1,count-1);
        }
    }
    public static void main(String[] args){for(int count:new int[]{0,1,6,12,14,24,40})check(count);}
}'''
    java = tmp_path / 'CascadeTest.java'
    java.write_text(harness.replace('// CONSTANTS', constants).replace('// CASCADE', code))
    subprocess.run(['javac', '-d', str(tmp_path), str(java)], check=True)
    subprocess.run(['java', '-ea', '-cp', str(tmp_path), 'CascadeTest'], check=True)
