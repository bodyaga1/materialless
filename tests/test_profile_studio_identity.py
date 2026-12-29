"""Profile Studio resolves the real profile's guarded identity; live cover layers share its renderer."""
from pathlib import Path
import shutil
import subprocess
import pytest
from java_source import java_block

ROOT = Path(__file__).resolve().parents[1]
JAVA = ROOT / "TMessagesProj/src/main/java"
SRC = JAVA / "app/exteraless/settingslist"


def test_actual_identity_and_premium_guard(tmp_path):
    javac, java = shutil.which("javac"), shutil.which("java")
    if not javac or not java:
        pytest.skip("JDK required")
    files = {}

    def add(name, data):
        file = tmp_path / name
        file.parent.mkdir(parents=True, exist_ok=True)
        file.write_text(data)
        files[name] = file

    add("org/telegram/tgnet/TLObject.java", "package org.telegram.tgnet;public class TLObject {}")
    add("org/telegram/tgnet/TLRPC.java", """package org.telegram.tgnet;
        public class TLRPC {
            public static class PeerColor {public int flags;public long background_emoji_id;}
            public static class TL_peerColor extends PeerColor {}
            public static class EmojiStatus {}
            public static class TL_emojiStatus extends EmojiStatus {public int flags,until;public long document_id;}
            public static class TL_emojiStatusCollectible extends EmojiStatus {public int flags,until;public long document_id,pattern_document_id;}
            public static class User extends TLObject {public long id,bot_verification_icon;public boolean self,premium,scam,fake,verified;
                public PeerColor profile_color;public EmojiStatus emoji_status;}
            public static class Chat extends TLObject {public long id,bot_verification_icon;public boolean scam,fake,verified;
                public String title="Chat";public PeerColor profile_color;public EmojiStatus emoji_status;}
            public static class Document {public long id;public Document(long i){id=i;}}
        }""")
    add("org/telegram/messenger/MessagesController.java", """package org.telegram.messenger;
        import org.telegram.tgnet.TLRPC;public class MessagesController {
        public static boolean isSupportUser(TLRPC.User user){return user!=null && user.id==999;}}""")
    user = (JAVA / "org/telegram/messenger/UserObject.java").read_text()
    chat = (JAVA / "org/telegram/messenger/ChatObject.java").read_text()
    dialog = (JAVA / "org/telegram/messenger/DialogObject.java").read_text()
    add("org/telegram/messenger/UserObject.java", """package org.telegram.messenger;
        import org.telegram.tgnet.TLRPC;import xyz.nextalone.nagram.helper.LocalPeerColorHelper;
        public class UserObject {public static String getUserName(TLRPC.User user){return "User "+user.id;}"""
        + java_block(user, "public static long getProfileEmojiId(TLRPC.User user)") + "}")
    add("org/telegram/messenger/ChatObject.java", "package org.telegram.messenger;import org.telegram.tgnet.TLRPC;public class ChatObject {"
        + java_block(chat, "public static long getProfileEmojiId(TLRPC.Chat chat)") + "}")
    add("org/telegram/messenger/DialogObject.java", "package org.telegram.messenger;import org.telegram.tgnet.TLRPC;public class DialogObject {"
        + java_block(dialog, "public static long getEmojiStatusDocumentId(TLRPC.EmojiStatus emojiStatus)") + "}")
    add("tw/nekomimi/nekogram/NekoConfig.java", """package tw.nekomimi.nekogram;
        public class NekoConfig {public static final Config localPremium=new Config();
        public static class Config {public boolean enabled=true;public boolean Bool(){return enabled;}}}""")
    add("xyz/nextalone/nagram/helper/LocalPeerColorHelper.java", """package xyz.nextalone.nagram.helper;
        import org.telegram.tgnet.TLRPC;import tw.nekomimi.nekogram.NekoConfig;
        public class LocalPeerColorHelper {
        public static Long getProfileEmojiId(TLRPC.User user){return user.id==10 && NekoConfig.localPremium.Bool()?700L:null;}}""")
    add("xyz/nextalone/nagram/helper/LocalPremiumStatusHelper.java", """package xyz.nextalone.nagram.helper;
        import org.telegram.tgnet.TLRPC;import tw.nekomimi.nekogram.NekoConfig;
        public class LocalPremiumStatusHelper {
        public static boolean isLocalUser(long id){return id==10;}
        public static Long getStoredDocumentId(TLRPC.User user){return user.id==10?42L:null;}
        public static Long getDocumentId(TLRPC.User user){return NekoConfig.localPremium.Bool()?getStoredDocumentId(user):null;}}""")
    premium = (JAVA / "app/exteraless/premium/SharedLocalPremium.java").read_text()
    add("app/exteraless/premium/SharedLocalPremium.java", """package app.exteraless.premium;
        import org.telegram.tgnet.TLRPC;import org.telegram.messenger.*;
        import xyz.nextalone.nagram.helper.LocalPremiumStatusHelper;import tw.nekomimi.nekogram.NekoConfig;
        public class SharedLocalPremium {
            public static boolean hidden, remoteHidden;
            public static boolean hideNameDecoration(long id){return id==10 && hidden;}
            public static class PublicDesign {boolean hideStar(){return remoteHidden;}}
            public static class Appearance {public long emoji=777;public boolean icon=true;public PublicDesign design=new PublicDesign();public long activeStatusDocumentId(){return 778;}}
            public static Appearance appearance(long id){return id==20?new Appearance():null;}
        """ + java_block(premium, "public static TLRPC.EmojiStatus nameStatus(TLRPC.User user)")
        + java_block(premium, "public static boolean showNameStar(TLRPC.User user)") + "}")
    add("org/json/JSONObject.java", """package org.json;public class JSONObject {
        public String optString(String k){return k.equals("title")?"Gift":"";}
        public String optString(String k,String fallback){return "💎";}
    }""")
    add("app/exteraless/gifts/MateriallessGifts.java", """package app.exteraless.gifts;
        import org.telegram.tgnet.TLRPC;import org.json.JSONObject;
        public class MateriallessGifts {
            public static long giftPeer;public static int requestedAccount=-1;public static boolean cached=true;
            public static JSONObject badge(long id){return id==giftPeer?new JSONObject():null;}
            public static TLRPC.Document cachedArtwork(int account,JSONObject gift){requestedAccount=account;return cached?new TLRPC.Document(888):null;}
        }""")
    add("app/exteraless/badges/MultiBadgeDrawable.java", "package app.exteraless.badges;public class MultiBadgeDrawable {public static final int MAX=3, PROFILE_MAX=4;}")
    add("com/exteragram/messenger/api/dto/BadgeDTO.java", """package com.exteragram.messenger.api.dto;
        public class BadgeDTO {final long id;public String label;public BadgeDTO(long id,String label){this.id=id;this.label=label;}
        public long getDocumentId(){return id;}public String getText(){return label;}}""")
    add("com/exteragram/messenger/badges/BadgesController.java", """package com.exteragram.messenger.badges;
        import org.telegram.tgnet.TLObject;import com.exteragram.messenger.api.dto.BadgeDTO;import java.util.*;
        public class BadgesController {public static final BadgesController INSTANCE=new BadgesController();
        public final BadgeDTO first=new BadgeDTO(111,"Developer");public int reads;
        public List<BadgeDTO> getProfileBadges(TLObject obj){reads++;return List.of(first,new BadgeDTO(112,"Second"),new BadgeDTO(113,"Third"),new BadgeDTO(114,"Extra"));}}""")
    add("app/exteraless/settingslist/IdentityProbe.java", """package app.exteraless.settingslist;
        import org.telegram.tgnet.TLRPC;
        import app.exteraless.premium.SharedLocalPremium;import app.exteraless.gifts.MateriallessGifts;
        import com.exteragram.messenger.badges.BadgesController;import tw.nekomimi.nekogram.NekoConfig;
        class IdentityProbe {
            static void check(boolean ok,String message){if(!ok)throw new AssertionError(message);}
            static TLRPC.TL_emojiStatus status(long doc){var s=new TLRPC.TL_emojiStatus();s.document_id=doc;return s;}
            public static void main(String[] args) {
                TLRPC.User own=new TLRPC.User();own.self=true;own.id=10;own.emoji_status=status(42);own.bot_verification_icon=17;
                var id=ProfileStudioIdentity.resolve(2,own,"Actual nickname");
                check(id.name().equals("Actual nickname")&&id.status()==42&&!id.premiumStar()&&id.pattern()==700&&id.botVerification()==17,"actual own local profile");
                check(id.badges().size()==4&&id.badges().get(3).documentId()==114&&id.badges().get(0).documentId()==111&&id.badges().get(0).label().equals("Developer"),"real badges capped");
                BadgesController.INSTANCE.first.label="Changed";check(id.badges().get(0).label().equals("Developer"),"independent snapshot");
                SharedLocalPremium.hidden=true;
                id=ProfileStudioIdentity.resolve(2,own,null);
                check(id.name().equals("User 10")&&id.status()==0&&!id.premiumStar()&&id.pattern()==700,"hide local name ornaments, not cover");
                NekoConfig.localPremium.enabled=false;
                id=ProfileStudioIdentity.resolve(2,own,null);
                check(id.pattern()==0&&id.status()==0&&!id.premiumStar(),"disabling LP excludes cached local status/pattern");
                own.premium=true;own.emoji_status=status(420);
                id=ProfileStudioIdentity.resolve(2,own,null);
                check(id.status()==420&&!id.premiumStar(),"server status remains");
                own.emoji_status=null;
                check(!ProfileStudioIdentity.resolve(2,own,null).premiumStar()&&own.premium,"owner can hide star without altering Premium entitlement");
                own.premium=false;SharedLocalPremium.hidden=false;NekoConfig.localPremium.enabled=true;
                own.verified=true;
                int reads=BadgesController.INSTANCE.reads;
                id=ProfileStudioIdentity.resolve(2,own,null);
                check(id.verified()&&id.badges().isEmpty()&&BadgesController.INSTANCE.reads==reads,"verified supersedes badge lookup");
                own.scam=true;id=ProfileStudioIdentity.resolve(2,own,null);
                check(id.warning()==0&&!id.verified()&&id.badges().isEmpty(),"scam supersedes verified");
                own.scam=false;own.verified=false;
                MateriallessGifts.giftPeer=10;
                id=ProfileStudioIdentity.resolve(2,own,null);
                check(id.gift()&&id.giftArtwork().id==888&&id.status()==0&&!id.premiumStar()&&MateriallessGifts.requestedAccount==2,"gift precedence and original account");
                MateriallessGifts.cached=false;check(ProfileStudioIdentity.resolve(2,own,null).giftFallback().equals("💎"),"actual cached gift fallback");
                TLRPC.User peer=new TLRPC.User();peer.id=20;id=ProfileStudioIdentity.resolve(1,peer,null);
                check(id.pattern()==777&&id.status()==778,"other peer's cached shared decoration");
                peer.premium=true;SharedLocalPremium.remoteHidden=true;
                check(!SharedLocalPremium.showNameStar(peer)&&peer.premium&&SharedLocalPremium.nameStatus(peer)==null,"remote owner hide applies to premium star and synthetic shared status");
                peer.emoji_status=status(44);
                check(ProfileStudioIdentity.resolve(1,peer,null).status()==44,"remote genuine server status preserved");
                SharedLocalPremium.remoteHidden=false;peer.premium=false;
                peer.id=999;peer.emoji_status=status(22);
                id=ProfileStudioIdentity.resolve(1,peer,null);check(id.status()==0&&!id.premiumStar(),"support bypass unchanged");
                TLRPC.Chat channel=new TLRPC.Chat();channel.id=9;
                var collectible=new TLRPC.TL_emojiStatusCollectible();collectible.document_id=901;collectible.pattern_document_id=902;
                channel.emoji_status=collectible;
                id=ProfileStudioIdentity.resolve(0,channel,null);
                check(id.pattern()==902&&id.status()==901&&id.collectibleStatus()&&!id.premiumStar(),"channel collectible pattern and name");
            }
        }""")
    subprocess.run([javac, "-d", str(tmp_path), *map(str, files.values()), str(SRC / "ProfileStudioIdentity.java"), str(JAVA / "app/exteraless/badges/SupporterBadge.java")],
                   check=True, timeout=30)
    subprocess.run([java, "-cp", str(tmp_path), "app.exteraless.settingslist.IdentityProbe"], check=True, timeout=30)


def test_real_studio_uses_guarded_identity_and_layers():
    editor = (SRC / "ProfileStudioEditor.java").read_text()
    preview = (SRC / "ProfileStudioPreview.java").read_text()
    profile = (JAVA / "org/telegram/ui/ProfileActivity.java").read_text()
    settings = (JAVA / "app/exteraless/settings/MateriallessSettingsActivity.java").read_text()
    assert "ProfileStudioIdentity.resolve(getCurrentAccount(), peer, displayedName)" in java_block(editor, "public View createView(")
    assert "nameTextView == null ? null : nameTextView.getText()" in java_block(profile, "private void showProfileStudio()")
    assert "ProfileStudioEditor.create(getResourceProvider(), account, user, true" in java_block(settings, "private void chooseProfileStudio()")
    assert preview.index("pattern.setCurrentAccount(account)") < preview.index("pattern.set(identity.pattern(), false)")
    assert "drawable.setCurrentAccount(account)" in java_block(preview, "private static AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable emoji(")
    assert "badges.setCurrentAccount(account)" in preview
    hero = java_block(preview, "private final class Hero")
    draw = java_block(hero, "protected void onDraw(Canvas canvas)")
    assert draw.index("renderer.drawWash(canvas") < draw.index("StarGiftPatterns.drawProfileAnimatedPattern")
    assert draw.index("StarGiftPatterns.drawProfileAnimatedPattern") < draw.index("if (renderer.coverArtVisible(personalized()))")
    assert "nativeColor != null || identity.hasPattern()" in hero
    assert "if (!previewVisible() || !renderer.isCoverAnimated(personalized()))" in hero
    assert "removeCallbacks(coverFrame)" in hero
    detach = java_block(preview, "protected void onDetachedFromWindow()")
    assert "attachDecorations(false)" in detach and "hero.stopCoverMotion()" in detach
    assert "name.setMaxWidth(max)" in java_block(preview, "private void measureName(")
