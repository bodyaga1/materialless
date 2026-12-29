"""Press feedback for update and changelog cards without changing actions."""
from java_source import java_block
from test_beta8_ui_motion import JAVA, run


def test_update_card_press_handles_taps_and_scroll_cancellation(tmp_path):
    motion = (JAVA / 'app/exteraless/appearance/MaterialMotion.java').read_text()
    method = java_block(motion, 'public static void pressCard(View view, boolean passive)')
    code = '''
class UpdateCardPress {
 static boolean motion=true;
 static boolean enabled(){return motion;}
 METHOD
 static class MotionEvent {
  static final int ACTION_DOWN=0,ACTION_UP=1,ACTION_MOVE=2,ACTION_CANCEL=3,ACTION_POINTER_DOWN=5;
  int action; float x,y;
  MotionEvent(int a,float x,float y){action=a;this.x=x;this.y=y;}
  int getActionMasked(){return action;} float getRawX(){return x;} float getRawY(){return y;}
 }
 static class ViewConfiguration {
  static ViewConfiguration get(Object context){return new ViewConfiguration();}
  int getScaledTouchSlop(){return 8;}
 }
 static class View {
  interface OnTouchListener {boolean onTouch(View v,MotionEvent e);}
  interface OnAttachStateChangeListener {void onViewAttachedToWindow(View v);void onViewDetachedFromWindow(View v);}
  boolean pressed,animated,jumped; OnTouchListener touch; OnAttachStateChangeListener attachment;
  Object getContext(){return null;}
  void setPressed(boolean v){pressed=v;}
  void jumpDrawablesToCurrentState(){jumped=true;}
  void setOnTouchListener(OnTouchListener l){touch=l;}
  void addOnAttachStateChangeListener(OnAttachStateChangeListener a){attachment=a;}
  boolean event(int a,float x,float y){return touch.onTouch(this,new MotionEvent(a,x,y));}
 }
 static class ScaleStateListAnimator {
  static void apply(View v,float depth,float tension){if(depth!=.06f||tension!=.9f)throw new AssertionError("Unequal depth");v.animated=true;}
 }
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args) {
  View v=new View();pressCard(v,true);check(v.animated);
  check(v.event(0,20,20)&&v.pressed);check(v.event(2,23,26)&&v.pressed);
  check(v.event(1,23,26)&&!v.pressed);
  check(v.event(0,20,20)&&v.pressed);check(v.event(2,45,21)&&!v.pressed);check(v.event(3,45,21)&&!v.pressed);
  check(v.event(0,20,20)&&v.pressed);check(v.event(5,20,20)&&!v.pressed);check(v.event(1,20,20)&&!v.pressed);
  check(v.event(0,20,20)&&v.pressed);v.attachment.onViewDetachedFromWindow(v);check(!v.pressed&&v.jumped);
  View interactive=new View();pressCard(interactive,false);check(interactive.animated&&interactive.touch==null);
  motion=false;View reduced=new View();pressCard(reduced,true);check(!reduced.animated&&reduced.touch==null);
  check(!v.event(0,20,20)&&!v.pressed);
 }
}
'''.replace('METHOD', method)
    run(tmp_path, 'UpdateCardPress', code)


def test_update_screen_and_release_notes_apply_same_feedback():
    updates = (JAVA / 'app/exteraless/settings/MateriallessUpdateActivity.java').read_text()
    notes = (JAVA / 'app/exteraless/updater/ChangelogSections.java').read_text()
    for target in ('statusCard', 'autoCard', 'view'):
        assert f'MaterialMotion.pressCard({target}, true)' in updates
    for target in ('chip', 'betaRow', 'view'):
        assert f'MaterialMotion.pressCard({target}, false)' in updates
    assert 'MaterialMotion.pressCard(card, true)' in notes
    for target in ('chip', 'heading', 'more'):
        assert f'MaterialMotion.pressCard({target}, false)' in notes
    assert 'LinkMovementMethod.getInstance()' in notes


def test_update_host_cannot_forward_pressed_state_to_other_cards(tmp_path):
    """The composite recycler item must not become a touch-selection target."""
    updates = (JAVA / 'app/exteraless/settings/MateriallessUpdateActivity.java').read_text()
    recycler = (JAVA / 'org/telegram/ui/Components/RecyclerListView.java').read_text()
    assert 'new UniversalRecyclerView(this, this::fillItems, null, null)' in updates
    assert 'if (v != null && allowSelectChildAtPosition(v))' in recycler
    # The outer selection code used to setPressed(true) on the composite item.
    # Android ViewGroup propagates that to non-clickable descendants, including
    # the independent passive cards added in Beta 8. Prevent selection before
    # it can synthesize a click/press, and let normal child dispatch work.
    press = java_block(recycler, 'protected void onChildPressed(View child, float x, float y, boolean pressed)')
    assert 'child.setPressed(pressed)' in press
    override = java_block(updates, 'protected boolean allowSelectChildAtPosition(View child)')
    code = '''
class UpdateHostPress {
 static class View {
  boolean pressed, clickable;
  View[] children = {};
  void setPressed(boolean state) {
   pressed=state;
   for(View child:children) if(!state || !child.clickable) child.setPressed(state);
  }
 }
 OVERRIDE
 static void check(boolean b){if(!b)throw new AssertionError();}
 public static void main(String[] args) {
  UpdateHostPress screen=new UpdateHostPress();
  View first=new View(), second=new View(), third=new View();
  View content=new View();content.children=new View[]{first,second,third};
  View wrapper=new View();wrapper.children=new View[]{content};
  // Legacy path: selecting the wrapper would shrink every card.
  wrapper.setPressed(true);
  check(first.pressed&&second.pressed&&third.pressed);
  wrapper.setPressed(false);
  // Current path: pressing the first card selects no outer recycler item.
  if(screen.allowSelectChildAtPosition(wrapper)) wrapper.setPressed(true);
  first.setPressed(true);
  check(first.pressed&&!second.pressed&&!third.pressed&&!content.pressed&&!wrapper.pressed);
  first.setPressed(false);
  second.setPressed(true);
  check(!first.pressed&&second.pressed&&!third.pressed);
  second.setPressed(false);
 }
}
'''.replace('OVERRIDE', override)
    run(tmp_path, 'UpdateHostPress', code)
