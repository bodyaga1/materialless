import static app.materialless.expressivetest.AndroidUtilities.dp;
import static app.materialless.expressivetest.ProfileActionsView.*;
import android.app.Instrumentation;
import android.content.Context;
import android.content.res.Configuration;
import android.graphics.*;
import android.os.Bundle;
import android.view.*;
import android.widget.*;
import androidx.core.graphics.ColorUtils;
import java.io.OutputStream;
import java.io.ByteArrayInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.*;

public class ExpressiveTest extends Instrumentation {
    private int passed;
    private Context context;
    private String error;
    private ExpressiveAbout about;
    private LinearLayout listView;
    private boolean standaloneHeader;
    private final ActionBar actionBar = new ActionBar();
    // INSETS

    private void check(boolean condition, String message) {
        if (!condition) throw new AssertionError(message);
        passed++;
    }

    private void layout(View v, int width, int height) {
        v.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        v.measure(View.MeasureSpec.makeMeasureSpec(width, View.MeasureSpec.EXACTLY),
                View.MeasureSpec.makeMeasureSpec(height, height == 0 ? View.MeasureSpec.UNSPECIFIED : View.MeasureSpec.EXACTLY));
        v.layout(0, 0, v.getMeasuredWidth(), v.getMeasuredHeight());
    }

    private void save(View view, String name, int height) throws Exception {
        Bitmap bitmap = Bitmap.createBitmap(view.getWidth(), Math.min(view.getHeight(), height), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        canvas.drawColor(Theme.getColor(1, null));
        view.draw(canvas);
        try (OutputStream out = context.openFileOutput(name + ".png", 0)) {
            bitmap.compress(Bitmap.CompressFormat.PNG, 100, out);
        }
        bitmap.recycle();
    }

    private void checkText(View view) {
        if (view.getVisibility() != View.VISIBLE) return;
        if (view instanceof TextView t && t.length() > 0) {
            check(t.getLayout() != null && t.getLayout().getHeight() <= t.getHeight() + 1, "clipped " + t.getText());
        } else if (view instanceof ViewGroup group) {
            for (int i = 0; i < group.getChildCount(); i++) checkText(group.getChildAt(i));
        }
    }

    private String latestRelease() throws IOException {
        try (InputStream in = context.getAssets().open(FloatingDockConfig.tr("ru.md", "en.md"))) {
            return new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
        }
    }

    private void sheet(int width, int height, String id) throws Exception {
        String notes = FloatingDockConfig.tr("**Добавлено**\n- **Бейджи в групповых чатах** Справа от имени отправителя, до трёх. В личных чатах остаются в шапке.\n- **Выдача бейджей** Пункт «Выдать бейдж» в меню сообщения и в меню профиля. Только у владельца.\n- [Список изменений](https://example.org)\n**Исправлено**\n- Порядок бейджей: Бейджи больше не меняются местами после обновления.\n- Меню профиля: Пункты меню больше не обрезаются.",
                "**Added**\n- **Group badges** Up to three badges next to the sender’s name.\n- **Give a badge** Available to the owner in the message and profile menus.\n- [Release notes](https://example.org)\n**Fixed**\n- Badge order: Badges keep their order.\n- Profile menu: All items fit.");
        String history = latestRelease();
        int summaryStart = history.indexOf("\n## 1.9.5\n") + 1;
        int summaryEnd = history.indexOf("\n## ", summaryStart + 1);
        String[] release = history.substring(summaryStart, summaryEnd).split("\n", 2);
        String version = release[0].substring(3).trim();
        ChangelogActivity fragment = new ChangelogActivity(List.of(version, version + "-beta.2", "1.7.6", "1.7.5", "1.7.4", "1.7.3"),
                List.of(release[1], "- Older build details", "- Short", notes, notes, notes), 0);
        FrameLayout frame = (FrameLayout)fragment.createView(context);
        fragment.onInsets(dp(6),dp(30),dp(6),dp(24));
        layout(frame,width+dp(6)*2,height+dp(24));
        ExpressiveChangelog sheet = (ExpressiveChangelog)frame.getChildAt(0);
        check(sheet.getLeft()==dp(6) && sheet.getTop()==0 && sheet.getBottom()==frame.getHeight()-dp(24),"double top inset or hidden footer");
        check(fragment.actionBar.material,"missing changelog header");
        check(fragment.actionBar.symmetricTitlePill && fragment.actionBar.transparentHeaderSurface,
                "changelog title pill should be centered over a transparent header");
        int toolbarHeight = ActionBar.getCurrentActionBarHeight() + fragment.actionBar.getExtraHeight();
        check(((ScrollView) sheet.getChildAt(0)).getPaddingTop() == toolbarHeight,
                "changelog content should start below the toolbar");
        check(!((ScrollView) sheet.getChildAt(0)).getClipToPadding(),
                "changelog content should remain visible behind the toolbar when scrolling");
        check(frame.getChildAt(1).getHeight() == toolbarHeight + dp(24),
                "changelog fade should continue below the toolbar");
        MotionEvent center=MotionEvent.obtain(0,20,0,width/2f,dp(128),0);
        check(!fragment.isSwipeBackEnabled(center),"version strip drag may trigger fragment exit");center.recycle();
        check(sheet.getHeight()==height && sheet.getWidth()==width, "release notes not full screen");
        checkText(sheet);
        ViewGroup footer = (ViewGroup)sheet.getChildAt(1);
        View done = footer.getChildAt(0);
        ScrollView scroll = (ScrollView)sheet.getChildAt(0);
        check(footer.getBottom()==height && done.getHeight()>=dp(48) && footer.getTop()<scroll.getBottom(), "footer does not overlay the document");
        check(scroll.getPaddingBottom()>=footer.getHeight(),"last release note hidden by footer");
        save(sheet, "changelog-" + id, height);
        LinearLayout content = (LinearLayout)scroll.getChildAt(0);
        View stamp = ((LinearLayout)content.getChildAt(0)).getChildAt(0);
        check(stamp instanceof MorphingBadgeView, "changelog must use the shared morphing shape");
        ImageView mark = (ImageView)((ViewGroup)stamp).getChildAt(0);
        check(mark.getDrawable()!=null && mark.getRotation()==0f, "stationary hero check missing");
        check(Math.abs(mark.getLeft()+mark.getRight()-stamp.getWidth())<=1
                && Math.abs(mark.getTop()+mark.getBottom()-stamp.getHeight())<=1, "hero check is not centered");
        LinearLayout tabs = (LinearLayout)((HorizontalScrollView)content.getChildAt(1)).getChildAt(0);
        for(int i=0;i<tabs.getChildCount();i++){
            TextView chip=(TextView)tabs.getChildAt(i);
            check(chip.getPaddingLeft()>=dp(10)&&chip.getPaddingRight()>=dp(10)&&chip.getHeight()>=dp(48),"version padding");
        }
        LinearLayout sections = (LinearLayout)content.getChildAt(content.getChildCount() - 1);
        LinearLayout rows = (LinearLayout) sections.getChildAt(1);
        int expandedCount = rows.getChildCount();
        check(expandedCount > 2, "full overview must not hide extra notes behind More");
        View heading = sections.getChildAt(0);
        check(heading.performClick() && rows.getVisibility() == View.GONE, "collapse category");
        check(heading.performClick() && rows.getVisibility() == View.VISIBLE, "reopen category");
        layout(sheet, width, height);
        LinearLayout fixes = (LinearLayout)sections.getChildAt(sections.getChildCount()-1);
        checkText(sheet);
        scroll.scrollTo(0,content.getHeight());
        ViewGroup last=(ViewGroup)fixes.getChildAt(fixes.getChildCount()-1);
        String body=((TextView)last.getChildAt(last.getChildCount()-1)).getText().toString();
        check(release[1].trim().endsWith(body) && !body.isEmpty(), "last release note missing");
        Rect bounds=new Rect(0,0,last.getWidth(),last.getHeight());
        sheet.offsetDescendantRectToMyCoords(last,bounds);
        check(bounds.bottom<=footer.getTop() && bounds.top>=0,"last card behind footer");
        save(sheet,"changelog-last-"+id,height);
        scroll.scrollTo(0, dp(86));
        int offset = scroll.getScrollY();
        float y = sections.getTop() - offset + dp(6);
        float start = width - dp(54);
        for (int action : new int[]{MotionEvent.ACTION_DOWN,MotionEvent.ACTION_UP}) {
            MotionEvent e = MotionEvent.obtain(0, 50, action, action == 0 ? start : width - dp(36) - start, y, 0);
            scroll.dispatchTouchEvent(e);
            e.recycle();
        }
        layout(sheet, width, height);
        check(tabs.getChildAt(0).isSelected(), "a document swipe must not select the next version");
        tabs.getChildAt(2).performClick();layout(sheet,width,height);
        check(sections.getChildAt(1).getAlpha()==1f,"content hidden after version change");
        save(sheet,"changelog-middle-"+id,height);
        check(tabs.getChildAt(2).isSelected()&&!tabs.getChildAt(1).isSelected()&&!tabs.getChildAt(3).isSelected(),"version selection");
        tabs.getChildAt(0).performClick();
        layout(sheet, width, height);
        rows = (LinearLayout)sections.getChildAt(1);
        check(rows.getChildCount() == expandedCount && scroll.getScrollY() == offset, "restore page and scroll");
        TextView archive = (TextView)content.getChildAt(2);
        check(archive.getVisibility() == View.VISIBLE && archive.performClick(), "build archive is separate");
        layout(sheet, width, height);
        check(tabs.getChildAt(0).isSelected() && sections.getChildCount() == 2, "archive should stay in the same version");
        check(archive.performClick(), "return to overview");
        layout(sheet, width, height);
        check(((LinearLayout)sections.getChildAt(1)).getChildCount() == expandedCount, "restore full overview");
        done.performClick();
        check(!done.isEnabled() && fragment.isFinished, "double acknowledgement");
        BuiltInFeatures.enabled=false;
        ChangelogActivity plain=new ChangelogActivity(List.of(version),List.of(release[1]),0);
        layout(plain.createView(context),width,height);
        check(!plain.actionBar.material && plain.fragmentView.getHeight()==height,"regular theme full screen");
        check(!plain.actionBar.symmetricTitlePill && !plain.actionBar.transparentHeaderSurface,
                "regular changelog should keep its usual header");
        plain.actionBar.click.onItemClick(-1);check(plain.isFinished,"header back action");
        BuiltInFeatures.enabled=true;
    }

    private void profile(int width, int height, String id, boolean group) throws Exception {
        List<Integer> clicks = new ArrayList<>();
        ExpressiveProfile profile = new ExpressiveProfile(context, null, group, (key, anchor) -> clicks.add(key));
        ExpressiveStyle palette = profile.colors;
        check(ColorUtils.calculateContrast(palette.text, palette.hero) >= 4.5 &&
                ColorUtils.calculateContrast(palette.secondary, palette.hero) >= 4.5, "title contrast");
        int mask = 1 << KEY_MESSAGE | 1 << KEY_NOTIFICATION;
        mask |= group ? 1 << KEY_VOICE_CHAT | 1 << KEY_STORY | 1 << KEY_LEAVE : 1 << KEY_CALL | 1 << KEY_VIDEO;
        profile.bind(mask, true, false);
        int bar = dp(56), bottom = bar + dp(208);
        profile.position(bar, bottom, false, 1);
        LinearLayout page = new LinearLayout(context);
        page.setOrientation(LinearLayout.VERTICAL);
        FrameLayout header = new FrameLayout(context) {
            @Override public void onDraw(Canvas canvas) {
                canvas.save();
                profile.clipHeader(canvas, width, bar, bottom);
                profile.drawHeader(canvas, width, bar, bottom);
                canvas.restore();
            }
        };
        header.setWillNotDraw(false);
        page.addView(header, -1, bottom);
        int avatar = ExpressiveProfile.avatarSize(width);
        FrameLayout.LayoutParams photo = new FrameLayout.LayoutParams(avatar, avatar, Gravity.START);
        photo.setMarginStart(dp(32));
        photo.topMargin = bar + (dp(144) - avatar) / 2;
        header.addView(ExpressiveStyle.badge(context, R.drawable.msg_openprofile, palette.pastel(-30), 8, 20), photo);
        int titleWidth = ExpressiveProfile.titleWidth(width);
        FrameLayout.LayoutParams position = new FrameLayout.LayoutParams(titleWidth, -2, Gravity.START);
        position.setMarginStart(ExpressiveProfile.titleStart(width));
        position.topMargin = bar + dp(50);
        TextView name = ExpressiveStyle.label(context, group ? "materialless" : "Alexandra Topolskaya", 19, palette.text, true);
        name.setSingleLine(); name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        header.addView(name, position);
        header.addView(profile.primary, -1, dp(74));
        LinearLayout grid = new LinearLayout(context);
        profile.bindTiles(grid);
        page.addView(grid, -1, -2);
        page.addView(group ? profile.addMember(context) : profile.addContact(context), -1, -2);
        layout(page, width, 0);
        checkText(page);
        check(profile.primary.getVisibility() == View.VISIBLE && profile.primary.getChildCount() == 2, "primary controls");
        check(profile.primary.getClipBounds() == null || profile.primary.getClipBounds().width() == width, "pre-layout clip");
        save(page, (group ? "group-" : "profile-") + id, height);
        for (int i=0; i<2; i++) profile.primary.getChildAt(i).performClick();
        for (int i=0; i<grid.getChildCount(); i++) {
            LinearLayout pair = (LinearLayout)grid.getChildAt(i);
            check(pair.getHeight() >= dp(90), "tile collapsed");
            for (int j = 0; j < pair.getChildCount(); j++) {
                View tile = pair.getChildAt(j);
                Bitmap background = Bitmap.createBitmap(tile.getWidth(), tile.getHeight(), Bitmap.Config.ARGB_8888);
                tile.getBackground().draw(new Canvas(background));
                check(Color.alpha(background.getPixel(tile.getWidth() / 2, tile.getHeight() / 2)) == 255, "profile tile missing surface");
                background.recycle();
                tile.performClick();
            }
        }
        int observed = 0;
        for (int key : clicks) observed |= 1 << key;
        check(observed == mask && clicks.size() == Integer.bitCount(mask), "missing or duplicate action " + clicks);
        profile.position(bar, bottom, true, 1);
        check(profile.primary.getVisibility()==View.VISIBLE && profile.primary.getAlpha()==1f,"gallery replaced primary controls");
        float previous=1f;
        for(int dy:new int[]{90,74,64,36,22}){
            profile.position(bar, bar + dp(dy), false, 1);
            float current=profile.primary.getAlpha();
            check(profile.primary.getVisibility()==View.VISIBLE && current>0 && current<=previous,"lost actions at "+dy);
            if(dy<=36)check(current<previous && current<1,"opaque controls outside the card at "+dy);
            previous=current;
        }
        profile.position(bar, bar, false, 1);
        check(profile.primary.getVisibility() != View.VISIBLE, "fully collapsed actions remain clickable");
        profile.position(bar, bottom, false, 1);
        profile.bind(1 << KEY_JOIN | 1 << KEY_REPORT, false, false);
        profile.bindTiles(grid);
        check(profile.primary.getChildCount() == 1 && grid.getChildCount() == 1, "restricted actions");
        FrameLayout detail = new FrameLayout(context);
        profile.decorateDetail(detail, R.drawable.msg_info, 40);
        profile.decorateDetail(detail, R.drawable.msg_link, 60);
        layout(detail, width, dp(60));
        View icon = detail.getChildAt(0);
        check(detail.getChildCount() == 1 && icon.getLeft() >= 0 && icon.getRight() <= width, "recycled detail");
    }

    private void selfProfile(int width, String id) throws Exception {
        List<Integer> clicked=new ArrayList<>();
        ExpressiveProfile profile=new ExpressiveProfile(context,null,false,(key,anchor)->clicked.add(key));
        ExpressiveStyle c=profile.colors;
        int bar=dp(60),bottom=bar+dp(208),avatar=ExpressiveProfile.avatarSize(width);
        LinearLayout page=new LinearLayout(context);page.setOrientation(LinearLayout.VERTICAL);page.setBackgroundColor(c.canvas);
        FrameLayout hero=new FrameLayout(context){
            @Override protected void onDraw(Canvas canvas){profile.drawHeader(canvas,getWidth(),bar,bottom);}
        };
        hero.setWillNotDraw(false);page.addView(hero,-1,bottom);
        hero.addView(new ProfileHeader(context),-1,bar);
        for(int side:new int[]{Gravity.LEFT,Gravity.RIGHT}) {
            ImageView control=new ImageView(context);control.setImageResource(side==Gravity.LEFT?R.drawable.outline_header_qr_24:R.drawable.ic_ab_other);
            control.setColorFilter(c.text);
            FrameLayout.LayoutParams icon=new FrameLayout.LayoutParams(dp(24),dp(24),side|Gravity.TOP);
            icon.leftMargin=icon.rightMargin=ChatHeaderUiHelper.getEdgeMargin()+dp(11);icon.topMargin=dp(16);hero.addView(control,icon);
        }
        FrameLayout.LayoutParams portrait=new FrameLayout.LayoutParams(avatar,avatar,Gravity.START);
        portrait.setMarginStart(dp(32));portrait.topMargin=bar+(dp(144)-avatar)/2;
        TextView initial=ExpressiveStyle.label(context,"Д",30,0xffffffff,true);initial.setGravity(Gravity.CENTER);
        initial.setBackground(new android.graphics.drawable.GradientDrawable(android.graphics.drawable.GradientDrawable.Orientation.TOP_BOTTOM,new int[]{0xfffb85a3,0xffc64173}));
        Path mask=new Path();ExpressiveProfile.avatarMask(mask,avatar,avatar,0);
        initial.setOutlineProvider(new ViewOutlineProvider(){public void getOutline(View view,Outline outline){outline.setPath(mask);}});
        initial.setClipToOutline(true);
        FrameLayout clipped=new FrameLayout(context){@Override protected void dispatchDraw(Canvas canvas){canvas.save();canvas.clipPath(mask);super.dispatchDraw(canvas);canvas.restore();}};
        clipped.addView(initial,-1,-1);hero.addView(clipped,portrait);
        TextView name=ExpressiveStyle.label(context,"Даня",23,c.text,true);
        TextView status=ExpressiveStyle.label(context,"в сети",14,c.secondary,false);
        for (TextView text:new TextView[]{name,status}) {
            FrameLayout.LayoutParams pos=new FrameLayout.LayoutParams(ExpressiveProfile.titleWidth(width),-2,Gravity.START);
            pos.setMarginStart(ExpressiveProfile.titleStart(width));pos.topMargin=bar+dp(text==name?46:79);
            text.setTextSize(android.util.TypedValue.COMPLEX_UNIT_DIP,text==name?23:14);
            hero.addView(text,pos);
        }
        TextView level=ExpressiveStyle.label(context,"1",12,c.text,true);level.setGravity(Gravity.CENTER);
        level.setBackground(ExpressiveStyle.shape(c.surface,15,15));
        FrameLayout.LayoutParams tag=new FrameLayout.LayoutParams(dp(28),dp(28),Gravity.TOP|Gravity.LEFT);
        float avatarLeft=LocaleController.isRTL?width-avatar-dp(32):dp(32);
        tag.leftMargin=Math.round(ExpressiveProfile.levelX(avatarLeft,avatar))+dp(8);tag.topMargin=Math.round(ExpressiveProfile.levelY(portrait.topMargin,avatar))+dp(8);
        hero.addView(level,tag);
        profile.bind(1<<KEY_EDIT_INFO|1<<KEY_SET_PHOTO,true,false);
        profile.position(bar,bottom,false,1);hero.addView(profile.primary,-1,dp(74));
        TLRPC.Document doc=new TLRPC.Document();doc.id=104;
        TLRPC.TL_documentAttributeAudio track=new TLRPC.TL_documentAttributeAudio();
        track.title="Лунный свет";track.performer="Fjord";doc.attributes.add(track);
        ProfileMusicCard music=new ProfileMusicCard(context,null,1,true);music.set(doc,0);page.addView(music,-1,-2);
        LinearLayout.LayoutParams line=ExpressiveStyle.row(-1,-2,0,12);line.leftMargin=line.rightMargin=dp(14);
        LinearLayout info=new LinearLayout(context);info.setOrientation(LinearLayout.VERTICAL);info.setBackground(ExpressiveStyle.shape(c.surface,24,24));
        page.addView(info,new LinearLayout.LayoutParams(line));
        String[] labels={"О себе","Имя пользователя","День рождения"}, values={"Играю на гитаре","@example","11 августа"};
        for(int i=0;i<3;i++){
            FrameLayout cell=new FrameLayout(context);cell.setMinimumHeight(dp(62));info.addView(cell,-1,-2);
            LinearLayout content=new LinearLayout(context);content.setOrientation(LinearLayout.VERTICAL);content.setPaddingRelative(dp(70),dp(10),dp(12),dp(10));
            content.addView(ExpressiveStyle.label(context,values[i],16,c.text,false));content.addView(ExpressiveStyle.label(context,labels[i],13,c.secondary,false));
            cell.addView(content,new FrameLayout.LayoutParams(-1,-2,Gravity.CENTER_VERTICAL));
            if(i==0){FrameLayout.LayoutParams tagPos=new FrameLayout.LayoutParams(dp(42),dp(42),Gravity.START|Gravity.CENTER_VERTICAL);tagPos.setMarginStart(dp(16));cell.addView(ExpressiveProfile.detailBadge(context,R.drawable.msg_log,c.pastel(-42),2),tagPos);}
            else profile.decorateDetail(cell,i==1?R.drawable.msg_link:R.drawable.msg_calendar,i==1?184:-45);
        }
        ScrollSlidingTextTabStrip tabs=new ScrollSlidingTextTabStrip(context);tabs.setUseMinimalWidth(true);tabs.setMaterialProfile();
        tabs.addTextTab(0,"Публикации");tabs.addTextTab(1,"Архив публикаций");tabs.addTextTab(2,"Подарки");tabs.finishAddingTabs();page.addView(tabs,ExpressiveStyle.row(-1,dp(50),0,8));
        TextView empty=ExpressiveStyle.label(context,"Публикаций пока нет",16,c.secondary,true);empty.setGravity(Gravity.CENTER);page.addView(empty,ExpressiveStyle.row(-1,dp(110),0,0));
        layout(page,width,0);checkText(page);
        check(level.getBottom()+dp(8)<profile.primary.getY()+profile.primary.getPaddingTop(),"level covers edit button");
        check(level.getRight()<=name.getLeft()||level.getLeft()>=name.getRight(),"level covers name");
        check(profile.primary.getChildAt(1).getWidth()==profile.primary.getChildAt(1).getHeight(),"camera not round");
        if(width>=dp(384))check(!tabs.canScrollHorizontally(1)&&!tabs.canScrollHorizontally(-1),"unnecessary media overflow");
        for(int i=0;i<2;i++)profile.primary.getChildAt(i).performClick();
        check(clicked.equals(List.of(KEY_EDIT_INFO,KEY_SET_PHOTO)),"self actions");
        save(page,"self-"+id,page.getHeight());
        int[] taps={0,0};music.setOnCardClickListener(()->taps[0]++);music.setOnCardLongClickListener(()->taps[1]++);
        music.getChildAt(0).performClick();music.getChildAt(0).performLongClick();
        check(Arrays.equals(taps,new int[]{1,1}),"music actions");
        MediaController player=MediaController.getInstance();player.track=new MessageObject();player.track.document=doc;
        Bitmap still=Bitmap.createBitmap(width,music.getHeight(),Bitmap.Config.ARGB_8888);music.draw(new Canvas(still));
        for(int state:new int[]{0,1,2,3}) {
            player.track.currentAccount=state==0?0:1; player.paused=state==2;player.track.document=state==3?new TLRPC.Document():doc;
            music.didReceivedNotification(NotificationCenter.messagePlayingPlayStateChanged,1);
            Bitmap now=Bitmap.createBitmap(width,music.getHeight(),Bitmap.Config.ARGB_8888);music.draw(new Canvas(now));
            check(now.sameAs(still)==(state!=1),"incorrect music playback badge "+state);
            if(state==1) save(music,"audio-"+id,music.getHeight());now.recycle();
        }
        player.track=null;still.recycle();
        track.title="Концерт для фортепиано с оркестром. Часть первая";music.set(doc,0);layout(music,width,0);
        ViewGroup row=(ViewGroup)((ViewGroup)music.getChildAt(0)).getChildAt(0);
        View copy=row.getChildAt(1),audio=row.getChildAt(2);
        check(copy.getWidth()>dp(64)&&audio.getWidth()==dp(44)&&!Rect.intersects(new Rect(copy.getLeft(),0,copy.getRight(),1),new Rect(audio.getLeft(),0,audio.getRight(),1)),"music text under playback");
        ProfileMusicCard regular=new ProfileMusicCard(context,null,1,false);regular.set(doc,0);layout(regular,width,0);
        check(((ViewGroup)((ViewGroup)regular.getChildAt(0)).getChildAt(0)).getChildCount()==2,"classic music layout");
    }

    private void mediaTabs(int width, String id) throws Exception {
        ScrollSlidingTextTabStrip tabs=new ScrollSlidingTextTabStrip(context);
        tabs.setPadding(0,dp(7),0,dp(7));
        tabs.setClipToPadding(false);
        tabs.setUseMinimalWidth(true);
        tabs.setBlurredBackground(new BlurredBackgroundDrawable());
        tabs.setOpen(false);
        tabs.setMaterialProfile();
        int[] selected={-1};
        tabs.setDelegate(new ScrollSlidingTextTabStrip.ScrollSlidingTabStripDelegate(){
            public void onPageSelected(int page,boolean forward){selected[0]=page;}
            public void onPageScrolled(float p){}
        });
        int count=0;
        for(String text:List.of("Медиа","Файлы","Голосовые","Ссылки","Опросы","Музыка"))tabs.addTextTab(10+count++,text);
        tabs.finishAddingTabs();
        layout(tabs,width,dp(50));
        RectF clip=new RectF();
        tabs.clipPath.computeBounds(clip,true);
        check(clip.width()>=width-dp(30) && clip.height()>=dp(34),"media clipped before first draw: "+clip);
        checkText(tabs);
        View first=tabs.getTabsContainer().getChildAt(0);
        check(first.getHeight()>=dp(34),"tab height "+first.getHeight());
        Bitmap bitmap=Bitmap.createBitmap(width,dp(50),Bitmap.Config.ARGB_8888);
        Canvas render = new Canvas(bitmap);
        render.translate(-tabs.getScrollX(), 0);
        tabs.draw(render);
        int ink=0;
        for(int y=dp(9);y<dp(41);y++) for(int x=dp(16);x<width-dp(16);x++){
            int pixel=bitmap.getPixel(x,y);
            if(Color.alpha(pixel)>240 && (Theme.dark ? ColorUtils.calculateLuminance(pixel)>.5 : ColorUtils.calculateLuminance(pixel)<.25)) ink++;
        }
        check(bitmap.getPixel(dp(25),dp(25))!=0 && bitmap.getPixel(width-dp(25),dp(25))!=0,"media background moved");
        try (OutputStream out = context.openFileOutput("media-"+id+".png",0)) {
            bitmap.compress(Bitmap.CompressFormat.PNG,100,out);
        }
        bitmap.recycle();
        check(ink>dp(35),"no visible tab labels, pixels="+ink+" bounds="+first+" parent="+tabs.getTabsContainer()+" text="+((TextView)first).getText()+" scroll="+tabs.getScrollX()+" left="+((TextView)first).getLayout().getLineLeft(0));
        tabs.setOpen(true);
        layout(tabs,width,dp(50));
        tabs.selectTabWithId(12,1,true);
        check(tabs.getCurrentTabId()==12 && tabs.getTabsContainer().getChildAt(2).getWidth()>dp(70),"voice tab not selected");
        tabs.getTabsContainer().getChildAt(3).performClick();
        check(selected[0]==13,"tap selected wrong page");
        tabs.scrollTo(15);
        check(tabs.getCurrentTabId()==15 && selected[0]==15,"programmatic page change");
        var cached=tabs.removeTabs();
        tabs.addTextTab(15,"Музыка",cached); tabs.addTextTab(12,"Голосовые",cached);
        tabs.finishAddingTabs();
        layout(tabs,width,dp(50));
        check(tabs.getCurrentTabId()==15 && tabs.getCurrentPosition()==0,"reordered tabs");
        tabs.getTabsContainer().getChildAt(1).performClick();
        check(selected[0]==12 && tabs.isEnabled(),"voice action after refresh");
        cached=tabs.removeTabs();tabs.addTextTab(15,"Музыка",cached);tabs.finishAddingTabs();layout(tabs,width,dp(50));
        check(tabs.getCurrentPosition()==0 && tabs.getCurrentTabId()==15,"removed active tab");
        tabs.scrollTo(404);check(tabs.getCurrentTabId()==15,"missing page changed selection");
        ScrollSlidingTextTabStrip regular=new ScrollSlidingTextTabStrip(context);
        regular.setUseMinimalWidth(true);regular.setBlurredBackground(new BlurredBackgroundDrawable());regular.setOpen(false);
        regular.addTextTab(1,"Медиа");regular.addTextTab(2,"Голосовые");regular.finishAddingTabs();layout(regular,width,dp(50));
        regular.scrollTo(2);check(regular.isEnabled() && regular.getCurrentTabId()==2,"regular tab switch");
    }

    private void profileDetails(int width,String id)throws Exception{
        ExpressiveProfile p=new ExpressiveProfile(context,null,false,(key,v)->{});
        int bar=dp(56),edge=ChatHeaderUiHelper.getEdgeMargin(),radius=ChatHeaderUiHelper.getPlateBottomRadius();
        ProfileHeader controls=new ProfileHeader(context);layout(controls,width,bar);
        Bitmap b=Bitmap.createBitmap(width,bar+dp(230),Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(b);
        int[] baseline=new int[width*bar],next=new int[width*bar];
        var plate=PlateStyle.header(controls,new BlurredBackgroundDrawableViewFactory(),null);
        plate.setBounds(0,0,width,bar);
        for(int d:new int[]{208,155,130,84,73,32,14,7,5,1,0,1,36,120}){
            b.eraseColor(0);plate.draw(canvas);
            canvas.save();p.clipCard(canvas,width,bar,bar+dp(d));canvas.drawColor(Color.MAGENTA);canvas.restore();
            controls.draw(canvas);
            b.getPixels(next,0,width,0,0,width,bar);
            if(d==208)System.arraycopy(next,0,baseline,0,next.length);
            check(Arrays.equals(baseline,next),"profile header changed during collapse "+d);
            check(b.getPixel(0,bar-1)==0 && b.getPixel(width-1,bar-1)==0 && b.getPixel(width/2,bar-1)==Theme.getColor(4,null),"header corner");
            check(b.getPixel(edge+dp(23),bar/2)==Theme.getColor(4,null) && b.getPixel(width-edge-dp(23),bar/2)==Theme.getColor(4,null),"opaque buttons");
        }
        b.eraseColor(0);controls.draw(canvas);
        check(b.getPixel(width/2,bar/2)==0 && Color.alpha(b.getPixel(edge+dp(23),bar/2))==255,"gallery header");
        b.recycle();
        LinearLayout page=new LinearLayout(context);page.setOrientation(LinearLayout.VERTICAL);
        GiftRow gifts=new GiftRow(context,p);gifts.setMaterialRow(0,dp(134),false);page.addView(gifts,-1,dp(134));
        FrameLayout pills=new FrameLayout(context);ProfileMusicView music=new ProfileMusicView(context,null);
        ProfileBalanceView balance=new ProfileBalanceView(context,null);
        ProfileMusicView seals=new ProfileMusicView(context,null,R.drawable.msg_emoji_gem);
        seals.setVisibility(View.GONE);
        music.setTrailingView(seals);seals.setTrailingView(balance);music.setMaterialStyle(p.colors);
        music.setText("Fjord"," — Лунный свет");seals.setText("Печати 8","");balance.setBalance(1234500000000L);music.updatePosition(dp(4),dp(48));
        pills.addView(music,-1,-2);pills.addView(seals,-1,-2);pills.addView(balance,-1,-2);page.addView(pills,-1,dp(48));
        FrameLayout address=new FrameLayout(context);address.setBackground(ExpressiveStyle.shape(p.colors.surface,22,22));
        ProfileLocationCell cell=new ProfileLocationCell(context,null);cell.setMaterialStyle();address.addView(cell,-1,-2);
        p.decorateDetail(address,R.drawable.msg_info,82);
        TLRPC.TL_businessLocation place=new TLRPC.TL_businessLocation();place.geo_point=new Object();place.address="Набережная, 12";
        cell.set(place,false);page.addView(address,-1,-2);page.addView(p.addContact(context),-1,-2);
        layout(page,width,0);checkText(page);save(page,"details-"+id,page.getHeight());
        RectF song=new RectF(),wallet=new RectF();music.getButtonBoundsOnScreen(song);balance.getButtonBoundsOnScreen(wallet);
        check(song.left>0&&wallet.right<width&&!RectF.intersects(song,wallet)&&wallet.height()>=dp(35),"Gram bounds "+song+wallet);
        int[] taps={0};balance.setOnClickListener(v->taps[0]++);
        touch(balance,wallet.centerX(),wallet.centerY(),wallet.centerX());
        touch(balance,wallet.centerX(),wallet.centerY(),0);
        check(taps[0]==1,"Gram press outside");
        music.setLevelVisible(true);
        TextView rating=ExpressiveStyle.label(context,"12",14,p.colors.text,true);
        rating.setGravity(Gravity.CENTER);rating.setBackground(ExpressiveStyle.shape(p.colors.hero,22,22));
        pills.addView(rating,new FrameLayout.LayoutParams(dp(44),dp(44),Gravity.LEFT|Gravity.CENTER_VERTICAL));
        int[] releases={0};rating.setOnTouchListener((v,e)->{if(e.getAction()==MotionEvent.ACTION_UP)releases[0]++;return true;});
        int[] sealTaps={0};seals.setOnClickListener(v->sealTaps[0]++);
        for(int bits:new int[]{3,2,1,0,3,5,6,4}){
            music.setVisibility((bits&1)==0?View.GONE:View.VISIBLE);
            balance.setVisibility((bits&2)==0?View.GONE:View.VISIBLE);
            seals.setVisibility((bits&4)==0?View.GONE:View.VISIBLE);
            rating.setTranslationX(music.levelLeft(width));
            layout(pills,width,dp(48));
            save(pills,"level-"+bits+"-"+id,dp(48));
            RectF level=new RectF(rating.getX(),0,rating.getX()+rating.getWidth(),dp(48));
            check(level.left>=0&&level.right<=width,"level offscreen "+level);
            for(ProfileMusicView pill:new ProfileMusicView[]{music,balance,seals}){
                if(pill.getVisibility()!=View.VISIBLE)continue;
                RectF area=new RectF();pill.getButtonBoundsOnScreen(area);
                check(!RectF.intersects(area,level)&&area.left>=0&&area.right<=width,"pill overlap "+area+level);
                check(LocaleController.isRTL ? area.left>=level.right : area.right<=level.left,"level direction");
                if(pill==balance){int n=taps[0];touch(pills,area.centerX(),area.centerY(),area.centerX());check(n+1==taps[0],"Gram not reachable");}
                if(pill==seals){int n=sealTaps[0];touch(pills,area.centerX(),area.centerY(),area.centerX());check(n+1==sealTaps[0],"Showcase not reachable");}
                for(ProfileMusicView other:new ProfileMusicView[]{music,balance,seals}){
                    if(other==pill||other.getVisibility()!=View.VISIBLE)continue;
                    RectF otherArea=new RectF();other.getButtonBoundsOnScreen(otherArea);
                    check(!RectF.intersects(area,otherArea),"compact pills overlap "+area+otherArea);
                }
            }
            int n=releases[0];touch(pills,level.centerX(),level.centerY(),level.centerX());check(n+1==releases[0],"level touch missed");
        }
        for(var gift:gifts.gifts){
            float x=gift.bounds.centerX(),y=gift.bounds.centerY();
            check(gifts.getGiftUnder(x,y)==gift,"gift hit mismatch");touch(gifts,x,y,x);
        }
        check(gifts.clicks==3,"gifts not clickable");
        var first = gifts.gifts.get(0);
        float before = first.bounds.centerX();
        gifts.materialPortraitOnRight = true;
        Bitmap mirrored = Bitmap.createBitmap(width, dp(134), Bitmap.Config.ARGB_8888);
        gifts.draw(new Canvas(mirrored));
        check(Math.abs(first.bounds.centerX() + before - width) < 1f, "gift shelf must mirror with the portrait");
        touch(gifts, first.bounds.centerX(), first.bounds.centerY(), first.bounds.centerX());
        check(gifts.clicks == 4, "mirrored gifts not clickable");
        mirrored.recycle();
        gifts.setMaterialRow(0,dp(134),true);
        check(gifts.getGiftUnder(first.bounds.centerX(),first.bounds.centerY())==null,"invisible gift");
        int mapWidth=cell.getChildAt(0).getWidth();place.geo_point=null;cell.set(place,false);layout(page,width,0);
        check(cell.getChildAt(0).getWidth()>mapWidth,"stale map space");
    }

    private void touch(View view,float x,float y,float end){
        for(int a:new int[]{0,1}){
            MotionEvent e=MotionEvent.obtain(1,5,a,a==0?x:end,y,0);view.dispatchTouchEvent(e);e.recycle();
        }
    }

    private void about(int width, int height, String id) throws Exception {
        listView = new LinearLayout(context);
        FrameLayout root = new FrameLayout(context);
        root.addView(listView, -1, -2);
        listView.setOrientation(LinearLayout.VERTICAL);
        about = null;
        standaloneHeader = false;
        onInsets(0, dp(44), 0, dp(25));
        check(listView.getPaddingTop() == 0, "classic top gap");
        about = new ExpressiveAbout(context, url -> {}, key -> Theme.getColor(key, null));
        about.setVersions("v1.7.6-8b6ad36", "234", "1.4.6.5", "1326");
        ArrayList<UItem> items = new ArrayList<>();
        about.addTo(items);
        for (UItem i:items) listView.addView(i.view, -1, -2);
        standaloneHeader = true;
        actionBar.occupyStatusBar = true;
        int toolbarHeight = ActionBar.getCurrentActionBarHeight() + actionBar.getExtraHeight();
        // BaseFragment owns standalone header insets now, for both About and Statistics.
        BaseFragmentSimpleGlass.setListViewParams(listView, dp(44), dp(25), toolbarHeight + dp(8), 0);
        onInsets(dp(2), dp(44), dp(4), dp(25));
        BaseFragmentSimpleGlass.setListViewParams(listView, dp(44), dp(25), toolbarHeight + dp(8), 0);
        onInsets(dp(2), dp(20), dp(4), dp(25));
        layout(listView, width, 0);
        ViewGroup first = (ViewGroup)listView.getChildAt(0);
        FrameLayout.LayoutParams listParams = (FrameLayout.LayoutParams) listView.getLayoutParams();
        int toolbar = dp(44) + toolbarHeight;
        check(listParams.topMargin < 0 && listParams.topMargin + listView.getPaddingTop() == toolbar + dp(8),
                "About list should scroll under the toolbar and start below it");
        check(first.getTop() + first.getChildAt(0).getTop() - listView.getPaddingTop() <= dp(13)
                && first.getHeight() > dp(130), "About title or gap");
        check(listParams.bottomMargin + listView.getPaddingBottom() == dp(25), "lost bottom inset");
        check(listParams.topMargin + listView.getPaddingTop() == toolbar + dp(8),
                "transient status inset changed stable header geometry");
        checkText(listView);
        save(listView, "about-" + id, height);
        FrameLayout bar=new FrameLayout(context);
        bar.setBackground(PlateStyle.header(bar,null,null));
        int h=dp(32)+dp(56)/2+ChatHeaderUiHelper.getPlateBottomRadius();
        layout(bar,width,h);
        Bitmap result=Bitmap.createBitmap(width,h,Bitmap.Config.ARGB_8888);
        bar.draw(new Canvas(result));
        int corner=Theme.getColor(Theme.key_windowBackgroundGray,null);
        check(result.getPixel(1,h-2)==corner && result.getPixel(width-2,h-2)==corner,"standalone header corners");
        check(result.getPixel(width/2,h-2)!=corner,"missing plate");
        int delta=0;
        for(int i=0;i<dp(32);i++)for(int j=0;j<dp(32);j++){
            int left=result.getPixel(i,h-1-j),right=result.getPixel(width-1-i,h-1-j);
            if(Math.abs(Color.red(left)-Color.red(right))>5)delta++;
        }
        check(delta<=dp(10),"different corner radii");result.recycle();
        ViewGroup hero=(ViewGroup)((ViewGroup)((ViewGroup)first.getChildAt(0)).getChildAt(0)).getChildAt(0);
        check(hero.getChildAt(0).getWidth()>=dp(60),"small About icon");
    }

    private void updates(int width,String id)throws Exception{
        LinearLayout column=new LinearLayout(context);column.setOrientation(LinearLayout.VERTICAL);
        TextView status=UpdateTitle.addStatusTitle(context,column);
        for(int room:new int[]{dp(120),width-dp(166),dp(285)}){
            status.setText(UpdateTitle.currentTitle());layout(column,room,0);
            int height=column.getMeasuredHeight();
            status.setText(UpdateTitle.checkingTitle());layout(column,room,0);
            check(column.getMeasuredHeight()==height&&status.getHeight()<=height,"status height changed "+room);
        }
        String raw=latestRelease();
        ChangelogSections notes=new ChangelogSections(context);
        notes.setPadding(dp(12),dp(8),dp(12),dp(12));
        notes.update("one",raw,null);layout(notes,width,0);
        checkText(notes);
        check(notes.getChildCount()>=7 && notes.getChildAt(0) instanceof TextView,"version and separate sections");
        int expandedIndex = -1;
        for (int i = 2; i < notes.getChildCount() - 1; i += 2) {
            LinearLayout candidate = (LinearLayout) notes.getChildAt(i);
            if (candidate.getChildCount() == 3 && candidate.getChildAt(2).isClickable()) {
                expandedIndex = i;
                break;
            }
        }
        check(expandedIndex >= 0, "missing expandable group");
        int collapsedIndex = notes.getChildCount() - 1;
        LinearLayout added = (LinearLayout) notes.getChildAt(expandedIndex);
        LinearLayout changed = (LinearLayout) notes.getChildAt(collapsedIndex);
        check(added.getChildAt(2).performClick(), "expand changes");
        int count = added.getChildCount();
        check(count > 3, "missing expanded changes");
        notes.getChildAt(collapsedIndex - 1).performClick();
        layout(notes, width, 0);
        check(changed.getVisibility() == View.GONE && added.getVisibility() == View.VISIBLE, "collapse affected sibling");
        for (int percent = 0; percent <= 100; percent++) notes.update("one", raw, null);
        check(added == notes.getChildAt(expandedIndex) && added.getChildCount() == count && changed.getVisibility() == View.GONE, "progress reset sections");
        save(notes, "updates-" + id, dp(1024));
        notes.getChildAt(collapsedIndex - 1).performClick();
        check(changed.getVisibility() == View.VISIBLE, "reopen changes");
        notes.update("two","## 1.7.7\n### Fixed\n- One\n\n## 1.7.6\n**Added**\n- [Link](https://example.org)",null);
        layout(notes,width,0);
        check(notes.getChildCount()==6 && ((TextView)notes.getChildAt(3)).getText().toString().equals("1.7.6"),"multiple release headers");
        check(notes.getChildAt(5).getVisibility()==View.VISIBLE,"new release inherited previous collapse");
    }

    private void actions(int width) {
        ExpressiveProfile shortcut = new ExpressiveProfile(context, null, false, (key, anchor) -> {});
        shortcut.bind(1 << KEY_MESSAGE | 1 << KEY_CALL, false, false);
        List<String> shortcutClicks = new ArrayList<>();
        shortcut.setLeadingShortcut(R.drawable.msg_gift_premium, "Gift", v -> shortcutClicks.add("gift"), v -> {
            shortcutClicks.add("manage");
            return true;
        }, false);
        check(shortcut.primary.getChildCount() == 3, "missing leading profile shortcut");
        shortcut.primary.getChildAt(0).performClick();
        shortcut.primary.getChildAt(0).performLongClick();
        check(shortcutClicks.equals(List.of("gift", "manage")), "profile shortcut actions");
        View originalMain = shortcut.primary.getChildAt(1);
        View originalCall = shortcut.primary.getChildAt(2);
        shortcut.bind(1 << KEY_MESSAGE | 1 << KEY_CALL, true, true);
        check(shortcut.primary.getChildAt(1) == originalMain && shortcut.primary.getChildAt(2) == originalCall,
                "notification/palette refresh replaced live profile controls");
        shortcut.setLeadingShortcut(0, null, null, null, false);
        check(shortcut.primary.getChildCount() == 2, "profile shortcut remains after hiding");
        check(shortcut.primary.getChildAt(0) == originalMain && shortcut.primary.getChildAt(1) == originalCall,
                "removing leading shortcut must not replace neighbors");

        int[][] cases = {
                {KEY_JOIN, KEY_DISCUSS, KEY_REPORT, KEY_SHARE},
                {KEY_NOTIFICATION, KEY_DISCUSS, KEY_STREAM, KEY_LEAVE},
                {KEY_NOTIFICATION, KEY_GIFT, KEY_SHARE, KEY_REPORT},
                {KEY_NOTIFICATION, KEY_STORY, KEY_VOICE_CHAT},
                {KEY_MESSAGE, KEY_NOTIFICATION, KEY_SHARE, KEY_STOP},
                {KEY_EDIT_INFO, KEY_SET_PHOTO, KEY_SETTINGS, KEY_EDIT_USERNAME},
                {KEY_MESSAGE, KEY_NOTIFICATION}
        };
        for (int i=0;i<cases.length;i++) {
            List<Integer> clicks = new ArrayList<>();
            ExpressiveProfile p = new ExpressiveProfile(context, null, false, i < 4, i == 6, (key, view) -> clicks.add(key));
            int mask = 0;
            for (int key : cases[i]) mask |= 1 << key;
            p.bind(mask, false, false);
            p.bind(mask, true, true);
            layout(p.primary, width, dp(74));
            checkText(p.primary);
            LinearLayout grid = new LinearLayout(context);
            p.bindTiles(grid);
            layout(grid, width, 0);
            checkText(grid);
            for (int j=0;j<p.primary.getChildCount();j++) p.primary.getChildAt(j).performClick();
            for (int j=0;j<grid.getChildCount();j++) {
                ViewGroup pair = (ViewGroup)grid.getChildAt(j);
                for (int k=0;k<pair.getChildCount();k++) pair.getChildAt(k).performClick();
            }
            check(clicks.size() == cases[i].length, "duplicate action " + clicks);
            for (int key : cases[i]) check(clicks.contains(key), "lost action " + key);
        }
    }

    private ExpressiveSettings settingsWithActionLog(Context context, List<String> actions) {
        return new ExpressiveSettings(context, new ExpressiveSettings.Actions(){
            public void openAvatarMenu(){actions.add("photo");} public AccountsMorphMenu showAccounts(View v,int fill,int ink,CharSequence label,boolean centered){actions.add("accounts");return null;}
            public void editProfile(){actions.add("edit");} public void openMaterialless(){actions.add("client");}
            public void openPlugins(){actions.add("plugins");} public void openUpdate(){actions.add("update");}
            public void openAbout(){actions.add("about");} public boolean aboutLongPress(){return true;}
        }, key -> Theme.getColor(key,null));
    }

    private int settings(int width, String id, boolean large) throws Exception {
        BuiltInFeatures.large = large;
        List<String> actions = new ArrayList<>();
        ExpressiveSettings s = settingsWithActionLog(context, actions);
        s.setTexts("Мария Соколова", "@maria", "1.7.4 (1324)");
        ArrayList<UItem> items = new ArrayList<>();
        s.addTo(items);
        LinearLayout page = new LinearLayout(context);
        page.setOrientation(LinearLayout.VERTICAL);
        for (UItem item : items) if (item.view != s.titleBlock) page.addView(item.view, -1, -2);
        layout(page, width, 0);
        checkText(page);
        settingsAvatarPositions(s, page, actions, width);
        ViewGroup pair = (ViewGroup)s.tilesBlock.getChildAt(0);
        ViewGroup tileSurface = (ViewGroup)((ViewGroup)pair.getChildAt(0)).getChildAt(0);
        View reference = tileSurface.getChildAt(0);
        check(reference.getWidth() == dp(large ? 54 : 36), "tile icon size");
        for (FrameLayout block : new FrameLayout[]{s.bannerBlock, s.aboutBlock}) {
            View badge=((ViewGroup)block.getChildAt(0)).getChildAt(0);
            check(badge.getWidth()==reference.getWidth() && badge.getHeight()==reference.getHeight(),"unequal project icons");
        }
        check(s.tilesBlock.getHeight() >= dp(large ? 184 : 126), "tile size " + s.tilesBlock.getHeight());
        if (width <= dp(320) && context.getResources().getConfiguration().fontScale >= 1.5f) {
            check(pair.getChildAt(0).getBottom() < pair.getChildAt(1).getTop(), "narrow screen needs full-width tiles");
        }
        for (int j=0;j<2;j++) ((ViewGroup)pair.getChildAt(j)).getChildAt(0).performClick();
        s.bannerBlock.getChildAt(0).performClick();
        s.aboutBlock.getChildAt(0).performClick();
        check(actions.equals(List.of("client", "plugins", "update", "about")), "settings actions");
        save(page, "cards-" + (large ? "large-" : "compact-") + id, dp(1200));
        return page.getHeight();
    }

    private void settingsAvatarPositions(ExpressiveSettings s, View page, List<String> actions, int width) {
        ViewGroup card = (ViewGroup) s.profileBlock.getChildAt(0);
        ViewGroup column = null;
        for (int i = 0; i < card.getChildCount(); i++) {
            if (card.getChildAt(i) instanceof LinearLayout) column = (ViewGroup) card.getChildAt(i);
        }
        check(column != null, "profile card content column missing");
        ViewGroup buttons = (ViewGroup) column.getChildAt(column.getChildCount() - 1);
        Integer original = BuiltInFeatures.avatarPosition;
        View camera = null;
        try {
            for (int position : new int[]{BuiltInFeatures.AVATAR_LEFT, BuiltInFeatures.AVATAR_CENTER, BuiltInFeatures.AVATAR_RIGHT}) {
                BuiltInFeatures.setProfileAvatarPosition(position);
                s.syncAvatarPosition();
                layout(page, width, 0);
                checkText(s.profileBlock);
                check(s.avatarView.getParent() == card, "avatar was detached during reflow");
                boolean centered = position == BuiltInFeatures.AVATAR_CENTER;
                if (centered) {
                    check(Math.abs(s.avatarView.getLeft() + s.avatarView.getWidth() / 2f - card.getWidth() / 2f) <= 1,
                            "settings avatar is off center");
                    check(column.getTop() - s.avatarView.getBottom() == dp(12) && buttons.getChildCount() == 3,
                            "centered settings text and actions should be below the avatar");
                } else if (position == BuiltInFeatures.AVATAR_LEFT) {
                    check(s.avatarView.getLeft() == dp(16) && s.avatarView.getRight() < column.getLeft(),
                            "left avatar is not separated from settings text");
                } else {
                    check(s.avatarView.getRight() == card.getWidth() - dp(16) && s.avatarView.getLeft() > column.getRight(),
                            "right avatar is not separated from settings text");
                }
                View currentCamera = centered ? buttons.getChildAt(0) : card.getChildAt(card.getChildCount() - 1);
                if (camera != null) check(currentCamera == camera, "settings camera was replaced or duplicated");
                camera = currentCamera;
                s.avatarView.performClick();
                camera.performClick();
                buttons.getChildAt(centered ? 1 : 0).performClick();
                buttons.getChildAt(centered ? 2 : 1).performClick();
                check(actions.equals(List.of("photo", "photo", "accounts", "edit")), "settings actions at " + position);
                actions.clear();
            }
        } finally {
            BuiltInFeatures.avatarPosition = original;
            s.syncAvatarPosition();
            layout(page, width, 0);
        }
    }

    private void fonts() throws Exception {
        for (int i=0;i<InterfaceFonts.CUSTOM;i++) {
            check(InterfaceFonts.sample(i,false)!=null && InterfaceFonts.sample(i,true)!=null, "font " + i);
        }
        InterfaceFonts.Preview imported;
        try (InputStream in = context.getAssets().open("fonts/mw_bold.ttf")) {imported=InterfaceFonts.prepare(in);}
        check(InterfaceFonts.selected()==InterfaceFonts.DEFAULT,"preview changed active font");
        check(InterfaceFonts.apply(InterfaceFonts.CUSTOM,imported),"apply import");
        imported.discard();
        check(InterfaceFonts.resolve(AndroidUtilities.TYPEFACE_ROBOTO_REGULAR)==imported.face,"custom regular");
        check(InterfaceFonts.resolve(AndroidUtilities.TYPEFACE_ROBOTO_MEDIUM).isBold(),"custom bold");
        check(InterfaceFonts.resolve(AndroidUtilities.TYPEFACE_RITALIC).isItalic(),"custom italic");
        check(InterfaceFonts.resolve(AndroidUtilities.TYPEFACE_ROBOTO_MONO)==null,"code face changed");
        for (byte[] data : new byte[][]{new byte[0],new byte[64],new byte[]{0,1,0,0,0,10,0,0,0,0,0,0},new byte[InterfaceFonts.MAX_BYTES+1]}) {
            try {InterfaceFonts.prepare(new ByteArrayInputStream(data));throw new AssertionError("bad font accepted");}
            catch (IOException expected) {check(InterfaceFonts.local()==imported.face,"lost font after invalid file");}
        }
        try (InputStream in = context.getAssets().open("fonts/rregular.ttf")) {
            InterfaceFonts.Preview other = InterfaceFonts.prepare(in);
            other.discard();
            check(!InterfaceFonts.apply(InterfaceFonts.CUSTOM, other), "applied discarded file");
        }
        check(InterfaceFonts.local()==imported.face,"lost font after cancellation");
        for (int slot = InterfaceFonts.CUSTOM + 1; slot <= InterfaceFonts.LAST_CUSTOM; slot++) {
            try (InputStream in = context.getAssets().open("fonts/mw_bold.ttf")) {
                InterfaceFonts.Preview extra = InterfaceFonts.prepare(in);
                check(InterfaceFonts.apply(slot, extra), "save custom font slot " + slot);
                extra.discard();
                check(InterfaceFonts.hasSavedFont(slot), "saved slot survives preview cleanup");
            }
        }
        check(InterfaceFonts.delete(InterfaceFonts.CUSTOM), "delete inactive custom font");
        check(InterfaceFonts.selected()==InterfaceFonts.LAST_CUSTOM, "keep active slot after deleting inactive slot");
        check(InterfaceFonts.delete(InterfaceFonts.LAST_CUSTOM), "delete active custom font");
        check(InterfaceFonts.selected()==InterfaceFonts.DEFAULT, "active font deletion restores default");
        check(InterfaceFonts.apply(InterfaceFonts.CUSTOM+1,null), "select remaining saved slot");
        check(InterfaceFonts.delete(InterfaceFonts.CUSTOM+1), "clean up remaining saved slot");
        check(InterfaceFonts.apply(InterfaceFonts.DEFAULT,null)&&InterfaceFonts.resolve(AndroidUtilities.TYPEFACE_ROBOTO_REGULAR)==null,"reset font");
        check(new java.io.File(context.getNoBackupFilesDir(),"interface-fonts").list().length==0,"orphan font");
    }

    private void touch(View v, int action, float x) {
        MotionEvent event=MotionEvent.obtain(10,20,action,x,v.getHeight()/2f,0);
        try {check(v.onTouchEvent(event), "gesture not handled");} finally {event.recycle();}
    }

    private void sliders(int width, String id) throws Exception {
        LinearLayout parent=new LinearLayout(context);
        parent.setOrientation(LinearLayout.VERTICAL);
        SlideChooseView choose = new SlideChooseView(context);
        ArrayList<Integer> values = new ArrayList<>();
        choose.setOptions(1,"A","B","C","D","E");
        choose.setCallback(values::add);
        parent.addView(choose,-1,-2);
        WavySeekBar wave=new WavySeekBar(context);
        wave.setColors(Theme.getColor(2,null),Theme.getColor(6,null));
        wave.setProgress(.5f);
        wave.setPlaying(true);
        ArrayList<Boolean> committed=new ArrayList<>();
        wave.setDelegate(new WavySeekBar.Delegate(){
            public void onSeekStart(){} public void onSeekMove(float progress){}
            public void onSeekEnd(float value,boolean commit){committed.add(commit);}
        });
        parent.addView(wave,-1,dp(52));
        layout(parent,width,0);
        float start=LocaleController.isRTL?width-dp(25):dp(25),end=width-start;
        touch(choose,MotionEvent.ACTION_DOWN,start);touch(choose,MotionEvent.ACTION_UP,start);
        touch(choose,MotionEvent.ACTION_DOWN,start);touch(choose,MotionEvent.ACTION_MOVE,end);touch(choose,MotionEvent.ACTION_UP,end);
        touch(choose,MotionEvent.ACTION_DOWN,start);touch(choose,MotionEvent.ACTION_CANCEL,start);
        check(values.equals(List.of(0,4)),"selector repeated or missed a stop: "+values);
        touch(wave,MotionEvent.ACTION_DOWN,dp(3));touch(wave,MotionEvent.ACTION_CANCEL,dp(3));
        check(!wave.isDragging()&&wave.getProgress()==.5f,"cancel committed seek");
        touch(wave,MotionEvent.ACTION_DOWN,dp(3));touch(wave,MotionEvent.ACTION_UP,width-dp(3));
        check(wave.getProgress()==1,"final position lost");
        touch(wave,MotionEvent.ACTION_DOWN,dp(3));wave.setEnabled(false);
        check(!wave.isDragging() && committed.equals(List.of(false,true,false)),"disabled during drag");
        check(!wave.performAccessibilityAction(android.view.accessibility.AccessibilityNodeInfo.ACTION_SCROLL_BACKWARD,null),"disabled accessibility seek");
        wave.setEnabled(true);wave.setProgress(.62f);
        touch(choose,MotionEvent.ACTION_DOWN,width/2f);touch(choose,MotionEvent.ACTION_UP,width/2f);
        save(parent,"sliders-"+id,dp(148));
    }

    private void preview(int width,String id) throws Exception {
        int original = InterfaceFonts.selected();
        MaterialFontsActivity screen = new MaterialFontsActivity();
        View frame = screen.createView(context);
        LinearLayout content=(LinearLayout)((ViewGroup)((ViewGroup)((ViewGroup)frame).getChildAt(0)).getChildAt(0)).getChildAt(0);
        check(content.getChildCount() == InterfaceFonts.LAST_CUSTOM + 2, "all font slots initialized");
        for (int i = InterfaceFonts.CUSTOM; i <= InterfaceFonts.LAST_CUSTOM; i++) {
            check(((ViewGroup) content.getChildAt(i + 1)).getChildCount() == 2, "font and delete button " + i);
        }
        TextView sample = (TextView)((ViewGroup)content.getChildAt(0)).getChildAt(1);
        content.getChildAt(1+InterfaceFonts.SERIF).performClick();
        layout(frame,width,dp(800));
        check(sample.getTypeface()==Typeface.SERIF && InterfaceFonts.selected()==original,"preview applied early");
        checkText(content);
        save(frame,"fonts-"+id,dp(800));
        content.getChildAt(1+InterfaceFonts.CONDENSED).performClick();
        LinearLayout screenLayout = (LinearLayout)((ViewGroup)frame).getChildAt(0);
        LinearLayout footer = (LinearLayout)screenLayout.getChildAt(1);
        check(footer.getBottom()==screenLayout.getHeight() && footer.getChildCount()==2,"fixed font footer");
        footer.getChildAt(1).performClick();
        check(screen.isFinished && InterfaceFonts.selected()==InterfaceFonts.CONDENSED,"apply button");
        screen.onFragmentDestroy();
        InterfaceFonts.apply(original,null);
    }

    private void motion(int width, String id) throws Exception {
        LiteMode.saver=true;check(!MaterialMotion.expressive()&&ExpressiveProfile.photoDuration(1,true)==0,"power saving");LiteMode.saver=false;
        BuiltInFeatures.animated=false;check(!MaterialMotion.enabled(),"disable motion");BuiltInFeatures.animated=true;
        MessagesController.animated=false;check(!MaterialMotion.enabled()&&ExpressiveProfile.photoDuration(1,false)==0,"Telegram animations");MessagesController.animated=true;
        for(boolean open:new boolean[]{true,false}){
            int full=ExpressiveProfile.photoDuration(1,open),part=ExpressiveProfile.photoDuration(.25f,open);
            check(full>part&&part>0&&ExpressiveProfile.photoDuration(0,open)==0,"photo timing");
        }
        Path outline=new Path();Region area=new Region(),bounds=new Region(0,0,200,140);
        int previous=0;
        for(int i=0;i<=10;i++){
            ExpressiveProfile.avatarMask(outline,200,140,i/10f);area.setPath(outline,bounds);
            int pixels=0;for(int y=0;y<140;y++)for(int x=0;x<200;x++)if(area.contains(x,y))pixels++;
            check(pixels>previous&&area.contains(100,70),"mask jump at "+i);previous=pixels;
        }
        check(previous==28000,"gallery gaps");
        ExpressiveProfile.avatarMask(outline,200,140,0);area.setPath(outline,bounds);
        check(!area.contains(1,1)&&area.contains(100,70),"failed to collapse");
        ScrollMotion scroll = new ScrollMotion();
        View list = new View(context);list.layout(0,0,width,dp(500));
        View row = new View(context);row.layout(0,dp(470),width,dp(530));
        scroll.attached(row);scroll.scroll(dp(10),dp(500));
        long now = android.os.SystemClock.uptimeMillis();
        ScrollMotion.Frame forward = scroll.frame(list, row, now, true);
        check(forward != null && forward.offset > 0 && forward.scale < 1 && scroll.chat(list)>0,"forward scroll");
        scroll.detached(row);check(scroll.frame(list, row, now, true)==null,"detached row");
        scroll.scroll(-dp(10),dp(500));scroll.attached(row);row.layout(0,-dp(10),width,dp(50));
        now = android.os.SystemClock.uptimeMillis();
        ScrollMotion.Frame reverse = scroll.frame(list, row, now, true);
        check(reverse != null && reverse.offset < 0 && scroll.chat(list)<0,"reverse scroll");
        row.setTranslationX(12);check(scroll.frame(list, row, now, true)==null && row.getTranslationX()==12,"swipe");
        scroll.clear();check(scroll.chat(list)==0,"stop scroll");
        boolean rtl=LocaleController.isRTL;
        float start=Material3SwitchHelper.thumbCenterX(dp(48),0), end=Material3SwitchHelper.thumbCenterX(dp(48),1);
        check(rtl ? start>end : start<end,"switch direction");
        int track=Material3SwitchHelper.unselectedTrackColor(2,null),thumb=Material3SwitchHelper.unselectedThumbColor(2,null);
        check(ColorUtils.calculateContrast(thumb,track)>=3,"unselected switch contrast");
        SelectionGarland lights=new SelectionGarland();
        Bitmap a=Bitmap.createBitmap(width,dp(18),Bitmap.Config.ARGB_8888), b=a.copy(Bitmap.Config.ARGB_8888,true);
        lights.render(new Canvas(a),width,0,1,0);lights.render(new Canvas(b),width,0,1,1300);
        check(!a.sameAs(b),"bulb colors stuck");
        lights.render(new Canvas(b),width,0,1,6500);
        a.recycle();b.recycle();
        Bitmap first=Bitmap.createBitmap(width,dp(48),Bitmap.Config.ARGB_8888), next=first.copy(Bitmap.Config.ARGB_8888,true);
        for (boolean front : new boolean[]{false,true}) {
            lights.renderTitle(new Canvas(first),dp(12),dp(140),dp(31),-dp(20),front,0);
            lights.renderTitle(new Canvas(next),dp(12),dp(140),dp(31),-dp(20),front,900);
        }
        check(!first.sameAs(next),"title lights stuck");
        check(first.getPixel(dp(152),dp(25))==0,"lights cover status icon");
        first.recycle(); next.recycle();
        View controls=new View(context){
            @Override protected void onDraw(Canvas canvas){
                lights.render(canvas,getWidth(),0,1,1200);
                Paint text=new Paint(Paint.ANTI_ALIAS_FLAG);text.setTypeface(Typeface.DEFAULT_BOLD);
                text.setTextSize(dp(20));text.setColor(Theme.getColor(2,null));
                float x0=(width-text.measureText("materialless"))/2f;
                lights.renderTitle(canvas,x0,width-x0,dp(107),text.ascent(),false,900);
                canvas.drawText("materialless",x0,dp(107),text);
                lights.renderTitle(canvas,x0,width-x0,dp(107),text.ascent(),true,900);
                Paint p=new Paint(Paint.ANTI_ALIAS_FLAG);p.setStyle(Paint.Style.STROKE);p.setStrokeCap(Paint.Cap.ROUND);
                p.setStrokeWidth(dp(3));p.setColor(Theme.getColor(2,null));
                M3CircularProgress progress=new M3CircularProgress();progress.setTrackColor(0x557888aa);
                for(int i=0;i<3;i++){
                    int x=width/2+dp(68)*(i-1);
                    if(i>0)progress.setWavyValues(dp(14),dp(2),0);
                    progress.draw(canvas,new RectF(x-dp(21),dp(32),x+dp(21),dp(74)),-90,i==2?360:240,p);
                }
            }
        };
        layout(controls,width,dp(124));save(controls,"motion-"+id,dp(124));
    }

    private void preferences(int width,String id,boolean large)throws Exception{
        NaConfig.toggle.value=large?Switch.SWITCH_STYLE_M3:Switch.SWITCH_STYLE_MD3;
        LinearLayout page=new LinearLayout(context);page.setOrientation(LinearLayout.VERTICAL);
        ExpressiveStyle style=new ExpressiveStyle(null);
        page.setBackgroundColor(style.canvas);page.setPadding(dp(14),dp(8),dp(14),dp(14));
        TextView label=ExpressiveStyle.label(context,"Оформление",14,style.primary,true);
        label.setPadding(dp(14),dp(14),dp(14),dp(8));page.addView(label,-1,-2);
        String[] names={"Темы и элементы интерфейса","Material 3 Expressive","Шрифт интерфейса","Размытие под панелью ввода"};
        for(int i=0;i<4;i++){
            boolean toggle=i%2!=0;
            ExpressivePreference v=new ExpressivePreference(context,null,toggle,large);
            v.bind(R.drawable.msg_notifications,"Old","Stale",true,true,false);
            v.bind(i==0?R.drawable.msg_theme:i==2?R.drawable.msg_edit:R.drawable.msg_customize,names[i],
                    toggle?null:i==0?"Material, аватары, шрифты и значки":"Предпросмотр и импорт TTF или OTF",i==0,i==3,i==1);
            page.addView(v,-1,-2);
            check(!v.getContentDescription().toString().contains("Stale"),"recycled description");
            if(toggle){
                for(boolean value:new boolean[]{i==1,i!=1}){
                    var info=android.view.accessibility.AccessibilityNodeInfo.obtain();v.onInitializeAccessibilityNodeInfo(info);
                    check(info.isCheckable()&&info.isChecked()==value,"a11y switch");info.recycle();v.setChecked(!value);
                }
            }
        }
        layout(page,width,0);checkText(page);
        for(int i=1;i<=4;i++){
            ViewGroup body=(ViewGroup)((ViewGroup)page.getChildAt(i)).getChildAt(0);
            View copy=body.getChildAt(1),end=body.getChildAt(2);
            check(body.getHeight()>=dp(60)&&copy.getWidth()>dp(85),"compressed preference");
            check(LocaleController.isRTL?end.getRight()<=copy.getLeft():copy.getRight()<=end.getLeft(),"preference overlap");
            if(end instanceof Switch control){
                boolean old=control.isChecked();
                control.setProgress(.47f);
                control.setChecked(old,false);
                check(control.getProgress()==(old?1f:0f),"stale recycled thumb");
                Bitmap b=Bitmap.createBitmap(end.getWidth(),end.getHeight(),Bitmap.Config.ARGB_8888);
                control.draw(new Canvas(b));
                int y=b.getHeight()/2;
                check(b.getPixel(0,y)==0&&b.getPixel(b.getWidth()-1,y)==0,"cropped switch track");
                check(b.getPixel(b.getWidth()/2,y)!=0,"missing switch track");
                b.recycle();
            }
        }
        save(page,"preferences-"+(large?"large-":"compact-")+id,page.getHeight());
        for(int ink:new int[]{Color.BLACK,Color.WHITE,style.text,0xff767676}){
            int fill=ExpressiveStyle.actionSurface(style.hero,style.primary,ink);
            check(ColorUtils.calculateContrast(ink,fill)>=4.5,"edit/accounts contrast");
        }
    }

    private void selection(int width){
        SelectionMenu menu=new SelectionMenu(context);
        TextView count=new TextView(context);count.setTypeface(Typeface.DEFAULT_BOLD);
        count.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX,dp(18));count.setSingleLine(true);
        LinearLayout.LayoutParams params=new LinearLayout.LayoutParams(0,-1,1);
        params.setMargins(dp(68),0,dp(4),0);menu.addView(count,params);
        for(int i=0;i<6;i++)menu.addView(new SelectionMenu.ActionBarMenuItem(context),dp(54),-1);
        for(int n:new int[]{6,4,2,5,3}){
            for(int i=1;i<=6;i++)menu.getChildAt(i).setVisibility(i<=n?View.VISIBLE:View.GONE);
            for(int value:new int[]{1,9,10,99,100}) {
                count.setText(Integer.toString(value));
                layout(menu,width,dp(56));check(count.getWidth()>=dp(42),"count collapsed");
                check(count.getPaint().measureText(count.getText().toString())<=count.getWidth(),"count clipped "+value);
            }
            for(int i=1;i<=n;i++){
                View v=menu.getChildAt(i),prev=menu.getChildAt(i-1);
                check(v.getLeft()>=0&&v.getRight()<=width&&v.getWidth()>=dp(30),"action out of bounds");
                check(v.getRight()<=prev.getLeft()||v.getLeft()>=prev.getRight(),"selection actions overlap");
            }
        }
        SelectionPlate plate=new SelectionPlate(context);plate.setActionPlateVisibility(1f);
        check(plate.opacity()==1&&plate.top()==dp(578),"recipient comment plate");
        plate.bubbleInputTranlationY=dp(54);plate.setActionPlateVisibility(0,1);
        check(plate.opacity()==1&&plate.top()==dp(634),"selection plate scrolled away");
        plate.setActionPlateVisibility(0,.5f);check(plate.opacity()==.5f&&plate.top()==dp(634),"selection fade");
        plate.setActionPlateVisibility(0);check(plate.opacity()==0,"stale plate after closing");
    }

    private void arrows(){
        IconsResources icons=new IconsResources(context.getResources());
        Context custom=new android.content.ContextWrapper(context){@Override public android.content.res.Resources getResources(){return icons;}};
        Bitmap bitmap=Bitmap.createBitmap(dp(24),dp(24),Bitmap.Config.ARGB_8888);Canvas canvas=new Canvas(bitmap);
        for(boolean active:new boolean[]{false,true,false}){
            IconPackManager.instance.active=active;
            BackDrawable back=new BackDrawable(false);back.useHeaderIcon(custom);back.setColor(Color.RED);
            MenuDrawable menu=new MenuDrawable();menu.useHeaderIcon(custom);menu.setIconColor(Color.RED);menu.setRotation(1,false);
            for(var icon:new android.graphics.drawable.Drawable[]{back,menu}){
                bitmap.eraseColor(0);icon.draw(canvas);
                check((bitmap.getPixel(1,1)==Color.RED)==active,"pack substitution "+icon.getClass());
                icon.setAlpha(0);bitmap.eraseColor(0);icon.draw(canvas);check(bitmap.getPixel(dp(12),dp(12))==0,"arrow alpha");
            }
            back.setAlpha(255);back.setRotation(1,false);bitmap.eraseColor(0);back.draw(canvas);
            check(bitmap.getPixel(0,0)==0&&bitmap.getPixel(dp(12),dp(12))!=0,"back did not turn into close");
        }
        bitmap.recycle();
    }

    private void render(boolean dark, boolean russian, boolean rtl, int width, float scale) throws Exception {
        String id = (dark ? "dark" : "light") + "-" + width;
        Configuration config = new Configuration(getTargetContext().getResources().getConfiguration());
        config.fontScale = scale;
        config.setLocale(rtl ? new Locale("ar") : russian ? new Locale("ru") : Locale.ENGLISH);
        config.densityDpi = 320;
        config.screenWidthDp = width;
        context = new ContextThemeWrapper(getTargetContext().createConfigurationContext(config), android.R.style.Theme_Material_Light_NoActionBar);
        AndroidUtilities.density = context.getResources().getDisplayMetrics().density;
        passed+=new BackGestures(context).run();
        FloatingDockConfig.ru = russian;
        Theme.dark = dark;
        LocaleController.isRTL = rtl;
        photoLayout(dp(width));
        preferences(dp(width),id,false);preferences(dp(width),id,true);selection(dp(width));arrows();
        mediaTabs(dp(width),id);
        selfProfile(dp(width),id);
        profile(dp(width), dp(800), id, true);
        sheet(dp(width), dp(772), id);
        profile(dp(width), dp(800), id, false);
        profileDetails(dp(width),id);
        about(dp(width), dp(800), id);
        updates(dp(width),id);
        actions(dp(width));
        check(settings(dp(width), id, false) < settings(dp(width), id, true),"card height did not change");
        motion(dp(width),id);
        sliders(dp(width),id);
        preview(dp(width),id);
    }

    private void collapse(int width) {
        View portrait=new View(context);layout(portrait,dp(100),dp(100));
        int avatarPosition = LocaleController.isRTL ? BuiltInFeatures.AVATAR_RIGHT : BuiltInFeatures.AVATAR_LEFT;
        StarRatingView level=new StarRatingView(context);level.setMaterialColors(new ExpressiveStyle(null));
        level.set(new TL_stars.Tl_starsRating());level.setVisibility(true);layout(level,dp(44),dp(44));
        for(int bar:new int[]{dp(48),dp(80)}) for(int step=0;step<=40;step++){
            float position=step/40f, progress=position*position*(3f-2f*position), space=dp(134)*position;
            float size=AndroidUtilities.lerp(dp(24),ExpressiveProfile.avatarSize(width),progress);
            portrait.setScaleX(size/portrait.getWidth());portrait.setScaleY(portrait.getScaleX());
            portrait.setX(ExpressiveProfile.portraitLeft(width,size,avatarPosition));
            portrait.setY((float)Math.ceil(ExpressiveProfile.portraitTop(width,bar,space,progress)));
            ExpressiveProfile.positionLevel(level,portrait,true,progress,1);
            float text=ExpressiveProfile.columnWidth(width,dp(64),progress,avatarPosition);
            float x=ExpressiveProfile.textLeft(width,text,progress,avatarPosition);
            check(x>=dp(30)&&x+text<=width-dp(30),"long title outside card "+step);
            if(portrait.getY()+size>bar+dp(6))check(LocaleController.isRTL?x+text<portrait.getX():x>portrait.getX()+size,"portrait covers title "+step);
            if(level.getVisibility()==View.VISIBLE){
                check(LocaleController.isRTL?level.getX()>=x+text:level.getX()+level.getWidth()<=x,"level covers text "+step);
                check(level.getY()+level.getHeight()<=bar+space+dp(8),"level covers actions "+step);
            }
            check(level.isClickable()==(level.getAlpha()>.5f),"invisible level intercepted touch");
        }
        ExpressiveProfile.positionLevel(level,portrait,false,1,1);
        check(!level.isEnabled()&&!level.isClickable()&&level.getVisibility()!=View.VISIBLE,"level on gallery");
    }

    private void dailyTime() {
        Calendar clock=ForegroundDetector.now;
        clock.clear();clock.set(2026,Calendar.DECEMBER,31,23,59,30);
        AppTime counter=AppTime.INSTANCE;
        check(counter.today()==0,"new counter already running");
        counter.onBecameForeground();ForegroundDetector.advance(7);counter.onBecameForeground();ForegroundDetector.advance(3);
        check(counter.today()==10000,"duplicate activity reset session");
        counter.onBecameBackground();ForegroundDetector.advance(8);counter.onBecameBackground();
        check(counter.today()==10000,"background counted");
        counter.onBecameForeground();ForegroundDetector.advance(5);check(counter.today()==15000,"previous interval missing");
        ForegroundDetector.advance(12);check(counter.today()==5000,"midnight overcount");
        counter.onBecameBackground();ForegroundDetector.advance(86400);check(counter.today()==0,"stale day after inactivity");
        clock.clear();clock.set(2027,Calendar.MARCH,28,1,59,59);
        counter.onBecameForeground();ForegroundDetector.advance(2);check(counter.today()==2000,"spring clock change counted an hour");
        counter.onBecameBackground();
    }

    private void compareProfiles() throws Exception {
        Theme.dark=false;
        selfProfile(dp(384),"light-384");
        Bitmap left, right;
        try(InputStream dark=context.openFileInput("self-dark-384.png");InputStream light=context.openFileInput("self-light-384.png")) {
            left=BitmapFactory.decodeStream(dark);right=BitmapFactory.decodeStream(light);
        }
        check(left.getWidth()==right.getWidth()&&left.getHeight()==right.getHeight(),"profile changed dimensions on theme switch");
        int gap=dp(12);
        Bitmap pair=Bitmap.createBitmap(left.getWidth()*2+gap,left.getHeight(),Bitmap.Config.ARGB_8888);
        Canvas canvas=new Canvas(pair);canvas.drawColor(0xff938b95);
        canvas.drawBitmap(left,0,0,null);canvas.drawBitmap(right,left.getWidth()+gap,0,null);
        try(OutputStream out=context.openFileOutput("profile-comparison.png",0)){pair.compress(Bitmap.CompressFormat.PNG,100,out);}
        left.recycle();right.recycle();pair.recycle();
    }

    private Bitmap ornament(ExpressiveProfile profile, long time) {
        Bitmap bitmap = Bitmap.createBitmap(dp(180), dp(128), Bitmap.Config.ARGB_8888);
        Canvas canvas = new Canvas(bitmap);
        profile.clipCard(canvas, bitmap.getWidth(), 0, dp(208));
        profile.drawOrnament(canvas, bitmap.getWidth(), dp(208), false, time);
        return bitmap;
    }

    private long difference(Bitmap a, Bitmap b) {
        int[] first = new int[a.getWidth()], second = new int[a.getWidth()];
        long sum = 0;
        for (int y = 0; y < a.getHeight(); y++) {
            a.getPixels(first, 0, first.length, 0, y, first.length, 1);
            b.getPixels(second, 0, second.length, 0, y, second.length, 1);
            for (int x = 0; x < first.length; x++) sum += Math.abs(Color.alpha(first[x]) - Color.alpha(second[x]));
        }
        return sum;
    }

    private void coverPhases() {
        for (boolean dark : new boolean[]{true, false}) for (boolean rtl : new boolean[]{true, false}) {
            Theme.dark = dark;
            LocaleController.isRTL = rtl;
            ExpressiveProfile profile = new ExpressiveProfile(context, null, false, (key, anchor) -> {});
            Bitmap start = ornament(profile, 0);
            int spark = rtl ? dp(55) : start.getWidth() - dp(55);
            check(Color.alpha(start.getPixel(spark, dp(33))) > 140, "missing or misplaced star");
            check(start.getPixel(start.getWidth() - spark, dp(33)) == 0, "art in text column");
            check(start.sameAs(ornament(profile, 48000)), "cover loop does not close");
            for (long t = 6000; t <= 48000; t += 6000) {
                Bitmap before = ornament(profile, t - 16), after = ornament(profile, t + 16), middle = ornament(profile, t - 3000);
                long travel = difference(middle, before);
                check(travel > 10000 && difference(before, after) < travel / 5, "cover jumped or froze at " + t);
                before.recycle();after.recycle();middle.recycle();
            }
            for (int mode = 0; mode < 4; mode++) {
                BuiltInFeatures.animated = mode != 0;
                LiteMode.saver = mode == 1;
                MessagesController.animated = mode != 2;
                BuiltInFeatures.enabled = mode != 3;
                check(start.sameAs(ornament(profile, 9300)), "cover moving in reduced mode " + mode);
            }
            BuiltInFeatures.enabled = true;
            FrameLayout frame = new FrameLayout(context);
            frame.addView(profile.cover);
            int width = start.getWidth();
            layout(frame, width, start.getHeight());
            Bitmap actual = Bitmap.createBitmap(width, start.getHeight(), Bitmap.Config.ARGB_8888);
            Bitmap empty = actual.copy(Bitmap.Config.ARGB_8888, false);
            for (int step = 0; step < 4; step++) {
                profile.cover.place(width, 0, dp(step == 2 ? 6 : 208), false, step == 1);
                actual.eraseColor(0);
                frame.draw(new Canvas(actual));
                check(actual.sameAs(step == 1 || step == 2 ? empty : start), "corner clip or restore " + step + " rtl=" + rtl);
            }
            start.recycle();actual.recycle();empty.recycle();

            int orbit = ProfileStudioStyle.withCover(ProfileStudioStyle.DEFAULT, ProfileStudioStyle.COVER_ORBIT);
            profile.setStudioStyle(orbit);
            Bitmap orbitStart = ornament(profile, 0), orbitMiddle = ornament(profile, 12000);
            Bitmap orbitEnd = ornament(profile, 48000), orbitBefore = ornament(profile, 47984), orbitAfter = ornament(profile, 16);
            long orbitTravel = difference(orbitStart, orbitMiddle);
            check(orbitTravel > 1000, "Orbit cover is static");
            check(orbitStart.sameAs(orbitEnd) && difference(orbitBefore, orbitAfter) < orbitTravel / 5, "Orbit loop jumps");
            for (int mode = 0; mode < 4; mode++) {
                BuiltInFeatures.animated = mode != 0;
                LiteMode.saver = mode == 1;
                MessagesController.animated = mode != 2;
                BuiltInFeatures.enabled = mode != 3;
                Bitmap still = ornament(profile, 12345);
                check(orbitStart.sameAs(still), "Orbit moving in reduced mode " + mode);
                still.recycle();
            }
            BuiltInFeatures.enabled = true;
            check(profile.coverArtVisible(false) && profile.coverArtVisible(true), "Orbit not combined by default");
            profile.setStudioStyle(ProfileStudioStyle.withProfileCustomization(orbit, false));
            check(profile.coverArtVisible(false) && !profile.coverArtVisible(true), "custom cover preference ignored");
            Canvas customized = new Canvas(orbitEnd);
            orbitEnd.eraseColor(0);
            profile.drawOrnament(customized, orbitEnd.getWidth(), dp(208), true, 12000);
            for (int y = 0; y < orbitEnd.getHeight(); y++) for (int x = 0; x < orbitEnd.getWidth(); x++) {
                check(orbitEnd.getPixel(x, y) == 0, "hidden customization ornament still drawn");
            }
            orbitStart.recycle();orbitMiddle.recycle();orbitEnd.recycle();orbitBefore.recycle();orbitAfter.recycle();
        }
    }

    private void attachedCover(WindowControls host) throws Exception {
        attachedCover(host, ProfileStudioStyle.COVER_DEFAULT);
        attachedCover(host, ProfileStudioStyle.COVER_ORBIT);
    }

    private void attachedCover(WindowControls host, int coverStyle) throws Exception {
        var ticks = new java.util.concurrent.CountDownLatch(5);
        FrameLayout[] parent = new FrameLayout[1];
        ExpressiveProfile[] profile = new ExpressiveProfile[1];
        int[] paints = {0}, requests = {0};
        runOnMainSync(() -> {
            ExpressiveProfile p = profile[0] = new ExpressiveProfile(host, null, false, (key, anchor) -> {});
            p.setStudioStyle(ProfileStudioStyle.withCover(ProfileStudioStyle.DEFAULT, coverStyle));
            parent[0] = new FrameLayout(host) {
                @Override protected void onDraw(Canvas canvas) {
                    paints[0]++;
                    p.cover.place(getWidth(), dp(10), dp(218), true, false);
                }
                @Override public void onDescendantInvalidated(View child, View target) {
                    super.onDescendantInvalidated(child, target);
                    if (target == p.cover && hasWindowFocus()) { requests[0]++; ticks.countDown(); }
                }
            };
            parent[0].setWillNotDraw(false);
            parent[0].addView(p.cover);
            p.cover.setActive(true);
            host.root.addView(parent[0], 0, new LinearLayout.LayoutParams(-1, dp(220)));
        });
        check(ticks.await(3, java.util.concurrent.TimeUnit.SECONDS), "corner did not animate in window " + coverStyle + ": " + requests[0]);
        var quiet = new java.util.concurrent.CountDownLatch(1);
        int[] paused = {0};
        runOnMainSync(() -> {
            profile[0].cover.setActive(false);
            paused[0] = requests[0];
            host.root.postDelayed(quiet::countDown, 120);
        });
        check(quiet.await(2, java.util.concurrent.TimeUnit.SECONDS) && requests[0] == paused[0], "paused cover kept posting frames");
        check(paints[0] < requests[0], "animating the corner repainted the glass backdrop");
        runOnMainSync(() -> host.root.removeView(parent[0]));
    }

    private void messageMotion(){
        ChatActivity chat=new ChatActivity(context);
        MessageMotion.opened(chat);MessageMotion.closed(chat);
        ChatMessageCell cell=chat.list.insert();chat.list.frame();
        check(cell.getAlpha()==1&&cell.getScaleX()==1,"cascade started after closing chat");
        MessageMotion.opened(chat);MessageMotion.opened(chat);
        check(chat.list.listeners.size()==1,"duplicate tracker");chat.list.frame();
        check(cell.getAlpha()<1,"opening animation missing");
        RecyclerView previous=chat.list;chat.list=new RecyclerView(context);
        MessageMotion.opened(chat);
        check(previous.listeners.isEmpty()&&cell.getAlpha()==1&&chat.list.listeners.size()==1,"rebuilt chat retained old list");
        BuiltInFeatures.motion=false;cell=chat.list.insert();chat.list.frame();
        check(cell.getAlpha()==1,"late cascade after toggle");
        BuiltInFeatures.motion=true;chat.list.state=1;
        cell=chat.list.insert();LiteMode.saver=true;chat.list.frame();
        check(cell.getAlpha()==1,"power saver ignored while scrolling");
        cell.message.out=true;MessageMotion.prepare(cell);
        ChatActivityEnterView enter=new ChatActivityEnterView();
        check(MessageMotion.onCanShowMessageTransition(enter,true)&&enter.transitions==0,"disabled effect blocked native transition");
        MessageMotion.entered(cell);check(cell.getAlpha()==1,"power saver ignored on send");
        LiteMode.saver=false;cell.message.voice=true;MessageMotion.prepare(cell);
        check(MessageMotion.onCanShowMessageTransition(enter,true),"voice transition replaced");MessageMotion.entered(cell);
        check(cell.getAlpha()==1,"two voice animations");
        MessageMotion.closed(chat);MessageMotion.closed(chat);check(chat.list.listeners.isEmpty(),"listener leaked");
        for(int style=1;style<MessageMotion.STYLE_COUNT;style++){
            MessageMotion.play(cell,style,1,300,false);check(cell.getAlpha()==0,"missing delay");
            MessageMotion.stop(cell);check(cell.getAlpha()==1&&cell.getScaleX()==1&&cell.getTranslationX()==0,"cancel left transforms");
        }
    }

    private void headerCapture(WindowControls host) throws Exception {
        HeaderCapture[] holder=new HeaderCapture[1];
        runOnMainSync(()->{
            GlassEngine.settings.isBlurEnabled=true;
            holder[0]=new HeaderCapture(host);host.root.addView(holder[0],0,new LinearLayout.LayoutParams(-1,dp(168)));
        });
        waitForIdleSync();HeaderCapture header=holder[0];
        for(int color:new int[]{Color.RED,Color.BLUE,Color.RED}){
            var frame=new java.util.concurrent.CountDownLatch(1);
            runOnMainSync(()->header.capture(color,frame::countDown));
            check(frame.await(3,java.util.concurrent.TimeUnit.SECONDS),"hardware frame missing for "+Integer.toHexString(color)
                    +" captures="+header.captured+" size="+header.getWidth()+"x"+header.getHeight()
                    +" hardware="+header.isHardwareAccelerated()+" focus="+header.hasWindowFocus());
            int[] pos=new int[2];runOnMainSync(()->header.getLocationInWindow(pos));
            Bitmap b=Bitmap.createBitmap(header.getWidth(),header.bar,Bitmap.Config.ARGB_8888);
            Rect crop=new Rect(pos[0],pos[1],pos[0]+b.getWidth(),pos[1]+b.getHeight());
            var copied=new java.util.concurrent.CountDownLatch(1);int[] result={-1};
            PixelCopy.request(host.getWindow(),crop,b,r->{result[0]=r;copied.countDown();},host.root.getHandler());
            check(copied.await(3,java.util.concurrent.TimeUnit.SECONDS)&&result[0]==PixelCopy.SUCCESS,"pixel copy failed");
            int center=b.getPixel(b.getWidth()/2,b.getHeight()/2);
            int contrast=Color.red(center)-Color.blue(center);
            check(header.captured>0&&(color==Color.RED?contrast>12:contrast< -12),"opaque or stale glass "+Integer.toHexString(center));
            int button=b.getPixel(ChatHeaderUiHelper.getEdgeMargin()+dp(23),b.getHeight()/2);
            check(button==Theme.getColor(4,null),"header button translucent "+Integer.toHexString(button));
            b.recycle();
        }
        runOnMainSync(()->{host.root.removeView(header);GlassEngine.settings.isBlurEnabled=false;});
    }

    private void photoLayout(int width) {
        ProfilePhoto story = new ProfilePhoto(context, true);
        story.storyAvatar = true;
        story.avatarImage.hasStories = true;
        story.avatarImage.progressToInsets = 1f;
        int avatarSize = dp(100);
        layout(story.avatarImage, avatarSize, avatarSize);
        Bitmap avatar = Bitmap.createBitmap(avatarSize, avatarSize, Bitmap.Config.ARGB_8888);
        story.avatarImage.draw(new Canvas(avatar));
        check(Color.alpha(avatar.getPixel(dp(8), dp(8))) == 0
                && Color.alpha(avatar.getPixel(avatarSize / 2, avatarSize / 2)) == 255, "story avatar mask");
        check(Color.alpha(avatar.getPixel(Math.round(avatarSize * .894f), Math.round(avatarSize * .663f))) == 0
                && Color.alpha(avatar.getPixel(Math.round(avatarSize * .93f), avatarSize / 2)) == 255,
                "story portrait must retain the lobe and the valley next to it");
        avatar.recycle();

        for (boolean material : new boolean[]{false,true}) {
            ProfilePhoto photo = new ProfilePhoto(context, material);
            photo.nameTextView.setText(LocaleController.isRTL ? "عبد الرحمن خالد محمد خالد" : "Александра Константинопольская");
            layout(photo, width, width + dp(122));
            for (boolean blur : new boolean[]{false,true}) {
                NaConfig.INSTANCE.disabled = !blur;
                for (int flags : new int[]{0, 1, 3, 2, 0}) {
                    photo.rows((flags & 1) != 0, (flags & 2) != 0);
                    int actions = dp(flags == 0 ? 74 : material ? 122 : 99);
                    int padding = blur ? actions : 0;
                    layout(photo,width,width + actions);
                    check(photo.avatarsViewPager.getPaddingBottom() == padding && photo.avatarsBlurView.actionSize == padding
                            && photo.avatarsBlurView.getMeasuredHeight() == padding + photo.avatarsBlurView.size, "stale gallery padding");
                    if (flags == 1) photo.gifts.add(1); else photo.gifts.clear();
                    int card = dp(material ? 134 : 152) + actions;
                    for (float p : new float[]{0, .015f, .06f, .21f, .66f, .94f, .985f, 1}) {
                        photo.frame(p, false, card);
                        float x = photo.nameTextView.getX(), y = photo.nameTextView.getY();
                        float statusY = photo.onlineTextView.getY();
                        if (!material) {
                            check(photo.photoTitleAlpha == 1f, "classic header faded");
                            continue;
                        }
                        photo.frame(p, true, card);
                        check(photo.nameTextView.getX() == x && photo.nameTextView.getY() == y && photo.onlineTextView.getY() == statusY,
                                "title jumped on reversal at " + p);
                        if (p == 0 || p == 1) check(photo.photoTitleAlpha == 1, "missing title at rest");
                        if (p == 0) check(photo.nameY == photo.newTop + dp(flags == 1 ? 54 : 72) - dp(26), "gift row moved name");
                        // The real name is now intentionally visible over the growing photo;
                        // not crossing the photo edge used to be achieved by hiding it.
                        float right = x + photo.nameTextView.getLayoutParams().width * photo.nameTextView.getScaleX();
                        check(x >= -1f && right <= width + 1f && Float.isFinite(y),
                                "moving name leaves viewport at " + p + " width=" + width);
                    }
                }
            }
            NaConfig.INSTANCE.disabled = false;
        }
    }

    private void photoTransition(WindowControls host) throws Exception {
        ProfilePhoto[] holder = new ProfilePhoto[1];
        List<String> defects = new ArrayList<>();
        runOnMainSync(() -> {
            Theme.dark = true; FloatingDockConfig.ru = true;
            holder[0] = new ProfilePhoto(host, true);
            holder[0].rows(true, false);
            host.root.addView(holder[0], 0, new LinearLayout.LayoutParams(-1, host.root.getWidth() + dp(122)));
        });
        waitForIdleSync();
        ProfilePhoto photo = holder[0];
        int w = photo.getWidth(), h = photo.getHeight();
        int full = h - photo.newTop, card = dp(134) + dp(122);
        check(w > dp(240) && h >= w + dp(122), "photo viewport " + w + "x" + h);
        runOnMainSync(() -> {
            photo.frame(0, false, card);
            float name = photo.nameY, status = photo.onlineY;
            float startX = photo.nameTextView.getX();
            photo.frame(.01f, false, card - 1);
            if (Math.abs(name - photo.nameY) > 1 || Math.abs(status - photo.onlineY) > 1)
                defects.add("one-pixel scroll moved title " + (photo.nameY-name) + "px, status " + (photo.onlineY-status) + "px");
            photo.frame(.33f, false, card);
            if (Math.abs(photo.nameTextView.getX() - startX) < 1f
                    || Math.abs(photo.nameTextView.getX() - dp(18)) < 1f)
                defects.add("title did not travel continuously between its anchors");
            float y = photo.nameTextView.getTranslationY();
            photo.frame(.33f, true, card);
            if (Math.abs(y-photo.nameTextView.getTranslationY()) > 1) defects.add("reversal moved title " + (photo.nameTextView.getTranslationY()-y) + "px");
            int padding = photo.avatarsViewPager.getPaddingBottom();
            if (padding != dp(122) || photo.avatarsBlurView.actionSize != padding) defects.add("Gram changed gallery crop by " + (dp(122)-padding) + "px");
        });
        int[] pos = new int[2]; runOnMainSync(() -> photo.getLocationInWindow(pos));
        Bitmap before = null;
        for (int step : new int[]{0, 3, 10, 35, 65, 90, 97, 99, 100, 101, 102, 103}) {
            float value = Math.min(step, 100) / 100f;
            float height = step == 102 ? card + dp(12) : step == 103 ? full - dp(48) : AndroidUtilities.lerp(card, full, value);
            var frame = new java.util.concurrent.CountDownLatch(1);
            runOnMainSync(() -> {
                if (step == 103) photo.rows(false, false);
                photo.gallery(step == 101);
                photo.frame(value, step <= 100, height);
                photo.getViewTreeObserver().registerFrameCommitCallback(frame::countDown);
            });
            check(frame.await(3, java.util.concurrent.TimeUnit.SECONDS), "missing photo frame " + step);
            Bitmap b = Bitmap.createBitmap(w,h,Bitmap.Config.ARGB_8888);
            var copy = new java.util.concurrent.CountDownLatch(1); int[] result = {-1};
            PixelCopy.request(host.getWindow(), new Rect(pos[0],pos[1],pos[0]+w,pos[1]+h), b,
                    r -> { result[0]=r; copy.countDown(); }, host.root.getHandler());
            check(copy.await(3,java.util.concurrent.TimeUnit.SECONDS) && result[0]==PixelCopy.SUCCESS, "photo copy failed");
            try (OutputStream file = host.openFileOutput("photo-" + step + ".png", 0)) { b.compress(Bitmap.CompressFormat.PNG,100,file); }
            if (step == 101) {
                for (int x = dp(8); x < w-dp(8); x+=dp(12)) {
                    int y = h - dp(4);
                    check(Math.abs(Color.blue(before.getPixel(x,y)) - Color.blue(b.getPixel(x,y))) < 8, "blur shifted on gallery handoff");
                }
                long delta = 0;
                for (int y = 0; y < h; y += 4) for (int x = 0; x < w; x += 4) {
                    int a = before.getPixel(x,y), c = b.getPixel(x,y);
                    delta += Math.abs(Color.red(a)-Color.red(c)) + Math.abs(Color.green(a)-Color.green(c)) + Math.abs(Color.blue(a)-Color.blue(c));
                }
                check(16f * delta / (w*h) < 4, "photo jumped on gallery handoff: " + 16f*delta/(w*h));
                before.recycle();
            } else if (step >= 90) {
                int x = w/3, y = Math.round(photo.newTop + height) - dp(4);
                int pixel = b.getPixel(x, y);
                // Both mountain layers have more blue than green, the card underneath has less.
                if (Color.blue(pixel) - Color.green(pixel) < 14)
                    defects.add("exposed card at " + step + " y=" + y + " color=" + Integer.toHexString(pixel));
            }
            check(photo.expressiveProfile.primary.getAlpha() == 1f && photo.expressiveProfile.primary.isShown(), "photo hid actions");
            if (step == 100) before = b; else b.recycle();
        }
        runOnMainSync(() -> host.root.removeView(photo));
        check(defects.isEmpty(), defects.toString());
    }

    private void attachedSettingsAvatar(WindowControls host) throws Exception {
        List<String> actions = new ArrayList<>();
        ExpressiveSettings[] fixture = new ExpressiveSettings[1];
        Integer original = BuiltInFeatures.avatarPosition;
        boolean animated = BuiltInFeatures.animated;
        var firstLayout = new java.util.concurrent.CountDownLatch(1);
        var secondLayout = new java.util.concurrent.CountDownLatch(1);
        try {
            runOnMainSync(() -> {
                BuiltInFeatures.animated = false;
                BuiltInFeatures.setProfileAvatarPosition(BuiltInFeatures.AVATAR_CENTER);
                fixture[0] = settingsWithActionLog(host, actions);
                fixture[0].avatarView.addOnLayoutChangeListener((v, l, t, r, b, oldL, oldT, oldR, oldB) -> {
                    if (BuiltInFeatures.profileAvatarPosition() == BuiltInFeatures.AVATAR_CENTER) firstLayout.countDown();
                    else secondLayout.countDown();
                });
                host.root.addView(fixture[0].profileBlock, -1, -2);
            });
            check(firstLayout.await(3, java.util.concurrent.TimeUnit.SECONDS), "settings avatar did not lay out in window");
            ExpressiveSettings s = fixture[0];
            ViewGroup card = (ViewGroup) s.avatarView.getParent();
            float x = s.avatarView.getX() + s.avatarView.getWidth() / 2f;
            float y = s.avatarView.getY() + s.avatarView.getHeight() / 2f;
            float right = card.getWidth() - dp(28);
            long down = android.os.SystemClock.uptimeMillis();
            runOnMainSync(() -> settingsTouch(card, down, MotionEvent.ACTION_DOWN, x, y));
            android.os.SystemClock.sleep(ViewConfiguration.getLongPressTimeout() + 80L);
            runOnMainSync(() -> {
                settingsTouch(card, down, MotionEvent.ACTION_MOVE, right, y);
                settingsTouch(card, down, MotionEvent.ACTION_UP, right, y);
            });
            check(secondLayout.await(3, java.util.concurrent.TimeUnit.SECONDS), "settings avatar did not reflow");
            check(BuiltInFeatures.profileAvatarPosition() == BuiltInFeatures.AVATAR_RIGHT, "settings drag did not update shared position");
            check(s.avatarView.getRight() == card.getWidth() - dp(16), "settings card did not reflow after drag");
            check(actions.isEmpty(), "settings drag opened the avatar menu");
            runOnMainSync(() -> {
                float tapX = s.avatarView.getX() + s.avatarView.getWidth() / 2f;
                float tapY = s.avatarView.getY() + s.avatarView.getHeight() / 2f;
                long tap = android.os.SystemClock.uptimeMillis();
                settingsTouch(card, tap, MotionEvent.ACTION_DOWN, tapX, tapY);
                settingsTouch(card, tap, MotionEvent.ACTION_UP, tapX, tapY);
            });
            waitForIdleSync();
            check(actions.equals(List.of("photo")), "ordinary settings avatar tap stopped working");
        } finally {
            runOnMainSync(() -> {
                if (fixture[0] != null) host.root.removeView(fixture[0].profileBlock);
                BuiltInFeatures.avatarPosition = original;
                BuiltInFeatures.animated = animated;
            });
        }
    }

    private static void settingsTouch(View card, long down, int action, float x, float y) {
        MotionEvent event = MotionEvent.obtain(down, android.os.SystemClock.uptimeMillis(), action, x, y, 0);
        try {
            card.dispatchTouchEvent(event);
        } finally {
            event.recycle();
        }
    }

    private void attachedControls() throws Exception {
        var intent = new android.content.Intent(getTargetContext(), WindowControls.class)
                .addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK);
        WindowControls host = (WindowControls) startActivitySync(intent);
        try {
            photoTransition(host);
            headerCapture(host);
            attachedCover(host);
            attachedSettingsAvatar(host);
            runOnMainSync(host::addLevel);
            waitForIdleSync();
            runOnMainSync(()->{
                host.level.setTranslationX(host.song.levelLeft(host.pills.getWidth()));
                float x=host.level.getX()+host.level.getWidth()/2f;
                touch(host.pills,x,dp(24),x);
            });
            waitForIdleSync();
            check(host.levelClicks==1,"level did not receive a click in the window");
            runOnMainSync(()->{
                host.level.setVisibility(false);
                float x=host.level.getX()+host.level.getWidth()/2f;
                touch(host.pills,x,dp(24),x);
            });
            waitForIdleSync();
            check(host.levelClicks==1,"hidden level intercepted the click");
            runOnMainSync(host::addLights);
            check(host.lightsAnimated.await(3,java.util.concurrent.TimeUnit.SECONDS),"lights not advancing in a focused window");
            runOnMainSync(()->{
                Bitmap b=Bitmap.createBitmap(host.lightsView.getWidth(),dp(30),Bitmap.Config.ARGB_8888);
                Bitmap blank=b.copy(Bitmap.Config.ARGB_8888,true);Canvas canvas=new Canvas(b);
                BuiltInFeatures.lights=false;host.lights.draw(host.lightsView,canvas,0,1f);
                check(b.sameAs(blank),"disabled lights visible");BuiltInFeatures.lights=true;
                host.lights.draw(host.lightsView,canvas,0,0);check(b.sameAs(blank),"lights after deselection");
                LiteMode.saver=true;host.lights.draw(host.lightsView,canvas,0,1);
                check(!b.sameAs(blank),"power saver hid static lights");
                host.lights.render(new Canvas(blank),b.getWidth(),0,1f,0);check(b.sameAs(blank),"power saver animated lights");
                LiteMode.saver=false;host.root.removeView(host.lightsView);b.eraseColor(0);blank.eraseColor(0);
                host.lights.draw(host.lightsView,canvas,0,1);check(b.sameAs(blank),"lights after detach");b.recycle();blank.recycle();
            });
            for (boolean material : new boolean[]{true,false}) {
                runOnMainSync(() -> host.addTabs(material));
                waitForIdleSync();
                runOnMainSync(() -> host.select(1));
                check(host.finished.await(3, java.util.concurrent.TimeUnit.SECONDS), "no last tab frame");
                waitForIdleSync();
                check(host.frames > 1 && host.last == 1 && host.selected == 2, "no transition to voice");
                check(host.unlockedAtEnd && host.endings == 1, "voice transition finished before unlocking");
                runOnMainSync(() -> {
                    host.select(2);
                    host.root.removeView(host.tabs);
                });
                check(host.last == 1 && host.selected == 3 && host.tabs.isEnabled(), "detach lost music selection");
                check(!host.tabs.isAnimatingIndicator(), "detached animation still running");
            }
            runOnMainSync(() -> {
                BuiltInFeatures.animated = false;
                host.addTabs(true);
                host.editor.focus(PlayerStyleEditor.TARGET_ACTIONS);
            });
            waitForIdleSync();
            runOnMainSync(() -> host.select(1));
            check(host.frames == 1 && host.last == 1 && host.tabs.isEnabled(), "disabled animation queued a frame");
            check(host.editorSelected(1), "preview focus left wrong style tab highlighted");
            check(host.scroll.getScrollY() > 0, "instant editor focus did not reach actions");
            String[] focusTrace={""};
            runOnMainSync(() -> {
                BuiltInFeatures.animated = true;
                host.editor.focus(PlayerStyleEditor.TARGET_CONTROLS);
                host.editor.focus(PlayerStyleEditor.TARGET_COVER);
                focusTrace[0]="selected="+host.editorSelected(0)+" y="+host.scroll.getScrollY();
            });
            waitForIdleSync();
            runOnMainSync(()->focusTrace[0]+=" after layout selected="+host.editorSelected(0)+" y="+host.scroll.getScrollY()
                    +" focus="+host.scroll.findFocus());
            check(host.editorSelected(0) && host.scroll.getScrollY() == 0, "cover tab lost selection "+focusTrace[0]);
        } finally {
            runOnMainSync(host::finish);
        }
    }

    @Override public void onCreate(Bundle args) { start(); }
    @Override public void onStart() {
        runOnMainSync(() -> {
            try {
                ApplicationLoader.applicationContext=getTargetContext();
                dailyTime();
                render(true, true, false, 384, 1f);
                compareProfiles();
                coverPhases();
                for(boolean rtl:new boolean[]{true,false}){
                    LocaleController.isRTL=rtl;
                    for(int width:new int[]{320,360,384,411,600})collapse(dp(width));
                }
                render(false, false, false, 411, 1f);
                render(true, true, false, 320, 1.6f);
                render(false, false, true, 360, 1.25f);
                fonts();
                settings(dp(720), "tablet", true);
                settings(dp(640), "landscape", false);
                BuiltInFeatures.centered = true;
                settings(dp(360), "centered", false);
                BuiltInFeatures.centered = false;
                messageMotion();
            } catch(Throwable t) { error = android.util.Log.getStackTraceString(t); }
        });
        if (error == null) {
            try { attachedControls(); } catch (Throwable t) { error = android.util.Log.getStackTraceString(t); }
        }
        Bundle result = new Bundle();
        result.putString("stream", error == null ? passed + " Android expressive checks passed\n" : error);
        finish(error == null ? -1 : 0, result);
    }
}
