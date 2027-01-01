"""One real gift/seal solver, shared glass and lifecycle; never mutate Telegram's gift list."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'TMessagesProj/src/main/java'
BADGES = JAVA / 'app/exteraless/badges'

def test_pinned_nft_source_and_verified_seals_share_one_renderer():
    view = (BADGES / 'ProfileSealOrbitView.java').read_text()
    renderer = (BADGES / 'ExteraSealOrbitRenderer.java').read_text()
    source = (JAVA / 'org/telegram/ui/Stars/ProfileGiftsView.java').read_text()
    profile = (JAVA / 'org/telegram/ui/ProfileActivity.java').read_text()
    assert 'giftsView.setSharedOrbit(sealOrbitView)' in profile
    refresh = java_block(view, 'private void refresh()')
    assert 'BadgesRepository.INSTANCE.orbitSealsOf(peer).contains(badge)' in refresh
    assert 'giftSource.getPinnedOrbitGifts()' in refresh
    assert 'giftSource.openPinnedOrbitGift(gift.id)' in refresh
    assert 'ExteraSealOrbitRenderer.sealId(badge)' in refresh
    assert 'id | Long.MIN_VALUE' in view
    assert 'art::artwork' in refresh and 'gift.color, null' in refresh
    assert 'BuiltInFeatures.exteraSealOrbit() || hasNft' in view
    assert 'extera.draw(canvas, geometry, items' in view
    assert 'orbit.setIds(next, motion)' in renderer
    assert 'sync(items, motion)' in renderer and 'orbit.step(dt' in renderer
    assert 'v.item.kind() != null && !glassSeals' in renderer
    assert 'drawClassicShell(canvas' in renderer
    assert 'shader.drawLens(canvas, backdrop.node' in renderer
    assert 'shader.setIcon(atlas(source))' in renderer and 'item.artwork().get()' in renderer
    assert 'if (sharedOrbit != null) return;' in java_block(source, 'protected void dispatchDraw(')
    assert 'if (sharedOrbit != null) return false;' in java_block(source, 'public boolean onTouchEvent(')
    assert 'gift.emojiDrawable' not in view # no fake gift asset downloaded or imposed on source
    assert 'emojiDrawable.draw(canvas)' in java_block(source, 'public void drawOrbitArt(')
    assert 'sharedOrbit.invalidateGiftArtwork()' in source
    assert 'savedGift.pinned_to_top' in source and '!savedGift.unsaved' in source
    assert 'onGiftClick(gift)' in java_block(source, 'public void openPinnedOrbitGift(')


def test_combined_14_gifts_and_seals_collide_and_keep_identity(tmp_path):
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        pytest.skip('JDK required')
    probe = tmp_path / 'MixedOrbitProbe.java'
    probe.write_text(r'''
package app.exteraless.badges;
import java.util.Arrays;
public class MixedOrbitProbe {
    static void check(boolean ok, String m){if(!ok)throw new AssertionError(m);}
    static void separated(ExteraSealOrbitPhysics p) {
        for(int i=0;i<p.satellites.size();i++) {
            var a=p.satellites.get(i);
            check(a.x-a.collisionRadius>=p.minX-.05 && a.x+a.collisionRadius<=p.maxX+.05 &&
                  a.y-a.collisionRadius>=p.minY-.05 && a.y+a.collisionRadius<=p.maxY+.05,"wall");
            for(int j=i+1;j<p.satellites.size();j++) {
                var b=p.satellites.get(j);
                check(Math.hypot(a.x-b.x,a.y-b.y)+.08>=a.collisionRadius+b.collisionRadius,
                      "overlap "+(a.collisionRadius+b.collisionRadius-Math.hypot(a.x-b.x,a.y-b.y)));
            }
        }
    }
    static void run(int w,int pos,float d) {
        int n=14;
        SealOrbitGeometry g=new SealOrbitGeometry();
        float size=pos==1?120:Math.min(92,Math.max(72,w-248));
        float x=pos==0?28:pos==1?(w-size)/2:w-28-size;
        float y=pos==1?32:28, fitBottom=pos==1?254:176;
        check(g.fit(x*d,y*d,size*d,size*d,12*d,3*d,(w-12)*d,fitBottom*d,24*d,2*d,n),"fit");
        g.setPlayfield((pos==1?352:274)*d,pos!=1,12*d,(fitBottom-24)*d,2*d);
        ExteraSealOrbitPhysics p=new ExteraSealOrbitPhysics();
        p.centerX=w/2.;p.centerY=g.centerY/d;p.scale=g.radiusX/138/d;
        p.avatarX=x+size/2;p.avatarY=y+size/2;p.avatarRadius=size/2;
        p.minX=g.left/d;p.maxX=g.right/d;p.minY=g.top/d;p.maxY=g.bottom/d;
        p.setMaterialPath(g,d);p.setCruise(2*Math.PI/12);
        long[] keys=new long[n];
        for(int i=0;i<n;i++) keys[i]=i<8?i+1:(Long.MIN_VALUE | (i-7L));
        p.setIds(keys,false);
        double t=0;
        for(int f=0;f<250;f++){t+=.016;p.step(.016,t,false);separated(p);}
        check(p.satellites.size()==n,"all selected gifts and seals");
        var nft=p.find(Long.MIN_VALUE|1L); var seal=p.find(1);
        p.grab(nft,t);
        for(int k=0;k<4;k++){
            p.drag(k%2==0?400:-400,k<2?-400:400);
            p.setMusic(true,1,1,1);
            for(int f=0;f<50;f++){t+=.032;p.step(.032,t,false);separated(p);}
        }
        check(p.holding()==nft,"NFT itself owns the drag");
        p.release(-400,400,700,-1200,t,false);
        for(int f=0;f<160;f++){t+=.016;p.step(.016,t,false);separated(p);}
        p.setIds(Arrays.copyOfRange(keys,1,keys.length),false);
        for(int f=0;f<240;f++){t+=.016;p.step(.016,t,false);separated(p);}
        check(p.find(1)==null && p.find(Long.MIN_VALUE|1L)==nft && !p.hasTouch(),
              "removing seal keeps independent NFT identity");
    }
    public static void main(String[] args) {
        for(int w:new int[]{280,392}) for(int p=0;p<3;p++)for(float d:new float[]{1f,2.5f})run(w,p,d);
    }
}
''')
    subprocess.run([javac,'-d',str(tmp_path),str(BADGES/'SealOrbitGeometry.java'),
                    str(BADGES/'ExteraSealOrbitPhysics.java'),str(JAVA/'org/telegram/ui/Stars/ProfileGiftOrbit.java'),str(probe)],check=True)
    subprocess.run([java,'-cp',str(tmp_path),'app.exteraless.badges.MixedOrbitProbe'],check=True)
