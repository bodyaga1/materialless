"""Production settings persistence/ordering and real Materialless settings entry point."""
from pathlib import Path
import re
import shutil
import subprocess
from xml.etree import ElementTree

import pytest
from java_source import java_block

MAIN = Path(__file__).resolve().parents[1] / "TMessagesProj/src/main"
CHAT = MAIN / "java/app/exteraless/chats"
SETTINGS = MAIN / "java/app/exteraless/settings"


def test_action_model_and_reorder_snapshot(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    model = CHAT / "MessageSwipeAction.java"
    model_text = model.read_text()
    activity = (SETTINGS / "MessageSwipeSettingsActivity.java").read_text()
    generated = tmp_path / "org/telegram/messenger/R.java"
    generated.parent.mkdir(parents=True)
    symbols = []
    for kind in ("string", "drawable"):
        values = sorted(set(re.findall(rf"\bR\.{kind}\.([A-Za-z0-9_]+)", model_text)))
        symbols.append("public static class " + kind + " {" + "".join(
            f"public static final int {value}={i + 1};" for i, value in enumerate(values)) + "}")
    generated.write_text("package org.telegram.messenger;public class R{" + "".join(symbols) + "}")
    fake = tmp_path / "app/exteraless/chats/ChatsConfig.java"
    fake.parent.mkdir(parents=True)
    fake.write_text("""
package app.exteraless.chats;
public final class ChatsConfig {
    public static final Config messageSwipeActions=new Config(""),messageSwipeLoop=new Config(false),
        messageSwipeReversed=new Config(false);
    static class Config {
        Object value;Config(Object initial){value=initial;}
        void setConfigString(String v){value=v;}void setConfigBool(boolean v){value=v;}
    }
    static void ensureLoaded(){}
}
""")
    reorder = java_block(activity, "private void saveOrder(")
    from_id = java_block(activity, "private static MessageSwipeAction fromId(")
    harness = tmp_path / "app/exteraless/chats/SwipeSettingsProbe.java"
    harness.write_text("""
package app.exteraless.chats;
import java.util.*;
import static app.exteraless.chats.MessageSwipeAction.*;
class SwipeSettingsProbe {
    static final int ACTION_BASE=100;
    int enabledSection=0;
    List<MessageSwipeAction> dragStart;
    static class UItem {int id;UItem(int id){this.id=id;}}
""" + reorder + from_id + """
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    static ArrayList<UItem> rows(MessageSwipeAction... actions){
        ArrayList<UItem> rows=new ArrayList<>();
        for(MessageSwipeAction action:actions)rows.add(new UItem(ACTION_BASE+action.ordinal()));
        return rows;
    }
    public static void main(String[] args) {
        check(enabled().isEmpty()&&!loop()&&!reversed(),"fresh install retains swipe-to-reply");
        check(recommended().equals(List.of(REPLY,COPY,EDIT,REPEAT,DELETE)),"explicit recommended setup");
        setEnabled(recommended());
        check(enabled().equals(recommended()),"round trip");
        check(ChatsConfig.messageSwipeActions.value.equals("REPLY,COPY,EDIT,REPEAT,DELETE"),"stable persisted names");
        setLoop(true);setReversed(true);
        check(loop()&&reversed()&&enabled().equals(recommended()),"independent typed flags");
        setEnabled(List.of(REPLY,COPY,REPLY));
        check(enabled().equals(recommended()),"refuse duplicate order rather than overwrite existing");
        setEnabled(Arrays.asList(REPLY,null));
        check(enabled().equals(recommended()),"refuse null action");
        SwipeSettingsProbe activity=new SwipeSettingsProbe();
        setEnabled(List.of(REPLY,COPY,EDIT));
        activity.dragStart=enabled();
        activity.saveOrder(0,rows(EDIT,REPLY,COPY));
        check(enabled().equals(List.of(EDIT,REPLY,COPY)),"save same action set in new order");
        activity.dragStart=enabled();
        activity.saveOrder(0,rows(REPLY));
        check(enabled().equals(List.of(EDIT,REPLY,COPY)),"partial drag callback cannot disable");
        activity.saveOrder(0,rows(EDIT,DELETE,COPY));
        check(enabled().equals(List.of(EDIT,REPLY,COPY)),"drag cannot silently enable delete");
        activity.saveOrder(1,rows(REPLY,EDIT,COPY));
        check(enabled().equals(List.of(EDIT,REPLY,COPY)),"disabled section not reorderable");
        setEnabled(List.of(COPY,EDIT,REPLY));
        activity.saveOrder(0,rows(REPLY,COPY,EDIT));
        check(enabled().equals(List.of(COPY,EDIT,REPLY)),"external update wins over stale drag");
        for(Object malformed:new Object[]{null,123,"bad","REPLY,DELETE,","REPLY,,DELETE",
                "REPLY,REPLY","REPLY,FUTURE"," ".repeat(129)}) {
            ChatsConfig.messageSwipeActions.value=malformed;
            check(enabled().isEmpty(),"malformed restore must use stock reply: "+malformed);
        }
        ChatsConfig.messageSwipeLoop.value="true";
        ChatsConfig.messageSwipeReversed.value=3;
        check(!loop()&&!reversed(),"malformed flags fail closed");
        setEnabled(List.of(TRANSLATE,REACTION,FORWARD,SAVE,DELETE,EDIT,REPEAT,COPY,REPLY));
        check(enabled().size()==MessageSwipeAction.values().length,"all supported actions round trip");
        setEnabled(List.of());
        check(enabled().isEmpty(),"disable all restores stock reply");
    }
}
""")
    subprocess.run([javac, "-d", str(tmp_path), str(generated), str(fake), str(model), str(harness)],
                   check=True, timeout=30)
    subprocess.run([java, "-cp", str(tmp_path), "app.exteraless.chats.SwipeSettingsProbe"],
                   check=True, timeout=30)


def test_swipe_editor_entry_point_translation_and_preview():
    activity = (SETTINGS / "OpenExteraChatsActivity.java").read_text()
    assert "addGestureRows();" in java_block(activity, "private void updateChatRows()")
    rows = java_block(activity, "private void addGestureRows()")
    assert rows.index('addRow("doubleTapIncoming")') < rows.index('addRow("doubleTapOutgoing")')
    assert rows.index('addRow("doubleTapOutgoing")') < rows.index('addRow("swipeActions", "OEChatsSwipeActions")')
    assert rows.index('addRow("swipeActions", "OEChatsSwipeActions")') < rows.index('doubleTapDividerRow = addRow()')
    click = java_block(activity, "protected void onItemClick(")
    assert "position == doubleTapIncomingRow" in click and "position == doubleTapOutgoingRow" in click
    assert "position == swipeActionsRow" in click and "presentFragment(new MessageSwipeSettingsActivity(getResourceProvider()))" in click
    assert "R.string.OEChatsGestures" in activity
    editor = (SETTINGS / "MessageSwipeSettingsActivity.java").read_text()
    assert "setSettingsSections()" in editor
    assert "reorderSectionStart()" in editor and "setReorderClampToSection(true)" in editor
    assert "showMoveMenu(action)" in editor and "perform" not in java_block(editor, "private void saveOrder(")
    preview = (CHAT / "MessageSwipePreview.java").read_text()
    assert "helper.start(actions, loop, reversed, center())" in preview
    assert "helper.update(slide, event.getX(), event.getY())" in preview
    assert "helper.draw(canvas, slide, false, center(), bubble.getX() + bubble.getWidth(), 0, getHeight())" in preview
    play = java_block(preview, "void play()")
    assert "helper.advanceDemoStep()" in play  # explicit demo timeline, not synthetic off-screen motion
    assert all(call.endswith(", false);") for call in play.splitlines() if "helper.update(" in call)
    # The preview can't execute actions against chats, accounts, the clipboard or the network.
    assert not any(token in preview for token in ("ChatActivity", "MessagesController", "SendMessagesHelper", "addToClipboard", "deleteMessages"))
    config = (MAIN / "kotlin/app/exteraless/chats/ChatsConfig.kt").read_text()
    assert 'addConfig("OEChatsSwipeActions", ConfigItem.configTypeString, "")' in config
    assert 'addConfig("OEChatsSwipeActionsLoop", ConfigItem.configTypeBool, false)' in config
    assert 'addConfig("OEChatsSwipeActionsReversed", ConfigItem.configTypeBool, false)' in config
    assert "configs.associate" in config and "for (item in configs)" in java_block(config, "fun reset()")
    translations = []
    for locale in ("values", "values-ru-rRU"):
        resources = MAIN / "res" / locale / "strings_oe_swipe_actions.xml"
        translations.append({item.attrib["name"]: item.text for item in ElementTree.parse(resources).getroot()})
    assert translations[0].keys() == translations[1].keys()
    assert translations[1]["OEChatsSwipeActions"] == "Действия свайпом"
    required = {"OEChatsGestures", "OEChatsSwipeActions", "OEChatsSwipeActionsInfo"}
    required.update(re.findall(r"R\.string\.(OEChatsSwipe\w+)", editor + preview + (CHAT / "MessageSwipeAction.java").read_text()))
    for resource in required:
        assert translations[0].get(resource) and translations[1].get(resource)
