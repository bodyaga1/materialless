"""The optional exteraGram solver is the new v13.5.0 drop engine, not the old native gift bubbles."""
from pathlib import Path
import hashlib
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / 'TMessagesProj/src/main/java'
BADGES = JAVA / 'app/exteraless/badges'
VIEW = (BADGES / 'ProfileSealOrbitView.java').read_text()
RENDERER = (BADGES / 'ExteraSealOrbitRenderer.java').read_text()
PROFILE = (JAVA / 'org/telegram/ui/ProfileActivity.java').read_text()


def test_extera_physics_formation_drag_spin_and_reduced_motion(tmp_path):
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        pytest.skip('JDK required')
    source = tmp_path / 'ExteraProbe.java'
    source.write_text(r'''
package app.exteraless.badges;
import java.util.Arrays;
public class ExteraProbe {
    static void check(boolean ok) { if (!ok) throw new AssertionError(); }
    static void finite(ExteraSealOrbitPhysics p) {
        for (ExteraSealOrbitPhysics.Satellite s : p.satellites) {
            check(Double.isFinite(s.x) && Double.isFinite(s.y) && Double.isFinite(s.z));
            check(Double.isFinite(s.radius) && s.radius >= 0);
            check(Double.isFinite(s.pullX) && Double.isFinite(s.squashX));
        }
    }
    static void run(int count) {
        ExteraSealOrbitPhysics p = new ExteraSealOrbitPhysics();
        p.centerX=200; p.centerY=100; p.avatarRadius=60;
        p.scale=.8; p.minX=12; p.maxX=388; p.minY=0; p.maxY=280;
        long[] ids = new long[count]; for (int i=0;i<count;i++) ids[i]=i+1;
        p.setIds(ids,true);
        for (int i=0;i<600;i++) {p.step(.016,i*.016,false);finite(p);}
        var drop=p.find(1);
        double originalRadius=drop.restRadius, start=drop.angle;
        check(drop.presence > .99 && p.isMoving());
        for (int i=0;i<100;i++) p.step(.016,10+i*.016,false);
        check(Math.abs(drop.angle-start)>.1);
        p.grab(drop,12);
        p.drag(110,340);
        for (int i=0;i<100;i++) {p.step(.016,12+i*.016,false);finite(p);}
        check(p.holding()==drop && drop.held && drop.grow>.95);
        check(drop.y>200); // The dragged seal reaches the lower card's Gram/music zone.
        double releasedX=drop.x, releasedY=drop.y;
        check(p.release(110,340,1800,950,14,false)==ExteraSealOrbitPhysics.EVENT_RELEASED);
        p.step(0,14,false);
        check(Math.hypot(releasedX-drop.x,releasedY-drop.y)<.01); // no release jump
        for (int i=0;i<600;i++) {p.step(.016,14+i*.016,false);finite(p);}
        check(!drop.held && drop.grow < .001 && Math.hypot(drop.ox,drop.oy)<2);
        // Turn all rings together, throw the spin, then recover towards a common cruise.
        p.startSpin(); start=drop.angle;
        p.drag(120,0);
        check(p.isSpinning() && drop.angle<start-.5);
        p.release(120,0,1100,0,24,false);
        check(!p.hasTouch() && drop.speed<0);
        for (int i=0;i<200;i++) p.step(.016,24+i*.016,false);
        check(drop.speed < -.1);
        // No jump at input cancellation, no automatic turn with motion disabled.
        p.setCruise(0); p.grab(drop,30); p.drag(30,50);
        for (int i=0;i<80;i++)p.step(.016,30+i*.016,true);
        p.cancelTouch();
        for (int i=0;i<500;i++)p.step(.016,32+i*.016,true);
        start=drop.angle; p.step(.016,41,true);
        check(Math.abs(drop.angle-start)<.001 && !p.hasTouch());
        p.setIds(Arrays.copyOfRange(ids, 1, ids.length),false);
        for (int i=0;i<200;i++)p.step(.016,41+i*.016,true);
        check(p.find(1)==null);
    }
    public static void main(String[] args) {
        check(ExteraSealOrbitPhysics.RINGS[0].radius==96);
        check(ExteraSealOrbitPhysics.RINGS[1].radius==138);
        check(ExteraSealOrbitPhysics.RINGS[2].radius==176);
        for(int count=1;count<=8;count++)run(count);
        ExteraSealOrbitPhysics p=new ExteraSealOrbitPhysics();
        p.setIds(new long[]{1},false); p.setCruise(0); p.step(0,0,true);
        var s=p.find(1);
        // A brief stationary tap returns the source's native tap event.
        p.grab(s,1);p.step(.016,1.016,true);
        check(p.release(0,0,0,0,1.1,true)==ExteraSealOrbitPhysics.EVENT_TAPPED);
    }
}
''')
    subprocess.run([javac, '-d', str(tmp_path), str(BADGES / 'ExteraSealOrbitPhysics.java'), str(BADGES / 'SealOrbitGeometry.java'), str(JAVA / 'org/telegram/ui/Stars/ProfileGiftOrbit.java'), str(source)], check=True)
    subprocess.run([java, '-cp', str(tmp_path), 'app.exteraless.badges.ExteraProbe'], check=True)


def test_glass_renderer_uses_original_shader_and_verified_3d_art():
    shader = (ROOT / 'TMessagesProj/src/main/res/raw/extera_seal_drop.agsl').read_text()
    original = shader.split('*/\n', 1)[1]
    assert hashlib.sha256(original.encode()).hexdigest() == '00e2be96156b1bff3c05b41bd19b92ab3017115a10dffc0decf41e48a21d4779'
    assert 'shader.drawLens(canvas, backdrop.node' in RENDERER
    assert 'shader.setStars(stars, v.sparkles.pack' in RENDERER
    assert 'canvas.clipPath(avatarPath, Region.Op.DIFFERENCE)' not in RENDERER
    assert 'orbit.setMaterialPath(geometry, density)' in RENDERER
    assert 'radius * density * 2f / .89f' in RENDERER
    assert 'radius *= progress;' in RENDERER
    assert 'visual.item.kind() != null && i < sealProgress.length ? sealProgress[i] : collapse' in RENDERER
    assert 'if (v.item.kind() != null && !photoTransition)' in RENDERER
    assert 'ProfileSealOrbitView.clipBehindAvatar(canvas, hiddenAvatarPath, shape,' in RENDERER
    assert '(float) v.s.pullX * v.progress, (float) v.s.pullY * v.progress' in RENDERER
    assert 'tap.readOrbit(host, rhythm)' in RENDERER
    assert 'updateFrameTint(cx, cy, actualW, actualH' in RENDERER
    assert 'sorted.sort((a, b) -> Double.compare(a.s.order(), b.s.order()))' in RENDERER
    assert 'drawChild.accept(canvas, v.model)' in RENDERER
    assert '(c, model) -> super.drawChild(c, model, getDrawingTime())' in VIEW
    assert 'orbit.maxY = geometry.bottom / density' in RENDERER
    assert 'orbit.satellites.removeIf(s -> !contains(next, s.id))' in RENDERER
    assert 'BadgesRepository.INSTANCE.orbitSealsOf(peer).contains(badge)' in VIEW
    assert 'SharedConfig.PERFORMANCE_CLASS_HIGH' in RENDERER
    assert 'Build.VERSION_CODES.TIRAMISU' in RENDERER
    assert 'canvas.isHardwareAccelerated()' in RENDERER


def test_local_selection_keeps_default_mode_and_server_contract_unchanged():
    config = (JAVA / 'app/exteraless/features/BuiltInFeatures.java').read_text()
    assert 'bool(EXTERA_SEAL_ORBIT, false)' in java_block(config, 'public static boolean exteraSealOrbit()')
    collection = (BADGES / 'SealCollectionActivity.java').read_text()
    chooser = java_block(collection, 'private void chooseOrbitAnimation()')
    assert '"materialless", "exteraGram"' in chooser
    assert 'BuiltInFeatures.setBool(BuiltInFeatures.EXTERA_SEAL_ORBIT' in chooser
    assert 'SealShowcases.select' not in chooser and 'SharedLocalPremium' not in chooser
    draw = java_block(VIEW, 'protected void dispatchDraw(Canvas canvas)')
    assert draw.index('extera.draw(') < draw.index('geometry.step(bodies, count, held < 0')
    assert 'setExteraBackdrop(topView, avatarImage.getMaterialAvatarShape())' in PROFILE
    assert 'sealOrbitView.onExteraSpinTouch(ev' in PROFILE
    assert 'sealOrbitView.isExteraSpinArea(event' in PROFILE


def test_empty_spin_respects_edge_back_and_avatar_gestures():
    area = java_block(RENDERER, 'boolean inSpinArea(float x, float y)')
    assert 'host.getWidth() - AndroidUtilities.dp(24)' in area
    assert 'x >= AndroidUtilities.dp(24)' in area
    assert '!avatarRegion.contains' in area
    spin = java_block(RENDERER, 'boolean spin(MotionEvent e, float x, float y)')
    assert 'if (holding) return false' in spin
    assert 'Math.abs(dx) > 1.2f * Math.abs(dy)' in spin
    assert 'if (Math.abs(dy) > slop) cancelTouch()' in spin
    assert 'orbit.startSpin()' in spin
    assert 'case MotionEvent.ACTION_POINTER_DOWN' in spin


def test_shared_path_size_music_and_full_card_drag(tmp_path):
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        pytest.skip('JDK required')
    probe = tmp_path / 'MaterialPathProbe.java'
    source = r"""
package app.exteraless.badges;
public class MaterialPathProbe {
    static void check(boolean b,String message){if(!b)throw new AssertionError(message);}
    static void near(double a,double b,double e){check(Math.abs(a-b)<e,a+" != "+b);}
    static void separated(ExteraSealOrbitPhysics p){
        for(int i=0;i<p.satellites.size();i++){
            var a=p.satellites.get(i);
            check(a.x-a.collisionRadius>=p.minX-.03 && a.x+a.collisionRadius<=p.maxX+.03 &&
                    a.y-a.collisionRadius>=p.minY-.03 && a.y+a.collisionRadius<=p.maxY+.03,"wall");
            for(int j=i+1;j<p.satellites.size();j++){
                var b=p.satellites.get(j);
                check(Math.hypot(a.x-b.x,a.y-b.y)+.08>=a.collisionRadius+b.collisionRadius,
                        "overlap: "+(a.collisionRadius+b.collisionRadius-Math.hypot(a.x-b.x,a.y-b.y)));
            }
        }
    }
    static void run(int count,float d,int position){
        SealOrbitGeometry g=new SealOrbitGeometry();
        float x=(position==0?32:position==1?150:266)*d;
        check(g.fit(x,27*d,90*d,90*d,12*d,3*d,348*d,176*d,24*d,2*d,count),"fit");
        g.setPlayfield(278*d,position!=1,12*d,152*d,2*d);
        ExteraSealOrbitPhysics p=new ExteraSealOrbitPhysics();
        p.centerX=180;p.centerY=g.centerY/d;p.scale=g.radiusX/138/d;p.avatarX=(x+45*d)/d;p.avatarY=72;p.avatarRadius=45;
        p.minX=g.left/d;p.maxX=g.right/d;p.minY=g.top/d;p.maxY=g.bottom/d;
        p.setMaterialPath(g,d);p.setCruise(2*Math.PI/12);
        long[] ids=new long[count];for(int i=0;i<count;i++)ids[i]=i+1;
        p.setIds(ids,false);
        double r=g.halfSize*.89/d; double[] point=new double[3];
        double[] lastX=new double[count], lastY=new double[count];
        for(int frame=0;frame<750;frame++){
            p.step(.016,frame*.016,false);
            separated(p);
            for(var s:p.satellites){
                g.exteraOrbitPoint(s.angle,d,point);
                int k=(int)s.id-1;
                if(frame>60){
                    check(Math.hypot(s.x-lastX[k],s.y-lastY[k])<3,"idle jump");
                    check(Math.hypot(s.x-point[0],s.y-point[1])<3,"idle route altered");
                }
                lastX[k]=s.x;lastY[k]=s.y;
                if(count==1){
                    near(s.x,Math.max(p.minX+s.collisionRadius,Math.min(p.maxX-s.collisionRadius,point[0])),2);
                    near(s.y,Math.max(p.minY+s.collisionRadius,Math.min(p.maxY-s.collisionRadius,point[1])),2);
                }
                near(s.z,0,.001);near(s.radius,r,.005);
            }
        }
        p.setMusic(true,1,1,1);for(int i=0;i<30;i++){p.step(.016,12+i*.016,false);separated(p);}
        check(p.throb()>.95,"no beat");
        for(var s:p.satellites)check(s.radius>r*1.1,"no shared pulse");
        p.setMusic(false,0,0,0);for(int i=0;i<100;i++)p.step(.016,13+i*.016,false);
        near(p.throb(),0,.01);near(p.find(1).radius,r,.01);
        var held=p.find(1);p.grab(held,16);p.drag(80,400);
        for(int i=0;i<100;i++){p.step(.016,16+i*.016,false);separated(p);}
        check(held.y>200,"lower hero unreachable");check(held.y+held.restRadius<=p.maxY+.01,"wall");
        near(held.restRadius/r,1.30,.02);
        double px=held.x,py=held.y;
        p.release(80,400,0,0,18,false);p.step(0,18,false);near(held.x,px,.08);near(held.y,py,.08);
        p.setMusic(true,1,1,1);for(int i=0;i<30;i++){p.step(.016,18+i*.016,false);separated(p);}
        if(count==8){
            // Eight full-size pulsing drops, rapid drag through the pack, each
            // corner of the full hero and a high-speed fling, at 30fps.
            p.grab(held,19);
            double[][] corners={{-500,-500},{500,-500},{500,500},{-500,500},{0,0}};
            double now=19;
            for(double[] corner:corners){
                p.drag(corner[0],corner[1]);
                for(int f=0;f<50;f++){now+=.032;p.step(.032,now,false);separated(p);}
            }
            p.release(0,0,1800,-1600,now,false);
            for(int f=0;f<150;f++){now+=.032;p.step(.032,now,false);separated(p);}
        }
        p.clearMusic();near(p.throb(),0,.001);check(held.glow==0&&held.liquid==1,"stale rhythm");
        p.setMusic(true,1,1,1);p.setCruise(0);for(int i=0;i<600;i++)p.step(.016,19+i*.016,true);
        near(p.throb(),0,.001);near(held.radius,r,.02);
    }
    static void sameSlots(ExteraSealOrbitPhysics p,int count){
        double phase=p.find(1).angle;
        for(var item:p.satellites){
            double delta=item.angle-phase-2*Math.PI*(item.id-1)/count;
            check(Math.abs(Math.atan2(Math.sin(delta),Math.cos(delta)))<.0001,"slot was reassigned");
        }
    }
    static void actualProfile(float density,int pos){
        // ProfileActivity centeredAvatarSize=120dp, centeredHeaderHeight=212dp,
        // primary action row=92dp; fit ends at expandedBottom+24dp=254dp.
        SealOrbitGeometry g=new SealOrbitGeometry();
        float size=pos==1?120:88, x=pos==0?32:pos==1?(392-size)/2:392-32-size;
        float y=pos==1?32:28, fitBottom=pos==1?254:176;
        check(g.fit(x*density,y*density,size*density,size*density,12*density,3*density,
                380*density,fitBottom*density,24*density,2*density,8),"real geometry");
        g.setPlayfield((pos==1?352:274)*density,pos!=1,12*density,(fitBottom-24)*density,2*density);
        ExteraSealOrbitPhysics p=new ExteraSealOrbitPhysics();
        p.centerX=196;p.centerY=g.centerY/density;p.scale=g.radiusX/138/density;
        p.avatarX=(x+size/2);p.avatarY=y+size/2;p.avatarRadius=size/2;
        p.minX=g.left/density;p.maxX=g.right/density;p.minY=g.top/density;p.maxY=g.bottom/density;
        p.setMaterialPath(g,density);p.setCruise(2*Math.PI/12);
        p.setIds(new long[]{1,2,3,4,5,6,7,8},false);
        double r=g.halfSize*.89/density;double[] point=new double[3];double now=0;
        for(int i=0;i<750;i++){
            now+=.016;p.step(.016,now,false);separated(p);sameSlots(p,8);
            for(var item:p.satellites){
                g.exteraOrbitPoint(item.angle,density,point);
                check(Math.hypot(item.x-point[0],item.y-point[1])<3,"steady lane drift");
                near(item.radius,r,.005);
                // No idle seal travels directly across the centered nickname
                // (title y=166dp, center=196dp). The new lower arc is below it.
                if(pos==1 && Math.abs(item.x-196)<38) {
                    check(Math.abs(item.y-166)>item.radius,"nickname covered");
                }
            }
        }
        // While one seal is held, the seven others retain their phase and its
        // assigned slot continues revolving. A release/cancel/throw never changes order.
        var held=p.find(1);
        p.grab(held,now);
        p.drag(70,600);
        p.setMusic(true,1,1,1);
        for(int i=0;i<80;i++){
            now+=.016;p.step(.016,now,false);separated(p);sameSlots(p,8);
        }
        check(held.y>p.maxY-65,"Gram zone still reachable");
        double hx=held.x,hy=held.y;
        for(int i=0;i<25;i++){
            now+=.016;p.step(.016,now,false);separated(p);sameSlots(p,8);
        }
        check(Math.hypot(held.x-hx,held.y-hy)<5,"finger anchor drift");
        double px=held.x,py=held.y;
        p.release(70,600,700,-1200,now,false);p.step(0,now,false);
        near(held.x,px,.08);near(held.y,py,.08);sameSlots(p,8);
        for(int i=0;i<200;i++){
            now+=.016;p.step(.016,now,false);separated(p);sameSlots(p,8);
        }
        // The native spring intentionally has a much longer, elastic tail.
        check(Math.hypot(held.ox,held.oy)<25,"throw has not come back near its slot");
        for(int i=0;i<180;i++){
            now+=.016;p.step(.016,now,false);separated(p);sameSlots(p,8);
        }
        check(Math.hypot(held.ox,held.oy)<5 && !held.launched,"return settles on its original slot");
        p.startSpin();p.drag(80,0);p.step(.016,now+=.016,false);sameSlots(p,8);
        p.release(80,0,1100,0,now,false);
        for(int i=0;i<60;i++){now+=.016;p.step(.016,now,false);separated(p);sameSlots(p,8);}
        p.clearMusic();
        p.setCruise(0);
        double stillAngle=held.angle;
        for(int i=0;i<200;i++){now+=.016;p.step(.016,now,true);separated(p);sameSlots(p,8);}
        near(held.angle,stillAngle,.0001);
        near(held.radius,r,.02);
        // Changing bounds (e.g. geometry after scroll/orientation) retains phase
        // and all chosen radii are recomputed by the existing fit, never by overlap.
        check(g.fit(x*density,y*density,size*density,size*density,12*density,3*density,
                400*density,fitBottom*density,24*density,2*density,8),"refit");
        g.setPlayfield((pos==1?352:274)*density,pos!=1,12*density,(fitBottom-24)*density,2*density);
        p.setMaterialPath(g,density);p.maxX=g.right/density;
        for(int i=0;i<200;i++){now+=.016;p.step(.016,now,true);separated(p);sameSlots(p,8);}
        near(held.angle,stillAngle,.0001);
    }
    public static void main(String[] args){
        for(float d:new float[]{1f,2.5f})for(int pos=0;pos<3;pos++){
            for(int n=1;n<=8;n++)run(n,d,pos);
            actualProfile(d,pos);
        }
    }
}
"""
    probe.write_text(source)
    subprocess.run([javac,'-d',str(tmp_path),str(BADGES/'ExteraSealOrbitPhysics.java'),str(BADGES/'SealOrbitGeometry.java'),str(JAVA/'org/telegram/ui/Stars/ProfileGiftOrbit.java'),str(probe)],check=True)
    subprocess.run([java,'-cp',str(tmp_path),'app.exteraless.badges.MaterialPathProbe'],check=True)


def test_spatial_lighting_is_evaluated_on_actual_frame_path():
    frame = (JAVA / 'app/exteraless/settingslist/AvatarFrameStyle.java').read_text()
    assert 'frameLighting.add(.5f + dx / width, .5f + dy / height' in RENDERER
    assert 'matrix.postTranslate(xs[i] * width, ys[i] * height)' in frame
    assert 'shaders[i].setLocalMatrix(matrix)' in frame
    assert 'lighting.draw(canvas, contour, visibility)' in frame
    assert 'paintContour(canvas, contour' in frame
    assert 'orbitVisual ? sealOrbitView.getFrameLighting() : null' in PROFILE


def test_material_extera_uses_native_spring_and_transfers_fling_momentum(tmp_path):
    javac, java = shutil.which('javac'), shutil.which('java')
    if not javac or not java:
        pytest.skip('JDK required')
    source = tmp_path / 'MaterialSpringProbe.java'
    source.write_text(r'''
package app.exteraless.badges;
import org.telegram.ui.Stars.ProfileGiftOrbit;
public class MaterialSpringProbe {
    static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
    static void near(double a,double b,double e){check(Math.abs(a-b)<e,a+" != "+b);}
    static SealOrbitGeometry geometry(int count){
        var g=new SealOrbitGeometry();
        check(g.fit(250,220,90,90,0,0,600,550,24,2,count),"fit");
        g.setPlayfield(550,false,0,550,2);
        return g;
    }
    static ExteraSealOrbitPhysics model(SealOrbitGeometry g,long... ids){
        var p=new ExteraSealOrbitPhysics();
        p.centerX=g.centerX;p.centerY=g.centerY;
        p.minX=g.left;p.minY=g.top;p.maxX=g.right;p.maxY=g.bottom;
        p.setMaterialPath(g,1);p.setCruise(0);p.setIds(ids,false);p.step(0,0,false);
        return p;
    }
    static void place(SealOrbitGeometry g,ExteraSealOrbitPhysics.Satellite s,double x,double y){
        double[] home=new double[3];g.exteraOrbitPoint(s.angle,1,home);
        s.x=x;s.y=y;s.ox=x-home[0];s.oy=y-home[1];s.ovx=s.ovy=0;
    }
    static void separate(ExteraSealOrbitPhysics p){
        for(int i=0;i<p.satellites.size();i++){
            var a=p.satellites.get(i);
            check(Double.isFinite(a.x+a.y+a.ovx+a.ovy+a.squashX+a.squashY),"nonfinite");
            for(int j=i+1;j<p.satellites.size();j++){
                var b=p.satellites.get(j);
                check(Math.hypot(a.x-b.x,a.y-b.y)+.08>=a.collisionRadius+b.collisionRadius,"overlap");
            }
        }
    }
    public static void main(String[] args){
        var g=geometry(1);var p=model(g,1);var s=p.find(1);
        double homeX=s.x,homeY=s.y;
        p.grab(s,1);p.drag(-35,80);p.step(.016,1.016,false);
        near(s.x,homeX-35,.03);near(s.y,homeY+80,.03); // no tether, no fixed upward offset
        p.drag(20,100);p.step(.016,1.032,false);
        near(s.x,homeX+20,.03);near(s.y,homeY+100,.03);
        p.release(20,100,-125,180,1.04,false);
        var nativeBody=new ProfileGiftOrbit.Body();
        nativeBody.placed=true;nativeBody.x=(float)s.x;nativeBody.y=(float)s.y;
        nativeBody.vx=(float)s.ovx;nativeBody.vy=(float)s.ovy;
        boolean overshot=false;
        for(int i=0;i<240;i++){
            nativeBody.advance((float)homeX,(float)homeY,.008f);
            nativeBody.advance((float)homeX,(float)homeY,.008f);
            p.step(.016,1.04+.016*(i+1),false);
            near(s.x,nativeBody.x,.04);near(s.y,nativeBody.y,.04);
            if(s.y<homeY-2)overshot=true;
        }
        check(overshot,"native spring must swing past its home before settling");

        // A wide one-frame swipe cannot teleport past intervening seals;
        // the dragged seal imparts momentum while keeping its exact finger anchor.
        g=geometry(3);p=model(g,1,2,3);
        var a=p.find(1);var b=p.find(2);var c=p.find(3);
        place(g,a,70,280);place(g,b,155,280);place(g,c,240,280);
        p.grab(a,1);p.drag(235,0);
        p.step(.032,1.032,false);separate(p);
        check(Math.hypot(a.x-305,a.y-280)<3,"held seal must follow full swipe");
        check(Math.hypot(b.ovx,b.ovy)>40 || Math.hypot(c.ovx,c.ovy)>40,"sweep did not push peers");
        p.release(235,0,-1150,80,1.033,false);
        boolean dent=false;
        for(int i=0;i<180;i++){
            p.step(.016,1.033+.016*(i+1),false);separate(p);
            if(Math.hypot(b.squashX,b.squashY)>.01 || Math.hypot(c.squashX,c.squashY)>.01)dent=true;
        }
        check(dent,"a thrown body should animate contact on other glass shells");

        // Newton-style momentum transfer with two undragged neighbours.
        g=geometry(3);p=model(g,1,2,3);a=p.find(1);b=p.find(2);c=p.find(3);
        double gap=a.collisionRadius+b.collisionRadius+1;
        place(g,a,100,280);place(g,b,100+gap,280);place(g,c,100+2*gap,280);
        a.ovx=1000;a.launched=true;
        double maxB=0,maxC=0;
        for(int i=0;i<22;i++){
            p.step(.008,2+i*.008,false);separate(p);
            maxB=Math.max(maxB,b.ovx);maxC=Math.max(maxC,c.ovx);
        }
        check(maxB>200 && maxC>100,"fling did not transfer to the second and third bodies");
    }
}
''')
    subprocess.run([javac,'-d',str(tmp_path),str(BADGES/'ExteraSealOrbitPhysics.java'),str(BADGES/'SealOrbitGeometry.java'),str(JAVA/'org/telegram/ui/Stars/ProfileGiftOrbit.java'),str(source)],check=True)
    subprocess.run([java,'-cp',str(tmp_path),'app.exteraless.badges.MaterialSpringProbe'],check=True)
