"""Verify actual nested-menu row builders, legacy search offsets and deep-link aliases."""
from pathlib import Path
import re
import shutil
import subprocess

import pytest
from java_source import java_block
from xml.etree import ElementTree

JAVA = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'
SETTINGS = JAVA / 'app/exteraless/settings'


def screen_methods(name):
    source = (SETTINGS / (name + '.java')).read_text()
    fields = '\n'.join(f'int {n} = -1;' for n in re.findall(r'private int (\w+Row)(?:\s*=\s*-1)?;', source))
    fields += '\n' + '\n'.join(f'boolean {n};' for n in re.findall(r'private boolean (\w+Expanded);', source))
    signatures = ['protected void updateRows()']
    signatures.extend(re.findall(r'private void (?:add\w+Rows|updateChatRows)\(\)', source))
    for optional in ('protected List<CollapsibleGroup> collapsibleGroups()', 'protected boolean useLegacySearchOrder()'):
        if optional in source:
            signatures.append(optional)
    methods = '\n'.join(java_block(source, sig) for sig in signatures)
    methods = methods.replace('app.exteraless.features.BuiltInFeatures.', 'BuiltInFeatures.')
    if name == 'OpenExteraChatsActivity':
        fields += '\n final int screen=SCREEN_CHATS; static final int SCREEN_CHATS=0, SCREEN_MENUS=1, SCREEN_MEDIA=2, SCREEN_HIDING=3;'
        methods += '\nvoid updateMenuRows(){} void updateMediaRows(){} void updateHidingRows(){}'
    elif name == 'OpenExteraGeneralActivity':
        fields += '\n static final int PUSH_SERVICE_IN_APP=0, PUSH_SERVICE_UNIFIED=2;'
    return fields + '\n' + methods


@pytest.mark.skipif(not shutil.which('javac'), reason='requires JDK')
def test_nested_menu_order_preserves_search_offsets_and_visibility(tmp_path):
    base = (JAVA / 'tw/nekomimi/nekogram/settings/BaseNekoSettingsActivity.java').read_text()
    add_rows = '\n'.join(java_block(base, sig) for sig in ('protected int addRow()', 'protected int addRow(String... keys)', 'protected String resolveRowKey('))
    search = base[base.index('    protected static final class CollapsibleGroup'):base.index('    public int getSearchGuid()')]
    section = (SETTINGS / 'MateriallessSectionSettingsActivity.java').read_text()
    legacy = section[section.index('    @Override protected boolean usesMateriallessSectionColors()'):section.rindex('}')]
    harness = r'''
import java.util.*;
import java.util.function.*;
class NestedIaProbe {
    static class Config {int value;String key;Config(String k){key=k;}int Int(){return value;}boolean Bool(){return value!=0;}String getKey(){return key;}}
    static class NaConfig {
        static NaConfig INSTANCE = new NaConfig();
        Config archive=new Config("hideArchive"), emoji=new Config("SendLockedCustomEmojiAsSticker"),incoming=new Config("DoubleTapIncoming"),outgoing=new Config("DoubleTapOutgoing"),push=new Config("PushServiceType");
        Config getHideArchive(){return archive;}Config getSendLockedCustomEmojiAsSticker(){return emoji;}
        Config getDoubleTapAction(){return incoming;}Config getDoubleTapActionOut(){return outgoing;}Config getPushServiceType(){return push;}
    }
    static class NekoConfig {
        static int DNS_TYPE_CUSTOM_DOH=9;
        static Config dnsType=new Config("dnsType"),useOSMDroidMap=new Config("useOSMDroidMap"),useChatAttachMediaMenu=new Config("useChatAttachMediaMenu");
    }
    static class DoubleTap {static final int DOUBLE_TAP_ACTION_SEND_REACTIONS=5;}
    static class Build {static String MANUFACTURER="Other";}
    static class BuiltInFeatures {static boolean separate;static boolean separateAyuSettings(){return separate;}static boolean headerRedesignsEnabled(){return true;}}
    static class Controller {int folders=1;List<Integer> getDialogFilters(){return Collections.nCopies(folders,0);}}
    static class BaseNekoSettingsActivity {
        int rowCount;
        final HashMap<String,Integer> rowMap=new HashMap<>();
        final HashMap<Integer,String> rowMapReverse=new HashMap<>();
        final Controller controller=new Controller();Controller getMessagesController(){return controller;}
        protected boolean usesMateriallessSectionColors(){return false;}
        protected void updateRows(){rowCount=0;rowMap.clear();rowMapReverse.clear();}
        // ADDROWS
        // SEARCH
    }
    static class MateriallessSectionSettingsActivity extends BaseNekoSettingsActivity {
        // LEGACY
    }
    static class OpenExteraAppearanceActivity extends MateriallessSectionSettingsActivity {
        // APPEARANCE
    }
    static class OpenExteraGeneralActivity extends MateriallessSectionSettingsActivity {
        // GENERAL
    }
    static class OpenExteraChatsActivity extends MateriallessSectionSettingsActivity {
        // CHATS
    }
    static class OpenExteraOtherActivity extends MateriallessSectionSettingsActivity {
        // OTHER
    }
    static void expect(boolean b,String message){if(!b)throw new AssertionError(message);}
    static Map<Integer,String> offsets(List<String> positional){
        var out=new HashMap<Integer,String>();for(int i=0;i<positional.size();i++)if(positional.get(i)!=null)out.put(i,positional.get(i));return out;
    }
    static void add(List<String> out,String... values){out.addAll(Arrays.asList(values));}
    static void checkSearch(BaseNekoSettingsActivity screen,List<String> legacy,String label){
        var visual=new HashMap<>(screen.getRowMapReverse());int count=screen.rowCount;
        screen.buildRowsForSearch();
        expect(screen.getSearchRows().equals(offsets(legacy)),label+" legacy search IDs changed: "+screen.getSearchRows()+" != "+offsets(legacy));
        expect(visual.equals(screen.getRowMapReverse())&&count==screen.rowCount,label+" indexing changed the current menu order/expansion");
    }
    static void before(BaseNekoSettingsActivity screen,String first,String second){
        expect(screen.rowMap.containsKey(first)&&screen.rowMap.containsKey(second)&&screen.rowMap.get(first)<screen.rowMap.get(second),first+" must be above "+second);
    }
    static List<String> appearanceLegacy(boolean folders){
        var old=new ArrayList<String>();
        add(old,"avatarCorners","singleCornerRadius",null,"chatListHeader","chatListPreview","forceSnow","snowParticles","centerTitle","senderMiniAvatars","titleText",null);
        add(old,"foldersHeader","foldersPreview","tabTitleStyle");if(folders)add(old,"startupFolder");add(old,"tabCounter",null);
        add(old,"linksHeader","appNavigation","iconPacks","emojiSets","pillStack","playerStyle","hiding",null);
        add(old,"appearanceHeader","fabShape","useSystemFonts","md3Styles","md3Loading","md3Slider","md3Switch","md3ChatHeader","md3NavBar","md3ListItems","md3Player","md3MiniPlayer","md3QrScanner","iosStyles","iosNavBar","iosChatHeader","gooeyAvatar","customThemes",null);
        add(old,"sectionsHeader","sectionRadius","separateHeaders","dividerStyle",null,"blurHeader","glassOutline","glassMessageMenu","forceBlur","disableAvatarBlur",null);return old;
    }
    static List<String> generalLegacy(boolean doh,boolean archive,boolean osm,int push,boolean nothing){
        var old=new ArrayList<String>();
        add(old,"translateHeader","translator","translateInSheet",null,"generalHeader","disableNumberRounding","formatTimeWithSeconds","inAppVibration","filterZalgo",null);
        add(old,"speedHeader","downloadSpeed","uploadBoost","IPv6","dnsType");if(doh)add(old,"customDoH");add(old,(String)null);
        add(old,"storageHeader","saveToChatSubfolder","savePath",null,"botPrivacyHeader","botPrivacyAccount",null,"profileHeader","relativeLastSeen","hidePhone","showIdAndDc",null);
        add(old,"archiveHeader","sortByUnread","unlimitedPinnedDialogs","hideArchive");if(!archive)add(old,"archiveOnPull");add(old,"disableUnarchiveSwipe",null);
        add(old,"mapsHeader","mapProvider");if(!osm)add(old,"mapDriftingFix");add(old,"mapPreview",null);
        add(old,"notificationsHeader","pushServiceType");if(push==2)add(old,"pushServiceTypeUnifiedGateway");if(push==0)add(old,"pushServiceTypeInAppDialog");add(old,"disableNotificationBubbles","pushStatus","batteryOptimization");if(nothing)add(old,"glyph");add(old,(String)null);
        return old;
    }
    static List<String> chatsLegacy(boolean reaction){
        var old=new ArrayList<String>();
        add(old,"stickerSize","stickerTime","replies",null,"stickerShapeHeader","stickerShape",null,"stickersHeader","SendLockedCustomEmojiAsSticker","unlimited",null);
        add(old,"linksHeader","menus","media","aiChat","chatSettings",null,"doubleTapHeader","doubleTapPreview","doubleTapIncoming","doubleTapOutgoing");if(reaction)add(old,"doubleTapReaction");add(old,"swipeActions",null);
        add(old,"chatsHeader","quickTransition","deleteChatForBothSides","hideKeyboardOnScroll",null,"inputHeader","addCommaAfterMention","inlineMathResult","inlineMathSettings","pinnedHashtags","tapToSwitchRecord","keepAttachButton",null);
        add(old,"searchHeader","disableGlobalSearch","searchHashtagChat","searchHashtagChannel",null,"messagesHeader","removeMessageTail","unreadCapsule","replaceEdited","showOnlineStatus","showResultsBeforeVoting","dateOfForwardedMsg","showTimeHint","rememberAllBackMessages",null);
        add(old,"linkConfirmationsHeader","fixLinkPreview","disableLinkPreviewByDefault","openLinkConfirmation","askWhen","stripTracking","trackingFilter",null,"channelPostsHeader","wideChannelPostsPreview","wideChannelPosts","wideFeedPosts",null);
        return old;
    }
    static List<String> otherLegacy(boolean separate){
        var old=new ArrayList<String>();add(old,"googleHeader","crashReports","contentCapture",null);if(!separate)add(old,"nagramHeader","ayuMoments",null);add(old,"experimentalHeader","sensitiveDisableFiltering",null,"backupHeader","exportEtgSettings","importEtgSettings",null,"resetSettings","deleteAccount",null);return old;
    }
    static void checkAppearance(){
        for(boolean folders:new boolean[]{false,true}){
            var screen=new OpenExteraAppearanceActivity();screen.controller.folders=folders?2:1;screen.updateRows();
            before(screen,"appNavigation","avatarCorners");before(screen,"md3Styles","chatListPreview");
            expect(!screen.rowMap.containsKey("md3Loading")&&!screen.rowMap.containsKey("iosNavBar"),"existing collapsible groups opened unexpectedly");
            checkSearch(screen,appearanceLegacy(folders),"appearance");
            var visible=new HashSet<>(screen.getRowMapReverse().values());
            var expected=new HashSet<>(offsets(appearanceLegacy(folders)).values());
            expected.removeAll(Arrays.asList("md3Loading","md3Slider","md3Switch","md3ChatHeader","md3NavBar","md3ListItems","md3Player","md3MiniPlayer","md3QrScanner","iosNavBar","iosChatHeader"));
            expect(visible.equals(expected),"appearance has missing/duplicated rows");
            expect(screen.expandGroupFor("MD3LOADING")&&screen.resolveRowKey("md3loading").equals("md3Loading"),"deep link failed to reveal Material subgroup");
            expect(!screen.rowMap.containsKey("iosNavBar"),"Material search opened unrelated iOS group");
            checkSearch(screen,appearanceLegacy(folders),"expanded appearance");
        }
    }
    static void checkGeneral(){
        for(int bits=0;bits<16;bits++)for(int push=0;push<=2;push++){
            boolean doh=(bits&1)!=0,archive=(bits&2)!=0,osm=(bits&4)!=0,nothing=(bits&8)!=0;
            NekoConfig.dnsType.value=doh?9:0;NaConfig.INSTANCE.archive.value=archive?1:0;NekoConfig.useOSMDroidMap.value=osm?1:0;
            Build.MANUFACTURER=nothing?"Nothing":"Other";NaConfig.INSTANCE.push.value=push;
            var page=new OpenExteraGeneralActivity();page.updateRows();before(page,"downloadSpeed","disableNumberRounding");before(page,"savePath","relativeLastSeen");before(page,"pushServiceType","relativeLastSeen");
            checkSearch(page,generalLegacy(doh,archive,osm,push,nothing),"general");
            expect(new HashSet<>(page.getRowMapReverse().values()).equals(new HashSet<>(offsets(generalLegacy(doh,archive,osm,push,nothing)).values())),"general has missing/duplicated rows");
            expect(page.rowMap.containsKey("CustomDoH")==doh&&page.rowMap.containsKey("archiveOnPull")==!archive&&page.rowMap.containsKey("glyph")==nothing,"conditional settings visibility changed");
        }
    }
    static void checkChats(){
        for(boolean reaction:new boolean[]{false,true}){
            NaConfig.INSTANCE.incoming.value=reaction?5:0;var page=new OpenExteraChatsActivity();page.updateRows();
            before(page,"menus","stickerSize");before(page,"doubleTapIncoming","stickerSize");before(page,"inlineMathSettings","stickerSize");
            before(page,"rememberAllBackMessages","replies");before(page,"replies","stickerSize");
            checkSearch(page,chatsLegacy(reaction),"chat options");
            expect(new HashSet<>(page.getRowMapReverse().values()).equals(new HashSet<>(offsets(chatsLegacy(reaction)).values())),"chats has missing/duplicated rows");
            page.repliesExpanded=true;page.updateRows();
            expect(page.replyColorsRow==page.repliesGroupRow+1&&page.replyBackgroundRow<page.messagesDividerRow,"expanded reply group detached from Messages");
            var expanded=new ArrayList<>(chatsLegacy(reaction));expanded.addAll(3,Arrays.asList(null,null,null));
            checkSearch(page,expanded,"expanded replies");
            expect(page.rowMap.containsKey("doubleTapReaction")==reaction&&page.rowMap.get("DeleteChatForBothSides").equals(page.rowMap.get("deleteChatForBothSides")),"chat setting aliases or reaction gate changed");
        }
    }

    static final String[] CHILDREN={"replyColors","replyEmoji","replyBackground",
        "unlimitedRecentStickersOption","unlimitedSavedGifsOption","quickSwipeChannels","quickSwipeTopics"};
    static int childGroup(int i){return i<3?1:i<5?2:4;}
    static List<String> chatsLegacy(boolean reaction,int expanded){
        var old=chatsLegacy(reaction);
        if((expanded&1)!=0)old.addAll(old.indexOf("replies")+1,Arrays.asList(null,null,null));
        if((expanded&2)!=0)old.addAll(old.indexOf("unlimited")+1,Arrays.asList(null,null));
        if((expanded&4)!=0)old.addAll(old.indexOf("quickTransition")+1,Arrays.asList(null,null));
        return old;
    }
    static int expansionBits(OpenExteraChatsActivity page){
        return (page.repliesExpanded?1:0)|(page.unlimitedExpanded?2:0)|(page.quickTransitionExpanded?4:0);
    }
    static void verifyChildPositions(OpenExteraChatsActivity page,int mask){
        int[] actual={page.replyColorsRow,page.replyEmojiRow,page.replyBackgroundRow,
            page.unlimitedStickersRow,page.unlimitedGifsRow,page.quickTransitionChannelsRow,page.quickTransitionTopicsRow};
        for(int i=0;i<CHILDREN.length;i++){
            boolean visible=(mask&childGroup(i))!=0;
            expect(page.rowMap.containsKey(CHILDREN[i])==visible,"wrong visibility for nested search route "+CHILDREN[i]);
            if(visible) expect(page.rowMap.get(CHILDREN[i])==actual[i]&&actual[i]>=0,
                "nested route points to wrong setting "+CHILDREN[i]);
        }
        expect(page.rowMap.get("unlimitedRecentStickers").equals(page.rowMap.get("unlimited")),
            "legacy parent alias was reassigned to child");
    }
    static void checkNestedChatDiscovery(){
        for(boolean reaction:new boolean[]{false,true})for(int initial=0;initial<8;initial++)
                for(int target=0;target<CHILDREN.length;target++){
            NaConfig.INSTANCE.incoming.value=reaction?5:0;
            var page=new OpenExteraChatsActivity();
            page.repliesExpanded=(initial&1)!=0;
            page.unlimitedExpanded=(initial&2)!=0;
            page.quickTransitionExpanded=(initial&4)!=0;
            page.updateRows();
            verifyChildPositions(page,initial);
            checkSearch(page,chatsLegacy(reaction,initial),"nested search before navigation");
            String key=CHILDREN[target].toUpperCase(Locale.ROOT);
            if(page.resolveRowKey(key)==null)expect(page.expandGroupFor(key),"child route unavailable: "+key);
            expect(CHILDREN[target].equals(page.resolveRowKey(key)),"child route not case-insensitively resolved");
            int expected=initial|childGroup(target);
            expect(expansionBits(page)==expected,"unrelated group expanded/closed");
            verifyChildPositions(page,expected);
            checkSearch(page,chatsLegacy(reaction,expected),"nested search after navigation");
            expect(expansionBits(page)==expected,"search indexing changed expansion");
            expect(!page.expandGroupFor("unknownNestedSetting"),"unknown key opened a group");
            expect(expansionBits(page)==expected,"unknown key changed group state");
        }
    }
    static void checkOther(){
        for(boolean separate:new boolean[]{false,true}){
            BuiltInFeatures.separate=separate;var page=new OpenExteraOtherActivity();page.updateRows();
            before(page,"exportEtgSettings","crashReports");
            expect(page.rowMap.get("deleteAccount")>page.rowMap.get("resetSettings")+1,"Telegram account deletion is still in the same card as client reset");
            checkSearch(page,otherLegacy(separate),"maintenance");
            expect(new HashSet<>(page.getRowMapReverse().values()).equals(new HashSet<>(offsets(otherLegacy(separate)).values())),"maintenance has missing/duplicated rows");
            expect(page.rowMap.containsKey("ayuMoments")==!separate,"Ayu visibility changed");
        }
    }
    public static void main(String[] args){checkAppearance();checkGeneral();checkChats();checkNestedChatDiscovery();checkOther();}
}
'''
    code = harness.replace('// ADDROWS', add_rows).replace('// SEARCH', search).replace('// LEGACY', legacy)
    for marker, name in (('APPEARANCE','OpenExteraAppearanceActivity'),('GENERAL','OpenExteraGeneralActivity'),
                         ('CHATS','OpenExteraChatsActivity'),('OTHER','OpenExteraOtherActivity')):
        code = code.replace('// '+marker, screen_methods(name))
    path = tmp_path / 'NestedIaProbe.java'
    path.write_text(code, encoding='utf-8')
    subprocess.run(['javac', '-encoding', 'UTF-8', '-d', str(tmp_path), str(path)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), 'NestedIaProbe'], check=True)

def test_nested_menu_section_headers_and_footer_bindings():
    appearance = (SETTINGS / 'OpenExteraAppearanceActivity.java').read_text()
    chats = (SETTINGS / 'OpenExteraChatsActivity.java').read_text()
    general = (SETTINGS / 'OpenExteraGeneralActivity.java').read_text()
    other = (SETTINGS / 'OpenExteraOtherActivity.java').read_text()

    def binds_header(source, field, label):
        assert f'position == {field}' in java_block(source, 'public int getItemViewType(')
        assert f'position == {field}) {{\n                        cell.setText(getString(R.string.{label}));' in source

    binds_header(appearance, 'avatarHeaderRow', 'OEAppearanceAvatarSection')
    assert 'position == stickerSizeHeaderRow' in java_block(chats, 'private boolean isHeader(')
    assert 'R.string.StickersName' in java_block(chats, 'private void bindHeader(')
    assert 'setContentDescription(getString(R.string.ResetStickerSize))' in chats
    assert 'NekoConfig.rememberAllBackMessages.Bool(), true);' in chats
    assert 'if (!legacySearchOrder()) addReplyAppearanceRows();' in chats
    binds_header(other, 'resetHeaderRow', 'OEGeneralResetHeader')
    binds_header(other, 'telegramAccountHeaderRow', 'OEGeneralTelegramAccountHeader')
    assert 'position == resetSettingsDividerRow' in java_block(other, 'public int getItemViewType(')
    assert 'cell.setText(getString(R.string.OEGeneralTelegramAccountInfo))' in other
    assert 'boolean bottom = position == rowCount - 1;' in general

    resources = JAVA.parent / 'res'
    for locale in ('values', 'values-ru-rRU'):
        strings = {}
        for file in ('strings_oe_appearance.xml', 'strings_oe_general.xml'):
            for node in ElementTree.parse(resources / locale / file).findall('string'):
                strings[node.attrib['name']] = node.text
        required = ('OEAppearanceAvatarSection', 'OEGeneralFormattingHeader', 'OEGeneralResetHeader',
                    'OEGeneralTelegramAccountHeader', 'OEGeneralTelegramAccountInfo',
                    'OEGeneralDiagnosticsHeader', 'OEGeneralResetSettings', 'OEGeneralDeleteAccount')
        for key in required:
            assert strings.get(key), f'{locale}: missing {key}'
        assert strings['OEGeneralDiagnosticsHeader'] != 'Google'
        assert 'Telegram' in strings['OEGeneralDeleteAccount']

def test_nested_chat_search_titles_are_specific_and_localized():
    resources = JAVA.parent / 'res'
    keys = ('ReplyColors', 'ReplyEmoji', 'ReplyBackground', 'UnlimitedStickers', 'UnlimitedGifs',
            'QuickTransitionChannels', 'QuickTransitionTopics')
    # SearchAdapter matches each query word inside the localized title, not its breadcrumb.
    query_words = {
        'values': ('background colors', 'reply emoji', 'reply background decoration',
                   'recent favorite sticker', 'saved gifs', 'swipe channels', 'swipe topics'),
        'values-ru-rRU': ('цветной фон ответов', 'эмодзи ответах', 'подложка ответов',
                         'лимиты недавних избранных стикеров', 'сохранённые gif',
                         'свайп каналах', 'свайп темах'),
    }
    helper = (JAVA / 'tw/nekomimi/nekogram/helpers/SettingsHelper.java').read_text()
    for locale, queries in query_words.items():
        path = resources / locale / 'strings_oe_chats.xml'
        values = {node.attrib['name']: node.text for node in ElementTree.parse(path).findall('string')}
        titles = []
        for suffix, query in zip(keys, queries):
            key = 'OEChatsSearch' + suffix
            assert key in values and values[key], f'{locale}: missing {key}'
            assert f'R.string.{key}' in helper
            assert all(word in values[key].lower() for word in query.split()), f'{locale}: vague search title {values[key]}'
            titles.append(values[key])
        assert len(set(titles)) == len(keys)
