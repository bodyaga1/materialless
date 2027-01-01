"""Run the history aggregation, bidirectional revision navigation and empty-status filter."""
from java_source import java_block
from test_beta7_regressions import JAVA, run


def test_all_history_is_scoped_to_one_version_and_ignores_duplicate_aliases(tmp_path):
    source=(JAVA/'app/exteraless/updater/ExpressiveChangelog.java').read_text()
    methods=java_block(source,'static String allNotes(')
    code='''
import java.util.*;
class HistorySelection {
 static class ReleaseChangelog {static String base(String label){return label.split(" v")[0].split("-beta")[0];}}
 METHODS
 public static void main(String[] args){
  List<String> versions=List.of("1.9.3", "1.9.3-beta.8", "1.9.3 v8", "1.9.3 v7", "1.9.3 v1", "1.9.2");
  String all=allNotes(versions,List.of("summary","new","new","previous","first","older version"),"1.9.3");
  if(!all.equals("## 1.9.3-beta.8\\nnew\\n\\n## 1.9.3 v7\\nprevious\\n\\n## 1.9.3 v1\\nfirst"))throw new AssertionError(all);
  if(!allNotes(versions,List.of("summary","new","new","previous","first","older version"),"1.9.2").isEmpty())throw new AssertionError("Crossed base");
 }
}'''.replace('METHODS',methods)
    run(tmp_path,'HistorySelection',code)
    assert "selectRevision(" not in source and "dispatchTouchEvent(" not in source
    assert "new HorizontalScrollView(context)" in source


def test_empty_status_wrapper_does_not_reserve_title_space(tmp_path):
    method=java_block((JAVA/'org/telegram/ui/ActionBar/ActionBar.java').read_text(),'private Drawable getVisibleTitleRightDrawable(')
    code='''
class TitleStatus {
 static class Drawable{}
 static class AnimatedEmojiDrawable{static class SwapAnimatedEmojiDrawable extends Drawable{boolean empty;boolean isEmpty(){return empty;}}}
 static class AppearanceConfig{static boolean hidden;static boolean hideActionBarStatus(){return hidden;}}
 METHOD
 public static void main(String[] args){
  TitleStatus bar=new TitleStatus();var swap=new AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable();
  swap.empty=true;if(bar.getVisibleTitleRightDrawable(swap)!=null)throw new AssertionError("Empty status occupies title space");
  swap.empty=false;if(bar.getVisibleTitleRightDrawable(swap)!=swap)throw new AssertionError("Visible status lost");
  AppearanceConfig.hidden=true;if(bar.getVisibleTitleRightDrawable(swap)!=null)throw new AssertionError("Hidden status occupies title space");
  if(bar.getVisibleTitleRightDrawable(null)!=null)throw new AssertionError("Absent status occupies title space");
 }
}'''.replace('METHOD',method)
    run(tmp_path,'TitleStatus',code)
