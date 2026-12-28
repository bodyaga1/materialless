"""Drawer button geometry, real pack keys and cached resolver lifecycle."""
import json
import math
import shutil
import subprocess
import xml.etree.ElementTree as ET
from pathlib import Path

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
SRC = ROOT / 'TMessagesProj/src/main/java'
RES = ROOT / 'TMessagesProj/src/main/res/drawable'
DRAWER = (SRC / 'org/telegram/ui/DialogsActivity.java').read_text()
MENU = (SRC / 'org/telegram/ui/ActionBar/MenuDrawable.java').read_text()


@pytest.mark.parametrize('density', [1., 1.25, 1.5, 2., 2.625, 3.5])
def test_drawer_circle_alignment(density):
    method = java_block(DRAWER, 'private void updateDrawerButton()')
    assert 'setPadding(0, 0, 0, 0)' in method
    assert 'ChatHeaderUiHelper.getEdgeMargin() + (dp(46) - dp(54)) / 2f' in method
    dp = lambda x: math.ceil(x * density)
    center = dp(54) / 2 + dp(10) + (dp(46) - dp(54)) / 2
    assert center == dp(10) + dp(46) / 2
    assert 'else if (drawerButtonCentered)' in method
    assert 'setPadding(dp(1), 0, 0, 0)' in method
    assert 'setTranslationX(0)' in method


def test_drawer_pack_key_is_native_and_specific():
    ns = {'a': 'http://schemas.android.com/apk/res/android'}
    manifest = json.loads((ROOT / 'Tools/icon_packs_manifest.json').read_text())
    base = (SRC / 'app/exteraless/icons/BaseIconPacks.java').read_text()
    for pack in ['', '_remix', '_solar']:
        name = 'ic_ab_menu' + pack
        vector = ET.parse(RES / f'{name}.xml').getroot()
        assert vector.tag == 'vector'
        assert vector.get('{' + ns['a'] + '}width') == '24dp'
        assert vector.get('{' + ns['a'] + '}height') == '24dp'
        assert len(vector.findall('path')) >= 1
        if pack:
            assert f'R.drawable.ic_ab_menu,                R.drawable.{name}' in base
            assert name in str(manifest)
    assert 'drawerResources, R.drawable.ic_ab_other, 0, null' in MENU
    assert 'drawerResources.getDrawable(drawerIconResource)' in MENU
    assert 'icon == null ? R.drawable.ic_ab_menu : R.drawable.ic_ab_other' in MENU
    assert 'usePackedDrawerIcon(actionBar.getContext())' in DRAWER


def test_drawer_cache_switches_and_falls_back(tmp_path):
    if not shutil.which('javac'):
        pytest.skip('JDK required')
    fields = MENU[MENU.index('    private IconsResources drawerResources;'):MENU.index('    void useHeaderIcon')]
    source = '''
public class DrawerCacheTest {
    static class Context { Resources getResources() { return new Resources(); } }
    static class Resources { static class NotFoundException extends RuntimeException {} }
    static class Drawable {
        int id; int w,h;
        Drawable(int id) { this.id = id; }
        Drawable mutate() { return this; }
        void setBounds(int l,int t,int r,int b) { w=r-l;h=b-t; }
        Bounds getBounds() { return new Bounds(w,h); }
    }
    record Bounds(int width, int height) {}
    static class IconObserver {
        static int count;
        static int last;
        static void log(int id) { if (id != R.drawable.ic_ab_menu && id != R.drawable.ic_ab_other) throw new AssertionError(); last=id; count++; }
    }
    static class IconsResources extends Resources {
        static int count, id;
        IconsResources(Resources r) {}
        Drawable getDrawable(int key) {
            if (key != R.drawable.ic_ab_menu) throw new AssertionError();
            count++;
            if(id < 0) throw new Resources.NotFoundException();
            return new Drawable(id);
        }
    }
    static class R { static class drawable { static final int ic_ab_menu=1, ic_ab_other=2; } }
    static class IconPackManager {
        static IconPackManager singleton=new IconPackManager(); static long generation;
        static IconPackManager getInstance(){return singleton;}
        static int overflowId = -1;
        static int overflowQueries;
        long getCacheGeneration(){return generation;}
        Drawable getDrawable(IconsResources resources, int key, int density, Object theme) {
            if (key != R.drawable.ic_ab_other) throw new AssertionError();
            overflowQueries++;
            return overflowId < 0 ? null : new Drawable(overflowId);
        }
    }
    static class BaseIconPacks { static int pack; static int getSelected(){return pack;} }
    void invalidateSelf() {}
    int size=24;
    int getIntrinsicWidth(){return size;}
    int getIntrinsicHeight(){return size;}
''' + fields + '''
    static void check(boolean b){if(!b)throw new AssertionError();}
    public static void main(String[] args) {
        DrawerCacheTest menu = new DrawerCacheTest();
        check(menu.getPackedDrawerIcon()==null);
        menu.usePackedDrawerIcon(new Context());
        Drawable first = menu.getPackedDrawerIcon();
        check(first.id==0 && first.w==24 && first.h==24);
        check(menu.getPackedDrawerIcon()==first && IconsResources.count==1);
        menu.size=32;
        check(menu.getPackedDrawerIcon()==first && first.w==32 && first.h==32 && IconObserver.count==3);
        BaseIconPacks.pack=1; IconsResources.id=1;
        check(menu.getPackedDrawerIcon().id==1 && IconsResources.count==2);
        IconPackManager.generation++; IconsResources.id=2;
        check(menu.getPackedDrawerIcon().id==2 && IconsResources.count==3);
        IconPackManager.generation++; IconsResources.id=-1;
        check(menu.getPackedDrawerIcon()==null && IconsResources.count==4);
        IconPackManager.generation++; IconsResources.id=3;
        check(menu.getPackedDrawerIcon().id==3 && IconsResources.count==5);
        // Existing packs replacing only the three-dot icon work in the drawer.
        IconPackManager.generation++; IconPackManager.overflowId=12;
        Drawable overflow = menu.getPackedDrawerIcon();
        check(overflow.id==12 && IconsResources.count==5 && IconObserver.last==R.drawable.ic_ab_other);
        check(menu.getPackedDrawerIcon()==overflow);
        IconPackManager.generation++; IconPackManager.overflowId=-1;
        check(menu.getPackedDrawerIcon().id==3 && IconsResources.count==6 && IconObserver.last==R.drawable.ic_ab_menu);
    }
}
'''
    path = tmp_path / 'DrawerCacheTest.java'
    path.write_text(source)
    subprocess.run(['javac', str(path)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), 'DrawerCacheTest'], check=True)
