package app.exteraless.media.picker;

import android.content.SharedPreferences;
import android.view.MotionEvent;
import android.view.View;
import android.view.ViewGroup;
import androidx.recyclerview.widget.RecyclerView;
import androidx.recyclerview.widget.GridLayoutManager;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ApplicationLoader;
import org.telegram.messenger.SharedConfig;
import org.telegram.ui.Components.RecyclerListView;
import java.util.*;
import java.util.function.IntFunction;

public class MediaPickerPinchTest {
    static void require(boolean value,String message){if(!value)throw new AssertionError(message);}
    static void equal(Object value,Object expected,String message){require(Objects.equals(value,expected), message+": "+value+" != "+expected);}
    static class Host implements MediaGridPinch.Host {
        int begin, move, finish; boolean cancelled;float travel;
        public boolean isItem(float x,float y){return x >= 0 && x < 300 && y >= 20 && y < 200;}
        public boolean begin(MotionEvent event,float x,float y){begin++;return true;}
        public void move(float t){move++;travel=t;}
        public void finish(float t,boolean c){finish++;travel=t;cancelled=c;}
    }
    static MotionEvent event(int action,int... positions){
        int count=positions.length;
        int[] ids=new int[count];float[] x=new float[count],y=new float[count];
        for(int i=0;i<count;i++){ids[i]=5+i*7;x[i]=positions[i];y[i]=90;}
        return new MotionEvent(action,ids,x,y);
    }
    static void gesture(){
        MediaGridPinch pinch=new MediaGridPinch();Host host=new Host();
        require(!pinch.onTouch(event(0,100),8,host),"ordinary down must propagate");
        require(!pinch.onTouch(event(2,118),8,host),"one-finger scroll must propagate");
        require(!pinch.onTouch(event(5,118,180),8,host),"cannot steal after scroll");
        require(!pinch.onTouch(event(1,118),8,host),"scroll completion");
        require(!pinch.onTouch(event(0,100),8,host),"fresh down");
        require(pinch.onTouch(event(5,100,200),8,host),"two valid fingers acquired"); equal(host.begin,1,"begin exactly once");
        require(pinch.onTouch(new MotionEvent(2,new int[]{12,5},new float[]{230,90},new float[]{90,90}),8,host),"pointer index reordering");
        require(host.travel<-.99f && host.travel>-1.01f,"outward pinch enlarges");
        require(pinch.onTouch(event(6,90,230),8,host),"pointer up remains owned");
        require(pinch.onTouch(event(1,90),8,host),"remaining finger does not trigger click");
        require(!host.cancelled && host.finish==1,"normal pinch commits once");
        pinch.onTouch(event(0,100),8,host);pinch.onTouch(event(5,100,200),8,host);
        pinch.onTouch(event(5,100,200,260),8,host);pinch.onTouch(event(6,100,200,260),8,host);
        require(pinch.onTouch(event(1,200),8,host)&&host.cancelled,"third pointer cancels and swallows release");
        pinch.onTouch(event(0,10),8,host); require(!pinch.onTouch(event(5,10,360),8,host),"outside grid rejected");
        pinch.onTouch(event(0,100),8,host);require(!pinch.onTouch(event(5,100,101),8,host),"sub-slop span ignored");
        pinch.onTouch(event(0,100),8,host);pinch.onTouch(event(5,100,200),8,host);pinch.onTouch(event(3,100,200),8,host);
        require(host.cancelled,"system cancellation propagated");
    }
    static void anchors(){
        List<String> data=Arrays.asList(null,"a","b","a",null,"c");
        MediaGridPinch.Anchor a=MediaGridPinch.Anchor.capture(data::get,3,42);
        equal(a.offset,42,"original viewport offset");
        List<String> shifted=Arrays.asList(null,"a",null,"b","a","c");
        equal(a.findIn(shifted::get,shifted.size()),4,"second duplicate preserved after reflow");
        equal(a.findIn(List.of("c","d")::get,2),1,"nearest existing fallback");
        require(MediaGridPinch.Anchor.capture(data::get,0,0)==null,"header not eligible");
        View panel=new View();RecyclerView grid=new RecyclerView();
        View item=new View();item.x=60;item.y=40;item.width=40;item.height=40;grid.children.add(item);
        View overlay=new View();overlay.width=360;overlay.height=50;
        require(MediaGridPinch.findItem(panel,grid,70,42,false,0,overlay,null,null,v->true)==null,"search field excludes pinch");
        require(MediaGridPinch.findItem(panel,grid,70,65,false,0,overlay,null,null,v->true)==item,"media hit below search");
        require(MediaGridPinch.findItem(panel,grid,150,65,true,0,null,null,null,v->true)==item,"nearest anchor for gap between fingers");
    }
    static void sizes(){
        for(int l=0;l<=2;l++){
            for(int n=-100;n<=100;n++){
                float target=n/10f;
                int preview=MediaGridPinch.previewLevel(l,target), settled=MediaGridPinch.settledLevel(l,target);
                require(preview>=0&&preview<=2&&settled>=0&&settled<=2,"bounded zoom");
                float scale=MediaGridPinch.previewScale(l,target,MediaGridPinch::imageSizeDp);
                require(scale>0.5f&&scale<2f,"bounded live scale");
            }
        }
        equal(MediaGridPinch.cellWidthDp(1),72,"unchanged sticker column width");
        equal(MediaGridPinch.rowHeightDp(1),82,"unchanged sticker row height");
        equal(MediaGridPinch.imageSizeDp(1),66,"unchanged sticker image size");
        equal(MediaPickerUiHelper.emojiCellWidthDp(1),45,"unchanged phone emoji size");
        require(MediaPickerUiHelper.emojiCellWidthDp(2)>=40,"minimum phone cell width");
        AndroidUtilities.tablet=true;
        equal(MediaPickerUiHelper.emojiCellWidthDp(1),60,"unchanged tablet emoji size");
        require(MediaPickerUiHelper.emojiCellWidthDp(2)>=48,"minimum tablet cell width");
        equal(MediaPickerUiHelper.gifRowHeight(1),100,"unchanged GIF height");
        equal(MediaGridPinch.settledLevel(1,1.29f),1,"below settle threshold");
        equal(MediaGridPinch.settledLevel(1,1.31f),2,"above settle threshold");
    }
    static final class Picker extends MediaPickerUiHelper {
        final RecyclerListView grid;
        final GridLayoutManager layout;
        int tab;boolean frozen;int updates;final ViewGroup panel;
        Picker(ViewGroup panel,MediaGridTransition transition){
            super(panel,transition);this.panel=panel;
            grid=new RecyclerListView();grid.parent=panel;grid.adapter=new RecyclerView.Adapter<>();
            for(int n=0;n<5;n++){View v=new View();v.y=n*50;v.parent=grid;grid.children.add(v);}
            layout=new GridLayoutManager(grid);
        }
        @Override protected boolean isFrozen(){return frozen;}
        @Override protected int currentMediaTab(){return tab;}
        @Override protected GridLayoutManager mediaLayout(int tab){return layout;}
        @Override protected IntFunction<Object> mediaKeys(int tab,RecyclerView.Adapter<?> adapter){return p->p;}
        @Override protected void updateMediaDensityLayout(int tab){updates++;grid.adapter.changed();}
        void start(int tab){this.tab=tab;require(begin(tab,grid,grid.getChildAt(2),2,90,100),"real session opened");}
    }
    static SharedPreferences prefs(){return ApplicationLoader.applicationContext.prefs;}
    static Picker picker(){ViewGroup panel=new ViewGroup();panel.parent=new ViewGroup();return new Picker(panel,new MediaGridTransition());}
    static void persistence(){
        prefs().values.put("gif_density",99);prefs().values.put("sticker_density","invalid");
        Picker p=picker();equal(p.level(0),1,"default normal");equal(p.level(1),1,"corrupt density clamped");equal(p.level(2),1,"malformed density");
        p.start(0);p.move(-1f);equal(p.level(0),0,"larger preview");
        equal(p.layout.pos,2,"anchor restored");equal(p.layout.offset,100,"viewport retained");
        equal(prefs().writes,0,"preview not persisted");
        p.finish(-1,false);equal(prefs().writes,1,"persist once on accepted gesture");
        p.start(1);p.move(1);p.finish(1,false);
        Picker again=picker();equal(again.level(0),0,"emoji preference survives another panel");equal(again.level(1),2,"gif independent");
        equal(again.level(2),1,"sticker unaffected");
        p.start(2);p.move(-1);p.finish(-1,true);
        equal(p.level(2),1,"cancelled restores start");equal(prefs().writes,2,"cancel writes nothing");
    }
    static void stale(){
        Picker p=picker();p.start(0);p.move(-1);
        p.grid.adapter.changed();p.finish(-1,false);
        equal(prefs().writes,0,"external adapter change invalidates gesture");equal(p.level(0),1,"stale rollback");equal(p.grid.adapter.observers.size(),0,"observer unregistered");
        p.start(1);p.move(-1);p.tab=2;p.finish(-1,false);equal(p.level(1),1,"page switch rollback");equal(prefs().writes,0,"page switch never persists");
        p.start(2);p.move(1);p.detach();equal(p.level(2),1,"detach rollback");
        equal(p.grid.adapter.observers.size(),0,"detach releases observer");
        p.applyDirtyLayouts();
        p.start(0);p.move(-1);p.frozen=true;p.finish(-1,false);equal(p.level(0),1,"freeze restores preference");
        require(p.hasDirtyLayouts(),"frozen layout deferred");p.frozen=false;p.applyDirtyLayouts();require(!p.hasDirtyLayouts(),"thaw reapplies layout");
        p.start(0);p.grid.width=200;p.finish(-1,false);equal(prefs().writes,0,"rotation cannot persist stale geometry");
    }
    static void menu(){
        Picker p=picker();p.tab=2;View menu=new View();
        p.showSizeOptions(menu,p.grid,2,null).choices.get(2).run();
        equal(p.level(2),0,"large option works without gesture");equal(prefs().writes,1,"menu persists");
        p.showSizeOptions(menu,p.grid,2,null).choices.get(0).run();equal(p.level(2),2,"small option works");
        p.tab=0;p.showSizeOptions(menu,p.grid,2,null).choices.get(2).run();equal(p.level(2),2,"stale menu cannot change other panel");
        equal(prefs().writes,2,"no stale write");
    }
    static void transition(){
        MediaGridTransition transition=new MediaGridTransition();
        Picker p=picker();
        View item=p.grid.children.get(2);android.graphics.Canvas canvas=new android.graphics.Canvas();
        transition.setFocus(p.panel,p.grid,100,150);
        transition.preview(p.grid,1.2f);
        int save=transition.transform(canvas,item,0);
        require(save>=0 && canvas.operations.contains("scale:1.2,1.2,100.0,150.0"),"actual preview uses finger midpoint");
        canvas.restoreToCount(save);equal(canvas.saves,0,"transform saves balanced");
        View unrelated=new View();require(transition.transform(canvas,unrelated,0)==-1,"unrelated views untouched");
        MediaGridTransition.Visible snapshot=transition.capture(p.grid,i->i,66);
        transition.cancel(p.grid);
        item.x=55;item.y=32;
        transition.startAfterLayout(p.grid,snapshot,i->i,84,()->true);
        androidx.core.view.OneShotPreDrawListener.fire();
        require(transition.isAnimating(p.grid),"matched old item animates to its new layout");
        save=transition.transform(canvas,item,0);require(save>=0,"interpolated movement visible");
        canvas.restoreToCount(save);
        android.animation.ValueAnimator.last.tick(1);
        require(!transition.isAnimating(p.grid),"transition finishes and clears per-item transforms");
        transition.preview(p.grid,.8f);
        transition.settlePreview(p.grid,true);
        require(transition.isAnimating(p.grid),"fractional preview settles");
        transition.cancel(p.grid);require(!transition.isAnimating(p.grid),"cancel resets preview immediately");
    }
    public static void main(String[] args){switch(args[0]){
        case "gesture":gesture();break;case "anchor":anchors();break;case "sizes":sizes();break;
        case "persistence":persistence();break;case "stale":stale();break;case "menu":menu();break;case "transition":transition();break;
        default:throw new AssertionError(args[0]);}}
}
