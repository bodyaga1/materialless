import android.app.Instrumentation;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.Typeface;
import android.graphics.drawable.Drawable;
import android.os.Bundle;
import android.text.Layout;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.ImageView;
import java.util.Locale;
import static app.materialless.searchfonttest.AndroidUtilities.dp;

class AndroidUtilities {
    static float density;
    static Typeface font;
    static Typeface regular(){return font;}
    // EXTRACT_DP
}
class LocaleController { static boolean isRTL; }
class LayoutHelper {
    public static final int MATCH_PARENT=-1, WRAP_CONTENT=-2;
    // EXTRACT_LAYOUT
}
class Theme {
    static final int key_windowBackgroundWhiteBlackText=1,key_windowBackgroundWhiteGrayText2=2,key_windowBackgroundWhiteGrayIcon=3;
    static final Paint dividerPaint=new Paint();
}
class ThemeBind {
    static void textColor(TextView view,int key){view.setTextColor(key==1?Color.BLACK:Color.DKGRAY);}
    static void colorFilter(ImageView view,int key,PorterDuff.Mode mode){}
    static void drawableColorFilter(View view, Drawable drawable,int key,PorterDuff.Mode mode){}
}
// Synthetic parent exposes only the real isMaterialSettingsRow predicate and documented row heights.
class RecyclerListView extends FrameLayout {
    boolean material=true,large;
    RecyclerListView(Context c){super(c);}
    boolean hasMaterialSettings(){return material;}
    // EXTRACT_MATERIAL_ROW
    static int settingsRowHeight(View view,int heightDp){
        if(heightDp!=64||!isMaterialSettingsRow(view))throw new AssertionError("Unexpected fixture height policy");
        return ((RecyclerListView)view.getParent()).large?84:72;
    }
}

public class SettingsSearchFontTest extends Instrumentation {
    int checks; boolean nonlinear, longWrapped;
    void check(boolean ok,String tag){if(!ok)throw new AssertionError(tag);checks++;}
    void measure(SettingsSearchCell row,int width){row.measure(View.MeasureSpec.makeMeasureSpec(dp(width),View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(0,View.MeasureSpec.UNSPECIFIED));row.layout(0,0,row.getMeasuredWidth(),row.getMeasuredHeight());}
    void complete(TextView text,String tag){
        Layout l=text.getLayout(); check(l!=null&&l.getLineCount()>0,tag+" layout");
        int last=l.getLineCount()-1; check(l.getLineEnd(last)==text.length(),tag+" full text");
        for(int i=0;i<=last;i++){
            check(l.getEllipsisCount(i)==0,tag+" no ellipsis");
            check(l.getLineMax(i)<=text.getWidth()-text.getCompoundPaddingLeft()-text.getCompoundPaddingRight()+1f,tag+" line inside measured width");
        }
        check(l.getHeight()<=text.getHeight()-text.getCompoundPaddingTop()-text.getCompoundPaddingBottom(),tag+" measured height");
        if(l.getLineCount()>2)longWrapped=true;
    }
    void verify(SettingsSearchCell row,RecyclerListView parent,Context c,int width,float scale,boolean local,boolean icon,boolean detail,boolean divider,String tag){
        measure(row,width);
        TextView title=(TextView)row.getChildAt(0), value=(TextView)row.getChildAt(1);
        check((row.getChildAt(2).getVisibility()==View.VISIBLE)==icon,tag+" icon");
        check((value.getVisibility()==View.VISIBLE)==detail,tag+" detail");
        boolean material=parent.material, full=material&&local&&scale>1;
        int unit=(material&&local)?TypedValue.COMPLEX_UNIT_SP:TypedValue.COMPLEX_UNIT_DIP;
        float pxTitle=TypedValue.applyDimension(unit,16,c.getResources().getDisplayMetrics()),pxValue=TypedValue.applyDimension(unit,13,c.getResources().getDisplayMetrics());
        check(Math.abs(title.getTextSize()-pxTitle)<.02f&&Math.abs(value.getTextSize()-pxValue)<.02f,tag+" native typography");
        if(full&&scale==2f){if(Math.abs(pxTitle-32*AndroidUtilities.density)>.02f||Math.abs(pxValue-26*AndroidUtilities.density)>.02f)nonlinear=true;}
        int cap=full?Integer.MAX_VALUE:material?2:1;
        check(title.getMaxLines()==cap&&value.getMaxLines()==cap,tag+" restored line cap");
        check(title.getEllipsize()==(full?null:TextUtils.TruncateAt.END),tag+" title ellipsis");
        check(value.getEllipsize()==(material&&!full?TextUtils.TruncateAt.END:null),tag+" detail ellipsis");
        if(material){
            int start=dp(icon?66:16),end=dp(16);
            for(TextView label:new TextView[]{title,value}){
                FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)label.getLayoutParams();
                check(lp.leftMargin==(LocaleController.isRTL?end:start)&&lp.rightMargin==(LocaleController.isRTL?start:end),tag+" logical margins");
                if(label.getVisibility()==View.VISIBLE)check(label.getLeft()>=lp.leftMargin&&label.getRight()<=row.getWidth()-lp.rightMargin,tag+" label width");
            }
            check(title.getTop()>=0&&title.getBottom()<=row.getHeight(),tag+" title inside");
            if(detail)check(value.getTop()>=title.getBottom()+dp(4)&&value.getBottom()<=row.getHeight(),tag+" detail inside and separated");
            check(row.getHeight()==Math.max(dp(parent.large?84:72),title.getMeasuredHeight()+(detail?value.getMeasuredHeight()+dp(4):0)+dp(20)),tag+" intrinsic row height");
            if(full){complete(title,tag+" title");if(detail)complete(value,tag+" detail");}
        }else{
            check(row.getHeight()==dp(64)+(divider?1:0),tag+" stock height");
            FrameLayout.LayoutParams lp=(FrameLayout.LayoutParams)title.getLayoutParams();
            int start=dp(16),end=dp(16); // stock checked after alternate local binding with no icon
            check(lp.leftMargin==start&&lp.rightMargin==end,tag+" stock margins");
        }
    }
    void exercise(){
        Context base=getTargetContext();
        for(float scale:new float[]{1f,1.3f,2f})for(int dpi:new int[]{160,213,320})for(int width:new int[]{280,320,360})
            for(boolean rtl:new boolean[]{false,true})for(boolean ru:new boolean[]{false,true})for(boolean large:new boolean[]{false,true}){
                Configuration cfg=new Configuration(base.getResources().getConfiguration());cfg.fontScale=scale;cfg.densityDpi=dpi;cfg.setLocale(Locale.forLanguageTag(rtl?"ar":"en-US"));
                Context c=base.createConfigurationContext(cfg);AndroidUtilities.density=c.getResources().getDisplayMetrics().density;
                AndroidUtilities.font=Typeface.createFromAsset(c.getAssets(),"fonts/rregular.ttf"); LocaleController.isRTL=rtl;
                String tag=scale+"/"+dpi+"/"+width+"/"+rtl+"/"+ru+"/"+large;
                check(c.getResources().getConfiguration().fontScale==scale&&c.getResources().getConfiguration().densityDpi==dpi,tag+" config");
                RecyclerListView parent=new RecyclerListView(c);parent.large=large;parent.setLayoutDirection(rtl?View.LAYOUT_DIRECTION_RTL:View.LAYOUT_DIRECTION_LTR);
                SettingsSearchCell row=new SettingsSearchCell(c);row.setLayoutDirection(parent.getLayoutDirection());parent.addView(row,new FrameLayout.LayoutParams(-1,-2));
                String label=ru?"Скрывать поиск сверху, если он есть в доке":"Hide the search bar at the top when search is available in the floating dock";
                String[] path=ru?new String[]{"Настройки внешнего вида","Плавающая панель навигации","Настройки поиска"}:new String[]{"Appearance settings","Floating navigation dock","Search preferences"};
                int icon=c.getResources().getIdentifier("msg_customize","drawable",c.getPackageName()); check(icon!=0,tag+" bundled icon");
                row.setTextAndValueAndIcon(label,path,icon,true);verify(row,parent,c,width,scale,true,true,true,true,tag+" local icon");
                check(((TextView)row.getChildAt(0)).getText().toString().equals(label),tag+" local title");
                row.setTextAndValue(label,path,true,false);verify(row,parent,c,width,scale,false,false,true,false,tag+" FAQ");
                check(((TextView)row.getChildAt(1)).getText().toString().equals(label),tag+" FAQ detail");
                row.setTextAndValueAndIcon(label,null,0,false);verify(row,parent,c,width,scale,true,false,false,false,tag+" local no detail");
                row.setTextAndValue(label,path,false,true);verify(row,parent,c,width,scale,true,false,true,true,tag+" local recent");
                parent.material=false;row.requestLayout();verify(row,parent,c,width,scale,true,false,true,true,tag+" stock");
                parent.material=true;row.requestLayout();verify(row,parent,c,width,scale,true,false,true,true,tag+" restored Material");
            }
        check(nonlinear,"API36 SP conversion differs from linear 2x");check(longWrapped,"at least one local title/breadcrumb wrapped beyond 2 lines");
    }
    @Override public void onCreate(Bundle b){start();}
    @Override public void onStart(){Bundle b=new Bundle();Throwable[] error={null};runOnMainSync(()->{try{exercise();}catch(Throwable t){error[0]=t;}});b.putString("stream",error[0]==null?checks+" Android settings search fonts checks passed":android.util.Log.getStackTraceString(error[0]));finish(error[0]==null?-1:0,b);}
}
