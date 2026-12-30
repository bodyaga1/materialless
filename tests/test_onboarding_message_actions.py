"""Wizard menu choices stage locally, validate strictly, and commit only changed native flags."""
from pathlib import Path
import re
import subprocess
from xml.etree import ElementTree
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main"
PANEL = ROOT / "java/app/exteraless/onboarding/OnboardingMessageActionsPanel.java"

def test_staged_state_and_checked_apply(tmp_path):
    source = PANEL.read_text()
    choice = java_block(source, "private record Choice(")
    parse = java_block(source, "private static Choice parse(")
    save = java_block(source, "static boolean save(")
    capture = java_block(source, "static String capture(")
    java = tmp_path / "MenuActions.java"
    java.write_text("""import java.util.*;
    class MenuActions {
      static final int ALLOWED_MASK=(1<<27)-1;
      enum MessageSwipeAction {REACTION, REPLY, COPY, FORWARD, EDIT, SAVE, REPEAT, DELETE, TRANSLATE;
        static List<MessageSwipeAction> enabled(){return List.of(REPLY,COPY);}
      }
      static class org {static class telegram {static class messenger {static class FileLog {static void e(Exception e){}}}}}
      static class ConfigItem {
          boolean value, fails; int writes; String str="";
          boolean Bool(){return value;}
          boolean setConfigBoolChecked(boolean v){writes++;value=v;return !fails;}
          boolean setConfigStringChecked(String v){writes++;str=v;return !fails;}
      }
      static ConfigItem[] configs = new ConfigItem[27];
      static ConfigItem[] items(){return configs;}
      static class ChatsConfig {static ConfigItem messageSwipeActions=new ConfigItem();}
    """ + choice+parse+save+capture+"""
      public static void main(String[] args) {
        for(int i=0;i<27;i++) configs[i]=new ConfigItem();
        configs[0].value=true; configs[26].value=true;
        String old=capture();
        assert old.equals("1:67108865:REPLY,COPY");
        assert parse(old).encode().equals(old);
        for(String invalid:new String[]{null,"","0:0:","1:-1:","1:134217728:","1:1:REPLY,REPLY","1:1:FOO",
            "1:01:","1:+1:","1:1:REPLY,","1:1:REPLY::"}) {
          assert parse(invalid)==null;
          assert !save(old,invalid);
        }
        assert save(old,old);
        for(ConfigItem c:configs) assert c.writes==0;
        assert ChatsConfig.messageSwipeActions.writes==0;
        String selected=parse(old).flip(1).encode().replace("REPLY,COPY","COPY,FORWARD,REPLY");
        assert save(old,selected);
        assert configs[1].value && configs[1].writes==1;
        assert configs[0].writes==0 && configs[26].writes==0;
        assert ChatsConfig.messageSwipeActions.str.equals("COPY,FORWARD,REPLY");
        assert ChatsConfig.messageSwipeActions.writes==1;
        configs[1].fails=true;
        assert !save(old,selected);
      }
    }""")
    subprocess.run(["javac", "-d", str(tmp_path), str(java)], check=True)
    subprocess.run(["java", "-ea", "-cp", str(tmp_path), "MenuActions"], check=True)

def test_native_options_and_sandbox_preview():
    s = PANEL.read_text()
    menu = (ROOT / "java/app/exteraless/settings/OpenExteraChatsActivity.java").read_text()
    names = re.findall(r"(?:NaConfig.INSTANCE\.|NekoConfig\.)(\w+)(?:\(\))?\.setConfigBool\(enable\)", java_block(menu, "private void toggleAllMessageMenu()"))
    assert len(names) == 24
    options = java_block(s, "private static ConfigItem[] items()")
    assert all(name in options for name in names)
    assert "getGroupedMessageMenu()" in options and "ChatsConfig.messageSwipeLoop" in options
    assert "onSelect.accept(choice.encode())" in s and "swipe.refresh(choice.order, choice.on(LOOP), choice.on(REVERSED))" in s
    assert "setConfigBoolChecked" not in java_block(s, "void refresh()")
    assert "setConfigStringChecked" not in java_block(s, "void refresh()")
    assert "processSelectedOption" not in s and "sendMessage" not in s
    assert "optional.setVisibility(optionalExpanded ? VISIBLE : GONE)" in s
    assert "swipeRows.setVisibility(swipeExpanded ? VISIBLE : GONE)" in s
    assert "List.of(MessageSwipeAction.REPLY, MessageSwipeAction.COPY, MessageSwipeAction.FORWARD)" in s
    preview = (ROOT/"java/app/exteraless/chats/MessageSwipePreview.java").read_text()
    assert "actions = List.copyOf(stagedActions)" in preview
    for locale in ("values", "values-ru-rRU"):
        keys = {item.attrib["name"] for item in ElementTree.parse(ROOT/"res"/locale/"strings_oe_onboarding_actions.xml").getroot()}
        assert set(re.findall(r"R\.string\.(OBActions\w+)", s)) <= keys
