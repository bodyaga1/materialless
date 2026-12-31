"""Exercise actual drawer editor render and reorder methods with synthetic UI rows."""
import re
import shutil
import subprocess
from pathlib import Path
import pytest
from java_source import java_block
ROOT=Path(__file__).resolve().parents[1]
JAVA=ROOT/'TMessagesProj/src/main/java'
DRAWER=JAVA/'app/exteraless/drawer'
EDITOR=JAVA/'app/exteraless/settings/OpenExteraAppNavigationActivity.java'
FIX=ROOT/'tests/settings/DrawerReorderFixture.java'

@pytest.fixture(scope='module')
def reorder_classes(tmp_path_factory):
    javac,java=shutil.which('javac'),shutil.which('java')
    if not javac or not java:pytest.skip('JDK required')
    editor=EDITOR.read_text(encoding='utf-8')
    # Keep production snapshot classes/fields intact; only host view construction
    # is replaced. Expose the stable divider list to the test for identity checks.
    # The linked-settings scroll Route and BaseFragment lifecycle callbacks
    # are separate Android UI boundaries, not drawer snapshot/state. Retain the
    # real constants and every drawer state class/field; the fixture supplies
    # the synthetic listView and lifecycle used by the real reorder methods.
    fields=editor[editor.index('    private static final int ID_TABLET_MODE'):editor.index('    private UniversalRecyclerView listView;')]
    fields+=editor[editor.index('    private final ArrayList<Integer> stableDividerIds'):editor.index('    @Override\n    public View createView')]
    fields+=re.search(r'private static final int BACK_ANIMATION_PREDICTIVE = [^;]+;',editor)[0]
    fields=fields.replace('private final ArrayList<Integer> stableDividerIds','final ArrayList<Integer> stableDividerIds')
    methods='\n'.join(java_block(editor,name) for name in ('private void fillItems(', 'private void addMenuSections(', 'private MenuSectionSnapshot addMenuSection(', 'private UItem createMenuItem(', 'private void beginMenuReorder(', 'private void finishMenuReorder(', 'private void rejectMenuReorder(', 'private void onReordered('))
    assert 'linkedRow' not in methods, 'drawer methods must not silently lose a linked-row dependency'
    create=java_block(editor,'public View createView(')
    recreate_init=create[create.index('{')+1:create.index('        actionBar.setBackButtonImage')]
    fill_callback=create[create.index('new UniversalRecyclerView(this,')+len('new UniversalRecyclerView(this,'):create.index(', this::onItemClick, this::onItemLongClick)')]
    listener=create[create.index('        final UniversalRecyclerView reorderOwner'):create.index('        listView.setReorderClampToSection')]
    hooks='\n'.join('@Override\n'+java_block(editor,name) for name in ('protected void onReorderStart(', 'protected void onReorderEnd('))
    methods+='\nString[] tabletModes(){return new String[]{"a","b","c"};} String[] backAnimations(){return tabletModes();} String[] bottomNavigationModes(){return tabletModes();} int clamp(int value,int size){return Math.max(0,Math.min(value,size-1));} boolean hasBottomTabs(){return !MainTabsLayout.hidden;} Object createIntensitySlider(){return null;}'
    layout=re.sub(r'(?m)^(?:package|import) .*;\n','',(DRAWER/'MainMenuLayout.java').read_text(encoding='utf-8')).replace('public final class MainMenuLayout','final class MainMenuLayout')
    item=re.sub(r'(?m)^(?:package|import) .*;\n','',(DRAWER/'MainMenuItem.java').read_text(encoding='utf-8')).replace('public enum MainMenuItem','enum MainMenuItem')
    reorder=re.sub(r'(?m)^(?:package|import) .*;\n','',(DRAWER/'MainMenuReorder.java').read_text(encoding='utf-8')).replace('public final class MainMenuReorder','final class MainMenuReorder')
    fixture=FIX.read_text(encoding='utf-8').replace('//PRODUCTION_FIELDS',fields).replace('//PRODUCTION_EDITOR',methods).replace('//PRODUCTION_LAYOUT',layout).replace('//PRODUCTION_ITEM',item).replace('//PRODUCTION_REORDER',reorder).replace('//PRODUCTION_DRAG_HOOKS',hooks).replace('//PRODUCTION_RECREATE_INIT',recreate_init).replace('//PRODUCTION_LISTENER',listener).replace('//PRODUCTION_FILL_CALLBACK',fill_callback)
    names=sorted(set(re.findall(r'R\.string\.(\w+)',fixture)))
    fixture=fixture.replace('//RESOURCES','\n'.join(f'static final int {n}={i};' for i,n in enumerate(names,1)))
    out=tmp_path_factory.mktemp('actual-drawer-reorder');path=out/FIX.name;path.write_text(fixture,encoding='utf-8')
    subprocess.run([javac,'-encoding','UTF-8','-d',str(out),str(path)],check=True,timeout=30)
    return java,out

@pytest.mark.parametrize('scenario',['visible-wallet','hidden-wallet','no-op','no-op-wallet','dividers','repeat-drag','rerender-new','rerender-old','without-start','after-end','duplicate-receipt','adjacent-dividers','available-mid-drag','empty-rendered-visible','storage-failure','destroyed-refresh','stale-divider-trim','old-recycler','refresh-during-drag','replaced-refresh']+[f'stale-{s}' for s in ('visible','hidden','reset','nav','raw','selected','fragment-account','relog','selected-relog')]+[f'invalid-{s}' for s in ('missing','duplicate','foreign','foreign-same-id','mutated-id','latent','fake-divider','wrong-section','negative-section','other-section','extra','null-row','null-list')]+[f'lifecycle-{s}' for s in ('paused','hidden','finished','null-activity','finishing-activity','destroyed-activity')])
def test_drawer_reorder(reorder_classes,tmp_path,scenario):
    java,out=reorder_classes
    subprocess.run([java,'-ea','-cp',str(out),'DrawerReorderFixture',scenario],cwd=tmp_path,check=True,timeout=15)
    assert list(tmp_path.iterdir())==[], 'synthetic drawer config never writes user files'
