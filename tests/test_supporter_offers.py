"""Price presentation and verified owner-only navigation; never payment or ownership mutation."""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
BADGES = ROOT / "TMessagesProj/src/main/java/app/exteraless/badges"
SHEET = (BADGES / "SupporterSheet.java").read_text()


def test_support_menu_lists_preview_and_manual_terms():
    settings = (BADGES.parent / "settings/MateriallessSettingsActivity.java").read_text()
    assert "SupporterSheet.showSelf(this)" in settings
    assert "Четыре номерные печати за звёзды" in settings
    assert "showCatalogue(fragment, true);" in java_block(SHEET, "public static void showSelf")
    assert "showCatalogue(fragment, false);" in java_block(SHEET, "public static void showCollection")
    menu = java_block(SHEET, "private static void showCatalogue")
    assert "supportOnly ? SupporterOffers.KINDS" in menu
    assert "SupporterBadge.Kind.availableKinds()" in menu
    assert "SupporterSealDrawable.thumbnail(context, kind)" in menu
    assert "SupporterOffers.price(kind)" in menu and 'StarsIntroActivity.replaceStarsWithPlain(price + " ⭐", .8f)' in menu
    assert "if (price > 0)" in menu and "Уже в твоей коллекции" in menu
    assert "выдаст печать вручную после проверки" in menu
    assert "sameAccount(fragment, account, sender)" in menu
    assert "showKind(fragment, kind)" in menu
    assert "collectibleOf(self.id, kind.displayId)" in java_block(SHEET, "private static void showKind")
    detail = java_block(SHEET, "private SupporterSheet(")
    assert 'StarsIntroActivity.replaceStarsWithPlain(supportPrice + " ⭐' in detail
    assert "StarsIntroActivity.replaceStarsWithPlain(instructions[0], .7f)" in detail
    assert "CharSequence subtitle" in java_block(SHEET, "private void perk(")
    native = (ROOT / "TMessagesProj/src/main/java/org/telegram/ui/Stars/StarsIntroActivity.java").read_text()
    plain = java_block(native, "public static SpannableStringBuilder replaceStarsWithPlain(boolean ton, CharSequence cs, float scale, ColoredImageSpan[] spanArr)")
    assert "R.drawable.star_small_inner" in plain and "span.recolorDrawable = false" in plain
    assert "supportInstructions(kind)" in detail
    assert "SupporterSealView(context, badge, kind" in detail
    assert "boolean canSupport = supporter && sender != 0;" in detail
    assert 'tr("Пожертвовать", "Donate")' in detail
    assert "instructions[0]" in detail and "instructions[1]" in detail and "instructions[2]" in detail
    assert "setAllowNestedScroll(false)" in detail and "handleBlankSwipe(event, scroll, action)" in detail
    assert "openSupportOwner(fragment, account, sender)" in detail
    assert "BadgeGrant" not in detail and "NewYearClaims.claim" not in detail
    callback = java_block(SHEET, "private static void openSupportOwner")
    assert "GiftSheet" not in callback and "sendMessage" not in callback
    assert "getUserNameResolver()" in callback and "peerId == SupporterOffers.OWNER_ID" in callback
    assert "openChatOrProfileWith" in callback
    assert "oppochatt" in callback
    assert "collectibleOf" not in callback
    # Contact ID comes from the already verified owner-reserved seal, not a mutable username.
    assert "PREVIEW_OWNER = 5714769221L" in (BADGES / "NewYearAnnouncement.java").read_text()


@pytest.mark.skipif(not shutil.which("javac"), reason="host JDK required")
def test_real_offer_prices_copy_and_contact_guards(tmp_path):
    methods = "\n".join(java_block(SHEET, signature) for signature in (
        "public static String kindName",
        "private static boolean sameAccount",
        "private static boolean isOwnerProfile",
        "private static void openSupportOwner",
        "private static String[] supportInstructions",
    ))
    program = r'''
package app.exteraless.badges;
import java.util.*;
import java.util.function.Consumer;

public class SupportOfferProbe {
    static boolean ru;
    static String tr(String russian, String english) { return ru ? russian : english; }
    static class TLRPC {
        static class User {
            long id;
            boolean min, bot, scam, fake, deleted;
            User(long id) { this.id = id; }
        }
    }
    static class UserObject { static boolean isDeleted(TLRPC.User u) { return u.deleted; } }
    static class UserConfig {
        static int selectedAccount = 0;
        static UserConfig conf = new UserConfig();
        long sender = 123;
        static UserConfig getInstance(int a) { return conf; }
        long getClientUserId() { return sender; }
        TLRPC.User getCurrentUser() { return new TLRPC.User(sender); }
    }
    static class BaseFragment {
        boolean isFinished, removing, paused;
        int account;
        Object activity = new Object();
        ExpressiveActionSheet dialog;
        int getCurrentAccount(){return account;}
        boolean isRemovingFromStack(){return removing;}
        Object getParentActivity(){return activity;}
        Object getResourceProvider(){return null;}
        boolean isPaused(){return paused;}
        void showDialog(ExpressiveActionSheet d){dialog=d;}
    }
    static class R { static class drawable { static final int msg_info=1; } }
    static class ExpressiveActionSheet {
        final String body; final Runnable confirm;
        ExpressiveActionSheet(String b,Runnable c){body=b;confirm=c;}
        static ExpressiveActionSheet createIconConfirmation(Object a,Object p,String t,int i,String body,String no,String yes,Runnable c) {
            return new ExpressiveActionSheet(body,c);
        }
    }
    static class MessagesController {
        static MessagesController instance = new MessagesController();
        final Map<Long,TLRPC.User> users = new HashMap<>();
        final Resolver resolver = new Resolver();
        TLRPC.User opened;
        String channel;
        static MessagesController getInstance(int a){return instance;}
        TLRPC.User getUser(Long id){return users.get(id);}
        Resolver getUserNameResolver(){return resolver;}
        void openChatOrProfileWith(TLRPC.User user,Object chat,BaseFragment f,int type,boolean close) {
            expect(type==0,"profile, not chat");
            opened=user;
        }
        void openByUserName(String u,BaseFragment f,int mode){channel=u;}
    }
    static class Resolver {
        Consumer<Long> callback;
        void resolve(String username,String referrer,boolean force,Consumer<Long> cb){
            expect(username.equals("letzlarp") && referrer==null && force,"fresh native Telegram handle lookup");
            callback=cb;
        }
        void complete(Long id){Consumer<Long> c=callback; callback=null;c.accept(id);}
    }
    // METHODS
    static void expect(boolean v,String info){if(!v)throw new AssertionError(info);}
    static void reset(){
        MessagesController.instance=new MessagesController();
        UserConfig.selectedAccount=0;
        UserConfig.conf.sender=123;
    }
    public static void main(String[] args) {
        expect(SupporterOffers.OWNER_ID==5714769221L,"pinned user");
        expect(SupporterOffers.KINDS.equals(List.of(
            SupporterBadge.Kind.SUPPORTER,SupporterBadge.Kind.SUPPORTER_SILVER,
            SupporterBadge.Kind.SUPPORTER_GOLD,SupporterBadge.Kind.SUPPORTER_DIAMOND)),
            "four tiers in ascending order");
        int[] prices={15,25,50,100};
        for(int i=0;i<prices.length;i++){
            SupporterBadge.Kind kind=SupporterOffers.KINDS.get(i);
            expect(SupporterOffers.price(kind)==prices[i],"exact Stars amount");
            for(boolean locale:new boolean[]{false,true}){
                ru=locale;
                String[] steps=supportInstructions(kind);
                expect(steps.length==3,"three clear steps");
                String copy=String.join(" ",steps);
                expect(copy.contains("@letzlarp") && !copy.contains("5714769221"),"clean recipient copy; ID verified separately");
                expect(copy.contains(prices[i]+" ⭐") && copy.contains(kindName(kind)),"selected product and price");
                expect(copy.contains(ru?"вручную":"manually"),"manual fulfilment disclosure");
                expect(copy.contains(ru?"Не скрывай":"Don't hide"),"sender visibility");
            }
        }
        for(SupporterBadge.Kind kind:SupporterBadge.Kind.values())
            if(!SupporterOffers.KINDS.contains(kind))expect(SupporterOffers.price(kind)==0,"free/other seals never priced");

        reset(); BaseFragment f=new BaseFragment();
        MessagesController c=MessagesController.instance;
        long id=SupporterOffers.OWNER_ID;
        TLRPC.User owner=new TLRPC.User(id);
        c.users.put(id, owner);
        openSupportOwner(f,0,123);
        expect(c.opened==owner && c.resolver.callback==null,"known correct profile opens directly");

        reset(); f=new BaseFragment();c=MessagesController.instance;
        openSupportOwner(f,0,123);
        expect(c.opened==null && c.resolver.callback!=null,"unknown profile requires resolution");
        c.users.put(id,owner);c.resolver.complete(id);
        expect(c.opened==owner && f.dialog==null,"resolved exact ID opens");

        reset(); f=new BaseFragment();c=MessagesController.instance;
        openSupportOwner(f,0,123);
        c.users.put(999L,new TLRPC.User(999L));c.resolver.complete(999L);
        expect(c.opened==null && f.dialog!=null && f.dialog.body.contains("@oppochatt"),"recycled handle fails closed");
        expect(c.channel==null,"no automatic fallback navigation");
        f.dialog.confirm.run();
        expect("oppochatt".equals(c.channel),"explicit safe channel fallback");

        for(int mode=0;mode<5;mode++){
            reset(); f=new BaseFragment();c=MessagesController.instance;
            openSupportOwner(f,0,123);
            if(mode==0)f.isFinished=true;
            if(mode==1)f.removing=true;
            if(mode==2)f.paused=true;
            if(mode==3)UserConfig.conf.sender=321;
            if(mode==4)UserConfig.selectedAccount=1;
            c.users.put(id,owner);c.resolver.complete(id);
            expect(c.opened==null && f.dialog==null,"stale UI/account callback suppressed");
        }

        for(int mode=0;mode<5;mode++){
            reset();f=new BaseFragment();c=MessagesController.instance;
            TLRPC.User unsafe=new TLRPC.User(id);
            unsafe.min=mode==0;unsafe.bot=mode==1;unsafe.fake=mode==2;unsafe.scam=mode==3;unsafe.deleted=mode==4;
            c.users.put(id,unsafe);
            openSupportOwner(f,0,123);
            c.resolver.complete(id);
            expect(c.opened==null && f.dialog!=null,"invalid recipient fails closed");
        }

        reset(); f=new BaseFragment();c=MessagesController.instance;
        UserConfig.conf.sender=id;
        openSupportOwner(f,0,id);
        expect(c.resolver.callback==null && c.opened!=null && c.opened.id==id,"owner can preview own verified profile; no payment is sent");
    }
}
'''.replace("// METHODS", methods)
    probe = tmp_path / "SupportOfferProbe.java"
    probe.write_text(program)
    subprocess.run(["javac", "-d", str(tmp_path), str(BADGES / "SupporterBadge.java"),
                    str(BADGES / "SupporterOffers.java"), str(probe)], check=True)
    subprocess.run(["java", "-cp", str(tmp_path), "app.exteraless.badges.SupportOfferProbe"], check=True)
