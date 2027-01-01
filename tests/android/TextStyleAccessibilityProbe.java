import android.app.Activity;
import android.app.Instrumentation;
import android.content.Context;
import android.content.Intent;
import android.graphics.Color;
import android.graphics.drawable.ColorDrawable;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.os.SystemClock;
import android.text.TextUtils;
import android.view.View;
import android.view.ViewGroup;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.function.BooleanSupplier;
public class TextStyleAccessibilityProbe extends Instrumentation {
    public static class Host extends Activity {}
    @interface NonNull {}
    static boolean russian;
    static class R {
        static class id { static final int acc_action_text_style_up=0x7f0a0001,acc_action_text_style_down=0x7f0a0002; }
        static class string { static final int OEPlayerMoveUp=1,OEPlayerMoveDown=2; }
    }
    static String getString(int id) {
        return switch(id) {
            // ACTUAL_LABELS
            default -> throw new AssertionError(id);
        };
    }
    static class ConfigItem {
        boolean value; int toggles;
        ConfigItem(boolean v){value=v;}
        boolean Bool(){return value;}
        void toggleConfigBool(){value=!value;toggles++;}
    }
    static class NotificationCenter {
        static final int reloadInterface=1;
        static final NotificationCenter GLOBAL=new NotificationCenter();
        int reloads;
        static NotificationCenter getGlobalInstance(){return GLOBAL;}
        void postNotificationName(int id){if(id!=reloadInterface)throw new AssertionError(id);reloads++;}
    }
    static class Theme { static Drawable getSelectorDrawable(boolean b){return new ColorDrawable(Color.TRANSPARENT);} }
    // Real Android view/text/node, synthetic drawing/state only. The actual
    // TextCheckCell accessibility initializer is inserted below.
    static class TextCheckCell extends FrameLayout {
        final TextView textView,valueTextView;
        boolean checked;
        TextCheckCell(Context c){
            super(c);textView=new TextView(c);valueTextView=new TextView(c);
            addView(textView,new FrameLayout.LayoutParams(-1,-1));valueTextView.setText("");
        }
        void setTextAndCheck(CharSequence text,boolean check,boolean divider){textView.setText(text);checked=check;}
        void setChecked(boolean value){checked=value;}
        boolean isChecked(){return checked;}
        @Override
        // ACTUAL_CELL_NODE
    }
    // The full project has a customized RecyclerView source fork and many
    // supporting dependencies. This fixture models only settled adapter
    // positions, ownership and notifications with real Android child Views.
    // It does not claim RecyclerView layout/recycling or ItemTouchHelper timing.
    static class RecyclerView extends LinearLayout {
        static final int NO_POSITION=-1;
        static class ViewHolder {
            final View itemView; RecyclerView ownerList;
            ViewHolder(View v){itemView=v;}
            int getAdapterPosition(){return ownerList==null?NO_POSITION:ownerList.getChildAdapterPosition(itemView);}
        }
        abstract static class Adapter<H extends ViewHolder> {
            RecyclerView ownerList;
            public abstract H onCreateViewHolder(ViewGroup parent,int type);
            public abstract void onBindViewHolder(H h,int position);
            public abstract int getItemCount();
            void notifyItemMoved(int from,int to){ownerList.move(from,to);}
        }
        Adapter<?> adapter; boolean computing; int moves;
        final ArrayList<ViewHolder> holders=new ArrayList<>();
        final IdentityHashMap<View,Integer> syntheticPositions=new IdentityHashMap<>();
        RecyclerView(Context context){super(context);setOrientation(VERTICAL);}
        Adapter<?> getAdapter(){return adapter;}
        boolean isComputingLayout(){return computing;}
        int getChildAdapterPosition(View v){
            Integer override=syntheticPositions.get(v);if(override!=null)return override;
            if(v.getParent()!=this)return NO_POSITION;
            for(int i=0;i<holders.size();i++)if(holders.get(i).itemView==v)return i;
            return NO_POSITION;
        }
        @SuppressWarnings({"rawtypes","unchecked"})
        void setAdapter(Adapter value){
            adapter=value;value.ownerList=this;removeAllViews();holders.clear();
            int height=Math.round(56*getResources().getDisplayMetrics().density);
            for(int i=0;i<value.getItemCount();i++){
                ViewHolder h=value.onCreateViewHolder(this,0);h.ownerList=this;holders.add(h);
                addView(h.itemView,new LinearLayout.LayoutParams(-1,height));value.onBindViewHolder(h,i);
            }
        }
        void move(int from,int to){
            ViewHolder h=holders.remove(from);holders.add(to,h);
            View v=h.itemView;ViewGroup.LayoutParams lp=v.getLayoutParams();removeView(v);addView(v,to,lp);moves++;
        }
    }
    // ACTUAL_ITEM
    // ACTUAL_HOLDER
    // ACTUAL_MOVE
    final class Probe {
        final ArrayList<Item> ordered=new ArrayList<>();
        final ConfigItem av=new ConfigItem(false),bv=new ConfigItem(true),cv=new ConfigItem(false);
        RecyclerView listView;RecyclerView.Adapter<Holder> adapter;
        TextCheckCell a,b,c;
        void build(Context context){
            ordered.add(new Item("a","Bold",av));ordered.add(new Item("b","Italic",bv));ordered.add(new Item("c","Underline",cv));
            listView=new RecyclerView(context);
            // ACTUAL_ADAPTER
            this.adapter=adapter;
            a=((Holder)listView.holders.get(0)).cell;b=((Holder)listView.holders.get(1)).cell;c=((Holder)listView.holders.get(2)).cell;
        }
        String order(){StringBuilder s=new StringBuilder();for(Item item:ordered)s.append(item.key);return s.toString();}
        void noToggle(){check(av.toggles==0&&bv.toggles==0&&cv.toggles==0&&NotificationCenter.GLOBAL.reloads==0,"movement alone never toggles or reloads");}
        void action(AccessibilityNodeInfo node,int id,boolean expected,String label){
            int found=0;
            for(AccessibilityNodeInfo.AccessibilityAction action:node.getActionList())if(action.getId()==id){
                found++;check(label.contentEquals(action.getLabel()),"localized action label: "+label);
            }
            check(found==(expected?1:0),"action multiplicity/id "+id+" expected="+expected);
        }
        void verify(TextCheckCell cell,String text,boolean checked,boolean up,boolean down,boolean visible){
            AccessibilityNodeInfo n=cell.createAccessibilityNodeInfo();
            check("android.widget.Switch".contentEquals(n.getClassName())&&n.isCheckable()&&n.isChecked()==checked,"actual switch semantics: "+text);
            check(text.contentEquals(n.getContentDescription()),"actual row label: "+text);
            if(visible)check(n.isVisibleToUser()&&n.isEnabled()&&n.isClickable()&&(n.getActions()&AccessibilityNodeInfo.ACTION_CLICK)!=0,"native visible clickable row");
            action(n,R.id.acc_action_text_style_up,up,getString(R.string.OEPlayerMoveUp));
            action(n,R.id.acc_action_text_style_down,down,getString(R.string.OEPlayerMoveDown));n.recycle();
        }
        void blocked(TextCheckCell cell,String text,boolean checked){
            int before=listView.moves;String keys=order();
            verify(cell,text,checked,false,false,false);
            check(!cell.performAccessibilityAction(R.id.acc_action_text_style_up,null)&&!cell.performAccessibilityAction(R.id.acc_action_text_style_down,null),"invalid/stale custom actions reject");
            check(listView.moves==before&&keys.equals(order()),"invalid custom action no move");
        }
        boolean layoutReady(){
            return listView.isAttachedToWindow()&&listView.isLaidOut()&&listView.isShown()&&listView.getWidth()>0&&listView.getHeight()>0
                &&a.isLaidOut()&&b.isLaidOut()&&c.isLaidOut()&&a.getHeight()>0&&b.getHeight()>0&&c.getHeight()>0;
        }
    }
    int checks;
    void check(boolean value,String reason){if(!value)throw new AssertionError(reason);checks++;}
    void awaitUi(BooleanSupplier predicate,String reason){
        long deadline=SystemClock.uptimeMillis()+3000;
        while(SystemClock.uptimeMillis()<deadline){boolean[] ready={false};runOnMainSync(()->ready[0]=predicate.getAsBoolean());if(ready[0])return;SystemClock.sleep(16);}
        throw new AssertionError(reason);
    }
    void settled(Host host,Probe p){waitForIdleSync();awaitUi(()->host.hasWindowFocus()&&p.layoutReady(),"native attached/laid out rows");}
    @Override public void onCreate(Bundle args){super.onCreate(args);start();}
    @Override public void onStart(){
        Bundle report=new Bundle();Host host=null;Throwable failure=null;
        try{
            host=(Host)startActivitySync(new Intent(getTargetContext(),Host.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            final Host active=host;
            for(int lang=0;lang<2;lang++){
                final boolean useRussian=lang==1;final Probe p=new Probe();
                runOnMainSync(()->{russian=useRussian;NotificationCenter.GLOBAL.reloads=0;p.build(active);active.setContentView(p.listView);});
                settled(active,p);
                runOnMainSync(()->{
                    p.verify(p.a,"Bold",false,false,true,true);p.verify(p.b,"Italic",true,true,true,true);p.verify(p.c,"Underline",false,true,false,true);
                    check(!p.a.performAccessibilityAction(R.id.acc_action_text_style_up,null)&&!p.c.performAccessibilityAction(R.id.acc_action_text_style_down,null),"first/last bounds");
                    check(p.listView.moves==0&&p.order().equals("abc"),"bounds no move");p.noToggle();
                    check(p.a.performAccessibilityAction(R.id.acc_action_text_style_down,null)&&p.order().equals("bac")&&p.listView.moves==1,"native down from first");
                });settled(active,p);
                runOnMainSync(()->{
                    p.verify(p.a,"Bold",false,true,true,true);p.verify(p.b,"Italic",true,false,true,true);p.noToggle();
                    check(p.a.performAccessibilityAction(R.id.acc_action_text_style_down,null)&&p.order().equals("bca")&&p.listView.moves==2,"same holder uses new position");
                });settled(active,p);
                runOnMainSync(()->{
                    p.verify(p.a,"Bold",false,true,false,true);p.noToggle();
                    check(!p.a.performAccessibilityAction(R.id.acc_action_text_style_down,null)&&p.listView.moves==2,"stale advertised down at new last rejected");
                    check(p.a.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK,null),"normal real native ACTION_CLICK");
                    check(p.av.Bool()&&p.av.toggles==1&&p.bv.toggles==0&&p.cv.toggles==0&&NotificationCenter.GLOBAL.reloads==1&&p.order().equals("bca"),"click toggles correct moved item once, not order");
                    p.verify(p.a,"Bold",true,true,false,true);
                    check(p.a.performAccessibilityAction(R.id.acc_action_text_style_up,null)&&p.order().equals("bac")&&p.listView.moves==3,"native up from last");
                });settled(active,p);
                runOnMainSync(()->{
                    p.verify(p.a,"Bold",true,true,true,true);
                    p.a.setEnabled(false);p.blocked(p.a,"Bold",true);p.a.setEnabled(true);
                    p.listView.computing=true;p.blocked(p.a,"Bold",true);p.listView.computing=false;
                    // Synthetic transition states exercise exact production guards, not real RecyclerView timing.
                    p.listView.adapter=null;p.blocked(p.a,"Bold",true);p.listView.adapter=p.adapter;
                    p.listView.syntheticPositions.put(p.a,RecyclerView.NO_POSITION);p.blocked(p.a,"Bold",true);
                    p.a.performAccessibilityAction(AccessibilityNodeInfo.ACTION_CLICK,null); // stale normal click callback must not toggle
                    p.listView.syntheticPositions.put(p.a,99);p.blocked(p.a,"Bold",true);p.listView.syntheticPositions.remove(p.a);
                    active.setContentView(new FrameLayout(active));
                    check(!p.a.isAttachedToWindow()&&p.a.getParent()==p.listView,"parented-window-detached row");p.blocked(p.a,"Bold",true);
                    p.listView.removeView(p.a);p.blocked(p.a,"Bold",true);
                    check(p.av.toggles==1&&p.bv.toggles==0&&p.cv.toggles==0&&NotificationCenter.GLOBAL.reloads==1&&p.listView.moves==3&&p.order().equals("bac"),"all invalid actions inert; only one legitimate toggle");
                });
            }
        }catch(Throwable e){failure=e;}
        finally{try{if(host!=null){final Host active=host;runOnMainSync(active::finish);}}catch(Throwable e){if(failure==null)failure=e;}}
        report.putString("stream",failure==null?checks+" Android text style accessibility checks passed":android.util.Log.getStackTraceString(failure));
        finish(failure==null?Activity.RESULT_OK:Activity.RESULT_CANCELED,report);
    }
}
