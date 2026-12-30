import android.app.Instrumentation;
import android.content.Context;
import android.graphics.*;
import android.os.Bundle;
import android.text.TextUtils;
import android.view.*;
import android.widget.*;
import java.io.OutputStream;
import java.util.*;
import static app.materialless.composertest.AndroidUtilities.dp;
import static app.materialless.composertest.ChatActivityEnterView.BotMenuButtonType.*;
import static app.materialless.composertest.ChatActivityEnterViewStaticIconView.State.*;

class AndroidUtilities {
    static int navigationBarHeight;
    static float density;
    static int dp(float n){return (int)Math.ceil(n*density);}
    static float dpf2(float n){return n*density;}
    static Typeface bold(){return Typeface.DEFAULT_BOLD;}
    static CharSequence getTrimmedString(CharSequence text){return text;}
    static void updateViewVisibilityAnimated(View v,boolean show,float factor,boolean animated){
        v.setVisibility(show?View.VISIBLE:View.GONE); v.setAlpha(1); v.setTag(show?1:null);
    }
    static void updateViewVisibilityAnimated(View v,boolean show,float scale,boolean gone,float alpha,boolean animated,android.animation.ValueAnimator.AnimatorUpdateListener listener){
        updateViewVisibilityAnimated(v,show,scale,false); v.setScaleX(1); v.setScaleY(1);
    }
}
class FileLog {static void e(Throwable e){throw new AssertionError(e);}}
class BuiltInFeatures {static boolean on=true;static boolean inputPlate(){return on;} static boolean bottomSurface(){return on;} static boolean inputPlateBlur(){return false;}}
class MaterialMotion {static boolean animate;static boolean enabled(){return animate;}}
class ChatHeaderUiHelper {
    static int getButtonIconColor(Theme.ResourcesProvider provider){return 0xfff4dbcb;}
    static int getButtonFillColor(Theme.ResourcesProvider provider){return 0xff221a15;}
}
class BlurredBackgroundDrawableViewFactory {}
class PlateStyle {
    PlateStyle(View view,BlurredBackgroundDrawableViewFactory factory){} void updateColors(){}
    void draw(Canvas canvas,int l,int t,int r,int b,float top,float bottom,int color,int alpha,boolean blur){}
}
class BaseIconPacks {static final int BASE_DEFAULT=0;static int getSelected(){return BASE_DEFAULT;}}
class IconPackManager {static IconPackManager getInstance(){return new IconPackManager();}boolean hasReplacements(){return true;}}
class ChatActivityEnterViewAnimatedIconView extends ImageView {
    ChatActivityEnterViewAnimatedIconView(Context c){super(c);}
    boolean isFormatMode(){return false;}
    void setFormatMode(boolean format,boolean animated){}
    // ICON STATES
}
class LayoutHelper {
    static FrameLayout.LayoutParams createFrame(int w,int h,int gravity){return new FrameLayout.LayoutParams(dp(w),dp(h),gravity);}
}
class Theme {
    interface ResourcesProvider {}
    static final int key_chat_messagePanelBackground=0,key_chat_messagePanelSend=1,key_chat_messagePanelIcons=2;
    static int getColor(int key,ResourcesProvider p){return getColor(key);}
    static int getColor(int key){return key==0?0xff221a15:0xffffc69f;}
}
class NekoConfig {static NekoConfig disableVibration=new NekoConfig();boolean Bool(){return true;}}
class NaConfig {
    static final NaConfig INSTANCE=new NaConfig(); boolean hide;
    NaConfig getHideBotButtonInInputField(){return this;} boolean Bool(){return hide;}
}
class LocaleController {
    static boolean isRTL;
    static String getString(String id){return id.equals("AccDescrAttachButton")?"Attach":id;}
    static String getString(String id,String fallback){return getString(id);}
}
class FloatingDockConfig {static String tr(String a,String b){return a;}}
class DialogObject {static boolean isChatDialog(long id){return id<0;}}
class ChatObject {
    static boolean isMonoForum(Boolean chat) { return Boolean.TRUE.equals(chat); }
}

class ChatActivityEnterView extends FrameLayout {
    int getThemedColor(int key){return Theme.getColor(key);}
    Theme.ResourcesProvider resourcesProvider;
    Theme.ResourcesProvider getPlateResourcesProvider(){return resourcesProvider;}
    boolean isStories;
    boolean hasForwardPlateInParent(){return false;}
    interface Delegate {void didPressAttachButton();}
    final Delegate delegate=()->this.attachments++;
    static class SendButton extends View {
        SendButton(Context c){super(c);} void setCircleSize(int size){} void setCirclePadding(float a,float b){} void setPlate(int d,int color){}
    }
    static class Parent {
        boolean openAnimationEnded=true, channelInbox;
        int editAttachmentTaps;
        void refreshInputPlateInset(){}
        Boolean getCurrentChat(){return channelInbox;}
        void openEditingAttachments(){editAttachmentTaps++;}
    }
    static class EditMessage { boolean canEditMedia(){return true;} }
    static class Field extends EditText {
        int cancellations;
        Field(Context c){super(c);}
        CharSequence getTextToUse(){return getText();}
        Field getInlineMath(){return this;}
        void cancel(){cancellations++;}
    }
    static class Keyboard {boolean is_persistent;void setButtons(Object buttons){}}
    static class LongSparseArray<T> {}
    static class Adapter {void setBotInfo(LongSparseArray<?> info){}}
    class Menu extends TextView {
        Menu(Context c){super(c);}
        boolean isWebView;
        void setWebView(boolean v){isWebView=v;}
        boolean setMenuText(String text){boolean changed=!TextUtils.equals(getText(),text);setText(text);return changed;}
    }
    class Icon {void setIcon(int id,boolean animated){botButton.setImageResource(id);}}
    final Parent parentFragment=new Parent();
    final FrameLayout textFieldContainer,messageEditTextContainer,sendButtonContainer;
    final LinearLayout attachLayout;
    final ImageView attachButton,emojiButton,notifyButton;
    ImageView botButton,scheduledButton,giftButton;
    View senderSelectView,recordedAudioPanel,deleteRichDraftButton,richDraftPreview,botWebViewButton;
    EditMessage editingMessageObject;
    Object audioToSend,videoToSendMessageObject;
    Field messageEditText;
    Menu botCommandsMenuButton;
    final Icon botButtonDrawable=new Icon();
    Keyboard botReplyMarkup;
    Keyboard botKeyboardView;
    Adapter botCommandsAdapter;
    int botCount;
    Object lastBotInfo,botButtonsMessageObject,botMessageObject;
    String botMenuWebViewUrl;
    void hideBotCommands(){}
    void showPopup(int state,int type,boolean ime,boolean animated){currentPopupContentType=-1;}
    boolean keyboardVisible,waitingForKeyboardOpen;
    boolean hasText(){return messageEditText.length()>0;}
    ComposerActionButton plateComposerAction;
    boolean recordingAudioVideo,richDraftActive,newVoiceActive,canWriteToChannel,silent,isPaused,destroyed,hasBotCommands,hasQuickReplies,isChat=true;
    float dictationButtonsHidden;
    int menuTaps,attachments,keyboardTaps,lastAttachVisible,currentPopupContentType=-1,currentAccount;
    static final int POPUP_CONTENT_BOT_KEYBOARD=1;
    long dialog_id;
    BotMenuButtonType botMenuButtonType=NO_BUTTON;
    String botMenuWebViewTitle;
    final Map<View,Float> animationParamsX=new HashMap<>();
    ChatActivityEnterView(Context c){
        super(c);
        textFieldContainer=new FrameLayout(c);addView(textFieldContainer,new LayoutParams(-1,-2,Gravity.BOTTOM));
        messageEditTextContainer=new FrameLayout(c);LayoutParams row=new LayoutParams(-1,-2,Gravity.BOTTOM);row.rightMargin=dp(44);
        textFieldContainer.addView(messageEditTextContainer,row);
        emojiButton=icon(R.drawable.input_smile);messageEditTextContainer.addView(emojiButton,slot(Gravity.LEFT));
        attachLayout=new LinearLayout(c);LayoutParams group=new LayoutParams(-2,dp(44),Gravity.BOTTOM|Gravity.RIGHT);group.rightMargin=dp(44);
        messageEditTextContainer.addView(attachLayout,group);
        notifyButton=icon(R.drawable.input_notify_on);attachLayout.addView(notifyButton,dp(44),dp(44));notifyButton.setVisibility(GONE);
        attachButton=icon(R.drawable.msg_input_attach2);messageEditTextContainer.addView(attachButton,slot(Gravity.RIGHT));
        attachButton.setOnClickListener(v->attachments++);
        sendButtonContainer=new FrameLayout(c);textFieldContainer.addView(sendButtonContainer,slot(Gravity.RIGHT));
        ImageView send=icon(R.drawable.msg_send);send.setColorFilter(0xff402818);
        android.graphics.drawable.GradientDrawable circle=new android.graphics.drawable.GradientDrawable();
        circle.setShape(android.graphics.drawable.GradientDrawable.OVAL);circle.setColor(Theme.getColor(1));send.setBackground(circle);
        sendButtonContainer.addView(send,slot(Gravity.RIGHT));
        // checkSendButton() invokes the plate hook before createMessageEditText() in the constructor.
        InputPlate.onHook(this);
        messageEditText=new Field(c);messageEditText.setBackground(null);messageEditText.setIncludeFontPadding(false);
        messageEditText.setGravity(Gravity.BOTTOM);messageEditText.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,18);
        messageEditText.setPadding(0,dp(9),0,dp(10));messageEditText.setTextColor(0xffffeadb);messageEditText.setMaxLines(6);
        LayoutParams text=new LayoutParams(-1,-2,Gravity.BOTTOM);text.setMargins(dp(52),0,dp(50),dp(1.5f));
        messageEditTextContainer.addView(messageEditText,1,text);
        InputPlate.setGlassFactory(this,null);
    }
    LayoutParams slot(int gravity){return new LayoutParams(dp(44),dp(44),gravity|Gravity.BOTTOM);}
    ImageView icon(int res){ImageView v=new ImageView(getContext());v.setImageResource(res);v.setScaleType(ImageView.ScaleType.CENTER);return v;}
    public float getInputFieldTopOffset(){return 0f;}
    Parent getParentFragment(){return parentFragment;} void onInputPlateApplied(){} float getPlateRecordPillProgress(){return 0;}
    boolean isInScheduleMode(){return false;} boolean isPopupShowing(){return currentPopupContentType!=-1;}
    String getString(String id){return id.equals("BotsMenuTitle")?"Меню":id;}
    String getString(String key,String id){return getString(id);}
    void createBotButton(){
        if(botButton!=null)return;
        botButton=icon(R.drawable.input_bot2);botButton.setVisibility(GONE);
        botButton.setOnTouchListener((view,event)->{if(event.getAction()==MotionEvent.ACTION_UP)keyboardTaps++;return true;});
        attachLayout.addView(botButton,0,new LinearLayout.LayoutParams(dp(44),dp(44)));
    }
    void createBotCommandsMenuButton(){
        if(botCommandsMenuButton!=null)return;
        botCommandsMenuButton=new Menu(getContext());botCommandsMenuButton.setVisibility(GONE);
        botCommandsMenuButton.setOnClickListener(v->menuTaps++);
        messageEditTextContainer.addView(botCommandsMenuButton,new LayoutParams(dp(102),dp(32),Gravity.BOTTOM|Gravity.LEFT));
    }
    void updateFieldRight(int mode){((LayoutParams)messageEditText.getLayoutParams()).rightMargin=dp(mode==2?98:50);requestLayout();}
    @Override protected void onMeasure(int widthMeasureSpec,int heightMeasureSpec){
        // MARGINS
        super.onMeasure(widthMeasureSpec,heightMeasureSpec);
    }
    // DIALOG
    // PRODUCTION
    void menu(BotMenuButtonType type){botMenuButtonType=type;hasBotCommands=type==COMMANDS;updateBotButton(false);}
    void keyboard(boolean show,boolean persistent){botReplyMarkup=show?new Keyboard():null;if(show)botReplyMarkup.is_persistent=persistent;updateBotButton(false);}
}
public class ComposerLayoutTest extends Instrumentation {
    static class Selection {
        View emojiButton;
        String getString(String id){return id;}
        // FORMAT MODE
    }
    boolean showing(ViewGroup group, int resource){
        Bitmap expected=((android.graphics.drawable.BitmapDrawable)group.getContext().getDrawable(resource)).getBitmap();
        for(int i=0;i<group.getChildCount();i++){
            ImageView child=(ImageView)group.getChildAt(i);
            if(child.getVisibility()==View.VISIBLE&&child.getDrawable() instanceof android.graphics.drawable.BitmapDrawable bitmap
                &&bitmap.getBitmap().sameAs(expected))return true;
        }
        return false;
    }
    public static class Host extends android.app.Activity {}
    int passed;
    String error;
    final List<String> failures=new ArrayList<>();
    void check(boolean value,String name){if(!value)failures.add(name);else passed++;}
    void layout(ChatActivityEnterView v,int width){
        for(int pass=0;pass<4;pass++){
            v.measure(View.MeasureSpec.makeMeasureSpec(width,View.MeasureSpec.EXACTLY),View.MeasureSpec.makeMeasureSpec(dp(240),View.MeasureSpec.AT_MOST));
            v.layout(0,0,width,v.getMeasuredHeight());
            if(pass==0)InputPlate.apply(v);else InputPlate.place(v);
        }
    }
    void save(View view,String name)throws Exception{
        Bitmap b=Bitmap.createBitmap(view.getWidth(),view.getHeight()+dp(10),Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(b);canvas.drawColor(0xff140e0b);view.draw(canvas);
        try(OutputStream out=getTargetContext().openFileOutput(name+".png",0)){b.compress(Bitmap.CompressFormat.PNG,100,out);}b.recycle();
    }
    void tap(View view,float x,float y){
        for(int action:new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}){
            MotionEvent e=MotionEvent.obtain(2,4,action,x,y,0);view.dispatchTouchEvent(e);e.recycle();
        }
    }
    void exercise(int size)throws Exception{
        Context c=getTargetContext();int width=dp(size);
        BuiltInFeatures.on=true;
        ChatActivityEnterView v=new ChatActivityEnterView(c);
        v.setDialogId(-2,0);v.messageEditText.setText("Что это даня");layout(v,width);
        int cancelled=v.messageEditText.cancellations;
        v.setDialogId(-2,0);
        check(v.messageEditText.cancellations==cancelled,"same dialog cancelled a suggestion");
        check(v.messageEditText.getX()>=v.emojiButton.getX()+v.emojiButton.getWidth(),"text overlaps emoji at "+size+"dp, x="+v.messageEditText.getX());
        check(v.messageEditText.getClipBounds()!=null,"late EditText missing bounds");
        check(v.plateComposerAction.getX()+v.plateComposerAction.getWidth()<v.emojiButton.getX(),"overlapping attachment");
        save(v,"group-"+size);
        v.messageEditText.setText("");v.setDialogId(7,0);v.menu(COMMANDS);layout(v,width);
        check(v.messageEditText.cancellations==cancelled+1,"old suggestion retained by new dialog");
        check("Меню".contentEquals(v.plateComposerAction.getContentDescription()),"commands replaced by attachment");
        check(!v.botCommandsMenuButton.isEnabled() && v.botCommandsMenuButton.getAlpha()==0,"second bot menu");
        check(v.messageEditText.getLeft()==dp(50),"hidden menu reserved native width");
        save(v,"menu-"+size);
        v.plateComposerAction.performClick();check(v.menuTaps==1 && v.attachments==0,"commands click");
        v.keyboard(true,false);layout(v,width);
        check(v.botButton.getVisibility()==View.VISIBLE,"keyboard hidden after late creation");
        float start=v.attachLayout.getX()+v.botButton.getX();
        float y=v.textFieldContainer.getY()+v.messageEditTextContainer.getY()+v.attachLayout.getY()+v.botButton.getY()+v.botButton.getHeight()/2f;
        check(v.messageEditText.getClipBounds()!=null && v.messageEditText.getX()+v.messageEditText.getClipBounds().width()<=start,"text under keyboard icon");
        check(start>v.emojiButton.getX()+v.emojiButton.getWidth() && start+v.botButton.getWidth()<width*.82f,"keyboard slot");
        tap(v,start+dp(3),y);tap(v,start+v.botButton.getWidth()-dp(3),y);check(v.keyboardTaps==2,"keyboard touch bounds");
        v.messageEditText.setText("Пример ответа");
        v.botButton.setVisibility(View.GONE);
        layout(v,width);
        check(v.botButton.getVisibility()==View.VISIBLE,"typing hid bot keyboard toggle");
        save(v,"commands-"+size);
        check(v.plateComposerAction.getWidth()==v.plateComposerAction.getHeight() && v.messageEditText.getLineCount()<=2,"compact command label while typing");
        v.currentPopupContentType=1;v.keyboard(true,true);layout(v,width);
        check(v.botButton.getVisibility()==View.GONE,"persistent keyboard must stay open");
        v.currentPopupContentType=-1;v.keyboard(false,false);v.messageEditText.setText("");v.botMenuWebViewTitle="Открыть приложение";v.menu(WEB_VIEW);layout(v,width);
        check(v.botMenuWebViewTitle.contentEquals(v.plateComposerAction.getContentDescription()),"web app caption");
        check(v.messageEditText.getX()>=v.emojiButton.getX()+v.emojiButton.getWidth(),"web app overlaps input");
        save(v,"web-"+size);
        v.keyboardVisible=true;layout(v,width);
        check(v.plateComposerAction.getWidth()==v.plateComposerAction.getHeight(),"keyboard shown");
        v.keyboardVisible=false;layout(v,width);
        check(v.plateComposerAction.getWidth()>v.plateComposerAction.getHeight(),"keyboard dismissed");
        v.menu(COMMANDS);layout(v,width);check("Меню".contentEquals(v.plateComposerAction.getContentDescription()),"stale web title");
        v.recordingAudioVideo=true;layout(v,width);check(v.plateComposerAction.getVisibility()==View.GONE,"recording");
        v.recordingAudioVideo=false;v.editingMessageObject=new ChatActivityEnterView.EditMessage();layout(v,width);
        check(v.plateComposerAction.getVisibility()==View.GONE,"edit");
        v.editingMessageObject=null;v.newVoiceActive=true;v.audioToSend=new Object();layout(v,width);check(v.plateComposerAction.getVisibility()==View.GONE,"preview");
        v.newVoiceActive=false;v.audioToSend=null;v.botWebViewButton=new View(c);layout(v,width);check(v.plateComposerAction.getVisibility()==View.GONE,"mini app");
        v.botWebViewButton=null;v.menu(NO_BUTTON);layout(v,width);check("Attach".contentEquals(v.plateComposerAction.getContentDescription()),"menu removed");
        v.menu(WEB_VIEW);v.keyboard(true,false);v.setDialogId(7,1);layout(v,width);
        check(v.botButton.getVisibility()==View.GONE && "Attach".contentEquals(v.plateComposerAction.getContentDescription()),"same id in another account");
        v.setDialogId(-2,1);v.hasBotCommands=true;NaConfig.INSTANCE.hide=true;v.keyboard(false,false);layout(v,width);
        check(v.botButton.getVisibility()==View.GONE,"hidden group commands");
        NaConfig.INSTANCE.hide=false;v.keyboard(false,false);layout(v,width);check(v.botButton.getVisibility()==View.VISIBLE,"group commands missing");
        InputPlate.release(v);
        BuiltInFeatures.on=false;v=new ChatActivityEnterView(c);v.setDialogId(1,0);v.menu(COMMANDS);layout(v,width);
        check(!InputPlate.styled(v)&&v.plateComposerAction==null && v.botCommandsMenuButton.isEnabled() && v.messageEditText.getLeft()>dp(100),"native mode");
        BuiltInFeatures.on=true;
        v=new ChatActivityEnterView(c);
        v.setDialogId(-2,0);
        v.parentFragment.channelInbox=true;
        v.editingMessageObject=new ChatActivityEnterView.EditMessage();
        v.attachLayout.setVisibility(View.GONE);
        layout(v,width);
        check(v.plateComposerAction!=null && v.plateComposerAction.getVisibility()==View.VISIBLE,"channel message edit attachment missing");
        v.plateComposerAction.performClick();
        check(v.parentFragment.editAttachmentTaps==1 && v.attachments==0,"channel edit attachment opened new-message media");
        InputPlate.release(v);
    }
    void drag(ComposerActionButton button,int action,float dy) {
        int[] xy=new int[2];button.getLocationOnScreen(xy);
        MotionEvent e=MotionEvent.obtain(2,4,action,xy[0]+button.getWidth()/2f,xy[1]+button.getHeight()/2f+dy,0);
        e.offsetLocation(-xy[0],-xy[1]);button.dispatchTouchEvent(e);e.recycle();
    }
    int visibleIcons(ViewGroup parent){
        int count=0;
        for(int i=0;i<parent.getChildCount();i++)if(parent.getChildAt(i).getVisibility()==View.VISIBLE)count++;
        return count;
    }
    void iconTransitions(ChatActivityEnterView v){
        Context context=v.getContext();
        FrameLayout parent=(FrameLayout)v.getParent();
        var icon=new ChatActivityEnterViewStaticIconView(context,v,24);
        parent.addView(icon,dp(48),dp(48));
        for(var state:ChatActivityEnterViewAnimatedIconView.State.values()){
            var converted=ChatActivityEnterViewStaticIconView.fromAnimatedState(state);
            check(ChatActivityEnterViewStaticIconView.toAnimatedState(converted)==state,"icon conversion "+state);
        }
        MaterialMotion.animate=false;
        icon.setState(VOICE,false);icon.setState(VIDEO,true);
        check(visibleIcons(icon)==1&&icon.getCurrentState()==VIDEO,"two icons visible with motion disabled");
        check("AccDescrVideoMessage".contentEquals(icon.getContentDescription()),"stale recording label");
        Selection selection=new Selection();selection.emojiButton=icon;
        icon.setState(SMILE,false);selection.setEmojiButtonFormatMode(true,true);
        check(selection.isEmojiButtonFormatMode()&&showing(icon,R.drawable.msg_edit),"format action invisible");
        icon.setState(GIF,false);
        check(showing(icon,R.drawable.msg_edit),"emoji page replaced format icon during selection");
        selection.setEmojiButtonFormatMode(false,false);
        check(!selection.isEmojiButtonFormatMode()&&showing(icon,R.drawable.msg_gif),"wrong icon restored after format mode");
        MaterialMotion.animate=true;
        icon.setState(VOICE,false);icon.setState(VIDEO,true);
        check(visibleIcons(icon)==2,"missing icon transition");
        View initial=icon.getChildAt(0);
        float before=initial.getAlpha();
        icon.setState(VOICE,true);
        check(Math.abs(initial.getAlpha()-before)<0.02f,"direction reversal flashed");
        icon.setState(MENU,true);parent.removeView(icon);
        check(visibleIcons(icon)==1&&icon.getCurrentState()==MENU,"detached icon left mid-transition");
        try{icon.setState(null,false);check(icon.getCurrentState()==MENU,"null changed icon");}
        catch(NullPointerException e){check(false,"null state crashed");}
        var spans=VerticalImageSpan.createSpan(context,R.drawable.search_arrow,"aaaa","aa",1,null);
        check(spans.getSpans(0,4,VerticalImageSpan.class).length==2,"overlapping icon spans");
        var empty=VerticalImageSpan.createSpan(context,R.drawable.search_arrow,"text","",1,null);
        check("text".contentEquals(empty)&&empty.getSpans(0,4,VerticalImageSpan.class).length==0,"empty marker");
        MaterialMotion.animate=false;
    }
    void window() throws Exception {
        Host host=(Host)startActivitySync(new android.content.Intent(getTargetContext(),Host.class).addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK));
        ChatActivityEnterView[] holder=new ChatActivityEnterView[1];
        runOnMainSync(()->{
            BuiltInFeatures.on=true;
            ChatActivityEnterView v=holder[0]=new ChatActivityEnterView(host);
            FrameLayout root=new FrameLayout(host);host.setContentView(root);
            FrameLayout.LayoutParams p=new FrameLayout.LayoutParams(dp(360),-2,Gravity.CENTER);
            root.addView(v,p);v.setDialogId(1,0);v.botMenuWebViewTitle="Open";v.menu(WEB_VIEW);
        });
        waitForIdleSync();
        ChatActivityEnterView v=holder[0];
        runOnMainSync(()->iconTransitions(v));
        runOnMainSync(()->InputPlate.place(v));waitForIdleSync();
        ComposerActionButton button=v.plateComposerAction;
        int wide=button.getWidth();float before=v.messageEditText.getX();
        check(wide>button.getHeight(),"Open is not wide at rest");
        var resized=new java.util.concurrent.CountDownLatch(1);
        Set<Integer> intermediate=new HashSet<>();
        runOnMainSync(()->{
            button.addOnLayoutChangeListener((b,l,t,r,bottom,ol,ot,or,ob)->{
                if (b.getWidth()<wide && b.getWidth()>b.getHeight()) intermediate.add(b.getWidth());
                if (b.getWidth()==b.getHeight()) resized.countDown();
            });
            MaterialMotion.animate=true;v.keyboardVisible=true;InputPlate.place(v);
        });
        check(resized.await(2,java.util.concurrent.TimeUnit.SECONDS),"Open did not shrink");
        waitForIdleSync();
        check(!intermediate.isEmpty() && v.messageEditText.getX()<before,"field and Open did not resize together");
        var held=new java.util.concurrent.CountDownLatch(1);
        runOnMainSync(()->{
            drag(button,MotionEvent.ACTION_DOWN,0);
            button.postDelayed(held::countDown,ViewConfiguration.getLongPressTimeout()+50L);
        });
        check(held.await(3,java.util.concurrent.TimeUnit.SECONDS),"long press stalled");
        runOnMainSync(()->{
            float up=-button.getHeight()-dp(8);
            drag(button,MotionEvent.ACTION_UP,up);
            check("Attach".contentEquals(button.getContentDescription()),"long press did not swap");
            button.performClick();check(v.attachments==1 && v.menuTaps==0,"wrong primary after swap");
            drag(button,MotionEvent.ACTION_DOWN,0);drag(button,MotionEvent.ACTION_MOVE,up);drag(button,MotionEvent.ACTION_CANCEL,up);
            check("Attach".contentEquals(button.getContentDescription()),"cancel changed primary");
            drag(button,MotionEvent.ACTION_DOWN,0);drag(button,MotionEvent.ACTION_MOVE,up);drag(button,MotionEvent.ACTION_UP,up);
            check("Open".contentEquals(button.getContentDescription()),"slide back did not swap");
            button.performClick();check(v.menuTaps==1,"Open lost after switch");
            host.finish();
        });
    }
    @Override public void onCreate(Bundle args){start();}
    @Override public void onStart(){
        runOnMainSync(()->{try{
            AndroidUtilities.density=getTargetContext().getResources().getDisplayMetrics().density;
            for(int width:new int[]{320,360,411})exercise(width);
            if(!failures.isEmpty())throw new AssertionError(failures.toString());
        }catch(Throwable t){error=android.util.Log.getStackTraceString(t);}});
        try{if(error==null)window();if(!failures.isEmpty())throw new AssertionError(failures.toString());}
        catch(Throwable t){error=android.util.Log.getStackTraceString(t);}
        Bundle result=new Bundle();result.putString("stream",error==null?passed+" Android composer checks passed\n":error);finish(error==null?-1:0,result);
    }
}
