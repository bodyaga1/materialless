import static app.materialless.expressivetest.AndroidUtilities.dp;
import android.content.Context;
import android.graphics.*;
import android.view.*;
import android.widget.*;
import android.util.TypedValue;
import android.text.TextUtils;
import java.util.ArrayList;

class UpdateTitle {
    static String tr(String ru, String en){return FloatingDockConfig.tr(ru,en);}
    // STATUS_TITLE
}

class BlurredBackgroundProviderImpl {static Object simpleActionBar(Theme.ResourcesProvider provider){return null;}}
class TL_stars { static class Tl_starsRating { int level=12; } }
class BadgeLevelDrawable extends android.graphics.drawable.ColorDrawable {
    BadgeLevelDrawable(Context c){}void setBadgeLevel(int level,boolean animated){}
    void setOuterColor(int color){}void setInnerColor(int color){setColor(color);}void setTextColor(int color){}
    void debugUpdateStart(){}void debugUpdateStop(){}
}
class GlassEngine {
    boolean isLiquidGlassEnabled,isBlurEnabled;
    static final GlassEngine settings=new GlassEngine();
    static GlassEngine getCurrentGlassSettings(){return settings;}
}
class MonetHelper {
    static boolean useMonetMd3Colors(){return false;}
    static int harmonizeColor(int color){return color;}
}
class BoolAnimator {
    boolean value;
    BoolAnimator(View target,android.view.animation.Interpolator curve,long duration,boolean... initial){value=initial.length>0 && initial[0];}
    void setValue(boolean v,boolean animate){value=v;}
    boolean getValue(){return value;}
    float getFloatValue(){return value?1:0;}
}
class SelectionMenu extends LinearLayout {
    static class ActionBarMenuItem extends View {
        ActionBarMenuItem(Context c){super(c);}
        View getIconView(){return this;}
    }
    boolean glassMode=true,isActionMode=true,separateButtons=true;
    SelectionMenu(Context c){super(c);}
    // MEASURE_SELECTION
}
class SelectionPlate extends View {
    SelectionPlate(Context c){super(c);}
    PlateStyle actionPlate;
    float bubbleInputTranlationY;
    float getInputBubbleBottom(){return dp(690);}
    float getInputBubbleTop(){return getInputBubbleBottom()-dp(100);}
    int top(){return actionPlateTop();}
    float opacity(){return actionPlateVisibility;}
    // SELECTION_PLATE
}
interface BlurredBackgroundColorProvider {int getShadowColor();int getBackgroundColor();int getStrokeColorTop();int getStrokeColorBottom();}
class BlurredBackgroundDrawableViewFactory {BlurredBackgroundDrawable create(View view,Object colors){return new BlurredBackgroundDrawable();}}
class ProfileButtonsGlass {static Object NO_COLORS;}
class ButtonBounce {
    boolean pressed;
    ButtonBounce(View v){}
    void setPressed(boolean value){pressed=value;}
    boolean isPressed(){return pressed;}
    float isPressedProgress(){return pressed?1f:0f;}
    float getScale(float shift){return 1;}
}
class GramWallet {static String formatGramsBalance(long amount,boolean exact){return java.math.BigDecimal.valueOf(amount,9).toPlainString();}}
class Text {
    final android.text.TextPaint paint=new android.text.TextPaint(Paint.ANTI_ALIAS_FLAG);
    final CharSequence original;
    CharSequence visible;
    Text(CharSequence text,float size){this(text,size,Typeface.DEFAULT);}
    Text(CharSequence text,float size,Typeface font){original=visible=text;paint.setTypeface(font);paint.setTextSize(dp(size));}
    void ellipsize(float width){visible=width<0?original:android.text.TextUtils.ellipsize(original,paint,width,android.text.TextUtils.TruncateAt.END);}
    float getWidth(){return paint.measureText(visible.toString());}
    void draw(Canvas c,float x,float y,int color,float a){paint.setColor(Theme.multAlpha(color,a));c.drawText(visible.toString(),x,y-(paint.ascent()+paint.descent())/2,paint);}
}
class TLRPC {
    static class User {long id; EmojiStatus emoji_status;}
    static class EmojiStatus {}
    static class TL_emojiStatusCollectible extends EmojiStatus {}
    static class PhotoSize {}
    static class DocumentAttribute {String title,performer;boolean voice;}
    static class TL_documentAttributeAudio extends DocumentAttribute {}
    static class Document {long id;ArrayList<DocumentAttribute> attributes=new ArrayList<>();ArrayList<PhotoSize> thumbs=new ArrayList<>();}
    static class TL_businessLocation {Object geo_point;String address;}
    static class TL_geoPointEmpty {}
}
class WebFile {static Object createWithGeoPoint(Object p,int w,int h,int zoom,int scale){return p;}}
class ImageLocation {
    static Object getForWebFile(Object p){return p;}
    static ImageLocation getForDocument(TLRPC.PhotoSize s,TLRPC.Document d){return new ImageLocation();}
    static ImageLocation getForPath(String path){return new ImageLocation();}
}
class FileLoader {
    static String getDocumentFileName(TLRPC.Document doc){return "sample.mp3";}
    static TLRPC.PhotoSize getClosestPhotoSizeWithSize(ArrayList<TLRPC.PhotoSize> thumbs,int size){return null;}
}
class MediaController {
    static final MediaController instance=new MediaController();
    MessageObject track;boolean paused;
    static MediaController getInstance(){return instance;}
    boolean isPlayingMessage(MessageObject value){return value==track;}
    boolean isMessagePaused(){return paused;}
    MessageObject getPlayingMessageObject(){return track;}
}
class ViewOutlineProviderImpl {
    static ViewOutlineProvider fromDrawable(android.graphics.drawable.Drawable d){return ViewOutlineProvider.BACKGROUND;}
    static ViewOutlineProvider boundsWithPaddingRoundRect(int inset,float radius){return ViewOutlineProvider.BOUNDS;}
}
class AnimatedEmojiDrawable extends android.graphics.drawable.ColorDrawable {
    static final int CACHE_TYPE_ALERT_PREVIEW_STATIC=1,CACHE_TYPE_KEYBOARD=2;
    static AnimatedEmojiDrawable make(int account,int type,TLRPC.Document document){return new AnimatedEmojiDrawable();}
    static class SwapAnimatedEmojiDrawable extends android.graphics.drawable.ColorDrawable {
        android.graphics.drawable.Drawable drawable;
        SwapAnimatedEmojiDrawable(View view,boolean invalidateParent,int size,int type){}
        SwapAnimatedEmojiDrawable(View view,int size,int type){}
        void attach(){} void detach(){}
        boolean isEmpty(){return drawable==null;}
        void setCurrentAccount(int account){}
        void set(long id,boolean animated){}
        void set(android.graphics.drawable.Drawable value,boolean animated){drawable=value;}
        void setParticles(boolean show,boolean animated){}
        void setColor(Integer color){}
        android.graphics.drawable.Drawable getDrawable(){return drawable;}
    }
}
class ImageReceiver {
    interface ImageReceiverDelegate {void didSetImage(ImageReceiver r,boolean set,boolean thumb,boolean cached);}
    void setDelegate(ImageReceiverDelegate delegate){} Bitmap getBitmap(){return null;}
    final RectF bounds=new RectF();int radius;boolean bound;
    android.graphics.drawable.Drawable getDrawable(){return null;}
    float getImageX(){return bounds.left;} float getImageY(){return bounds.top;}
    float getImageWidth(){return bounds.width();} float getImageHeight(){return bounds.height();}
    String getImageKey(){return null;} String getMediaKey(){return null;}
    boolean hasImageLoaded(){return false;}
    static class BitmapHolder {
        android.graphics.drawable.Drawable drawable;
        String getKey(){return null;} void release(){}
    }
    BitmapHolder getDrawableSafe(){return null;}
    ImageReceiver(View v){}void setRoundRadius(int r){radius=r;}
    void setImage(Object... args){bound=true;}void setImageBitmap(Object value){bound=false;}
    void setImageCoords(float x,float y,int w,int h){bounds.set(x,y,x+w,y+h);}
    void draw(Canvas canvas){if(!bound)throw new AssertionError("missing map");Paint p=new Paint();p.setColor(0xff90ba99);canvas.drawRoundRect(bounds,radius,radius,p);}
}
class LoadingDrawable extends android.graphics.drawable.ColorDrawable {
    Paint strokePaint=new Paint();void setColors(int... values){}void setRadiiDp(int radius){}
}
class ThemeBind {static void textColor(TextView v,int key,Theme.ResourcesProvider colors){v.setTextColor(Theme.getColor(key,colors));}}
class ChatHeaderUiHelper {
    // GEOMETRY
}
class ProfileHeader extends FrameLayout {
    static class SimpleActionBarMenuItem extends View {
        SimpleActionBarMenuItem(Context c){super(c);}
        float getHeaderPressProgress(){return isPressed() ? 1f : 0f;}
        View getIconView(){return null;}
    }
    static class Done extends View {Done(Context c){super(c);}boolean drawsGlass(){return false;}}
    final Paint solidPaint=new Paint(Paint.ANTI_ALIAS_FLAG);
    final RectF solidRect=new RectF();
    final HeaderButtonPills headerButtonPills=new HeaderButtonPills();
    final View backButton;
    View openMenuItem, searchItem;
    final LinearLayout menu;
    Done doneButton;
    Theme.ResourcesProvider resourcesProvider;
    boolean solidButtons=true;
    boolean mergeTitleAndSearch, settingsTitlePlate;
    ProfileHeader(Context context){
        super(context);
        backButton=new View(context); addView(backButton,new LayoutParams(dp(46),dp(46),Gravity.LEFT|Gravity.TOP));
        menu=new LinearLayout(context);menu.setLayoutDirection(LAYOUT_DIRECTION_LTR);
        menu.setGravity(Gravity.CENTER_VERTICAL);menu.setPadding(dp(2),0,dp(2),0);
        menu.addView(new SimpleActionBarMenuItem(context),dp(48),dp(48));
        LayoutParams lp=new LayoutParams(-2,dp(56),Gravity.RIGHT|Gravity.TOP);lp.rightMargin=solidEdge()-dp(3);addView(menu,lp);
    }
    int getRowTop(){return 0;} float getSearchFactor(){return 0;}float getActionModeFactor(){return 0;}
    float getSearchPillLeft(){return 0;}int getDoneButtonSpace(boolean target){return 0;}
    @Override protected void onMeasure(int w,int h){
        int rowTop=getRowTop(),rowHeight=ActionBar.getCurrentActionBarHeight();
        // BUTTON_TOP
        super.onMeasure(w,h);
    }
    // BUTTON_METHODS
    @Override protected void dispatchDraw(Canvas c){drawSolidButtons(c);super.dispatchDraw(c);}
}
class GiftRow extends View {
    final ExpressiveProfile material;
    final Paint shelfPaint=new Paint(Paint.ANTI_ALIAS_FLAG);
    final ArrayList<Gift> gifts=new ArrayList<>();
    float rowBottom,expandProgress,collapseProgress=1,actionBarProgress;
    int headerBottom,clicks;
    boolean photo,active=true,materialPortraitOnRight,orbitEnabled;
    boolean onOrbitTouch(MotionEvent event) { throw new AssertionError("Shelf fixture does not draw the orbit"); }
    Gift pressedGift;
    class Gift {
        final RectF bounds=new RectF();final ButtonBounce bounce=new ButtonBounce(GiftRow.this);
        final AnimatedFloat animatedFloat=new AnimatedFloat(GiftRow.this,0,320,null);
        void draw(Canvas canvas,float x,float y,float scale,float rotation,float alpha,float gradient){
            Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setColor(material.colors.primary);canvas.drawCircle(x,y,dp(11)*scale,p);
        }
    }
    GiftRow(Context c,ExpressiveProfile profile){super(c);material=profile;for(int i=0;i<3;i++)gifts.add(new Gift());}
    void onGiftClick(Gift gift){clicks++;}
    @Override protected void dispatchDraw(Canvas canvas){drawMaterialRow(canvas);}
    // GIFT_METHODS
}
