"""Exercise the actual outlined renderer and updater line budgets without an Android SDK."""
from java_source import java_block
from test_beta8_ui_motion import JAVA, run


def test_outlined_fields_keep_their_border_and_validate_natively(tmp_path):
    method = java_block((JAVA/'org/telegram/ui/Components/OutlineTextContainerView.java').read_text(), 'private void drawLoginStyle(Canvas canvas)')
    code = '''
class FormOutline {
 boolean outlinedStyle=true, forceUseCenter, forceForceUseCenter, forceUseCenter2, labelHidden;
 float selectionProgress, errorProgress, titleProgress, leftPadding;
 String mText="Name"; EditText attachedEditText=new EditText(); Object resourcesProvider;
 RectF rect=new RectF(); Paint fillPaint=new Paint(), outlinePaint=new Paint(), textPaint=new Paint();
 int getWidth(){return 300;} int getHeight(){return 58;}
 METHOD
 static class Context{}
 static class EditText { int length(){return 0;} String getHint(){return "";} }
 static class RectF{void set(float a,float b,float c,float d){}}
 static class Paint { int color; float width; void setColor(int c){color=c;} int getColor(){return color;} void setStrokeWidth(float f){width=f;} static class FontMetrics{float ascent=-12,descent=4;} FontMetrics getFontMetrics(){return new FontMetrics();} }
 static class Canvas { int fill,stroke,labels; void drawRoundRect(RectF r,float x,float y,Paint p){if(p.width>0)stroke++;else fill++;} void drawText(String t,float x,float y,Paint p){labels++;} }
 static class AndroidUtilities{static float dp(float n){return n;}}
 static class ColorUtils{static int blendARGB(int a,int b,float f){return f>=1?b:a;} static int setAlphaComponent(int c,int a){return (a<<24)|(c&0xffffff);}}
 static class Color{static int alpha(int c){return c>>>24;}}
 static class Theme{static int key_windowBackgroundWhiteGrayText=1,key_windowBackgroundWhiteInputFieldActivated=2,key_text_RedBold=3;static int getColor(int n,Object p){return 0xff000000|n;}}
 static class LoginTheme{static int containerHigh(){return 4;}}
 static class TextUtils{static boolean isEmpty(String s){return s==null||s.isEmpty();}}
 public static void main(String[] args){
  FormOutline f=new FormOutline();
  for(float progress:new float[]{0,.25f,.5f,1}){
   f.selectionProgress=progress; Canvas c=new Canvas();f.drawLoginStyle(c);
   if(c.fill!=0||c.stroke!=1||c.labels!=1||f.outlinePaint.width!=1+progress)throw new AssertionError("Outline/focus geometry");
  }
  f.errorProgress=1;Canvas c=new Canvas();f.drawLoginStyle(c);
  if(f.outlinePaint.color!=0xff000003)throw new AssertionError("Validation color");
  f.labelHidden=true;c=new Canvas();f.drawLoginStyle(c);if(c.labels!=0)throw new AssertionError("Phone placeholder overlaps digits");
  f.outlinedStyle=false;f.selectionProgress=0;f.errorProgress=0;c=new Canvas();f.drawLoginStyle(c);if(c.fill!=1)throw new AssertionError("Login fill lost");
 }
}'''.replace('METHOD',method)
    run(tmp_path,'FormOutline',code)


def test_update_card_height_is_stable_across_status_text_and_font_sizes(tmp_path):
    source=(JAVA/'app/exteraless/settings/MateriallessUpdateActivity.java').read_text()
    method=java_block(source,'private static TextView addStatusTitle(Context context, LinearLayout column)')
    init=[]
    for name in ('statusSub','statusChecked'):
        start=source.index('        '+name+' = text(')
        init.append(source[start:source.index(';',source.index(';',source.index(';',start)+1)+1)+1])
    code='''
class UpdateHeight {
 static TextView statusSub,statusChecked;
 METHOD
 static class Context{}
 static class ViewGroup{static class LayoutParams{static int MATCH_PARENT=-1,WRAP_CONTENT=-2;}}
 static class LinearLayout{void addView(TextView v,int w,int h){}}
 static class Gravity{static int TOP=1,START=2;}
 static class TextView{void setGravity(int n){if(n!=3)throw new AssertionError("Status must align to top");}int sp,max,lines;String value="";void setLines(int n){lines=n;}void setText(String s){value=s;}float height(int width,float scale){return (lines>0?lines:Math.min(max,1+(int)(value.length()*sp*scale/width)))*sp*scale;}}
 static TextView text(Context c,float sp,boolean bold,int max){TextView t=new TextView();t.sp=(int)sp;t.max=max;return t;}
 public static void main(String[] args){Context context=new Context();INIT
  TextView title=addStatusTitle(context,new LinearLayout());
  for(int width:new int[]{100,180,300})for(float scale:new float[]{.85f,1,1.5f,2}){
   float before=title.height(width,scale)+statusSub.height(width,scale)+statusChecked.height(width,scale);
   for(String state:new String[]{"Проверяем обновления…","Обновление недоступно","Сейчас установлена 1.9.3-beta.9", "X".repeat(500)}){
    title.setText(state);statusSub.setText(state);statusChecked.setText(state);
    float after=title.height(width,scale)+statusSub.height(width,scale)+statusChecked.height(width,scale);
    if(before!=after)throw new AssertionError("Update card changed height");
   }
  }
 }
}'''.replace('METHOD',method).replace('INIT','\n'.join(init))
    run(tmp_path,'UpdateHeight',code)
