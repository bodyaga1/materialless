## 1.8.2
**Added**
- **List animation editor** A live scrollable preview with adjustable speed, travel, scale, spring and motion blur intensity, plus a reset to defaults.

**Changed**
- **Icons** Updated the Solar and Remix packs from open-source artwork. Solar adds icons for Telegram actions including quotes, stories, and translation.
- **Context menus** Standard popup menu actions use tonal segmented surfaces and rounded press feedback when Material 3 Expressive is enabled.
- **Chat and profile transitions** Refined timing, easing and the profile content reveal when opening and returning.

**Fixed**
- **Attachments** Cached media can be sent on devices where Android maps the app cache under `/data/data`.
- **Group calls** Concurrent participant responses are handled without reusing the same request.
- **Media and notifications** Reuse smaller image buffers, avoid duplicate thumbnail jobs, and clean up expired notification deferrals after animations.
- **Composer** Updated the remaining top-space calculation for multiline input and reply controls.
- **Profiles** Guard transitions when the previous chat header has no avatar container.

## 1.8.1
**Added**
- **Motion blur** List content blurs vertically during fast scrolling. The blur follows the scroll speed, fades away when stopped and can be disabled independently (Android 12+).
- **Card appearance** New cards slide in from the edge, scale up and fade in with a soft spring as you scroll chats, settings and other lists. Slow scrolling uses a gentler entrance; fast scrolling makes it stronger and shorter. Disable the effect in appearance settings if desired.
- **Motion blur intensity** Three scroll blur strengths in appearance settings (Android 12+).

**Changed**
- **Polls and to-do lists** The full-screen editor uses Material 3 Expressive sections, cards and an icon confirmation button.
- **Country picker** M3E styling is available during login and in other country selection screens, with visually separated country groups.
- **Settings search** Titles and setting paths can wrap to two lines. Card height adapts to text and font scaling.

**Fixed**
- **Composer** The single-line pill exactly matches the side button diameter, including inline bot mode. Multiline input grows smoothly.
- **Inline bots** Restored the round cancel button surface and its icon tint.
- **Version** 1.8.1 v2 includes all changes from 1.8.0 v6. Returning to a previously released base version automatically continues its revision count.
- **Polls** Avoid dividers overlapping segmented cards and constrain input width in narrow windows.

## 1.8.0
**Added**
- **Motion blur** List content blurs vertically during fast scrolling. The blur follows the scroll speed, fades away when stopped and can be disabled independently (Android 12+).
- **Card appearance** New cards slide in from the edge, scale up and fade in with a soft spring as you scroll chats, settings and other lists. Slow scrolling uses a gentler entrance; fast scrolling makes it stronger and shorter. Disable the effect in appearance settings if desired.
- **Next chat preview** Pull up past the end of a channel or topic to see the next unread conversation's name, avatar and unread count. Release when prompted to open it.
- **Preview setting** The card is on by default. Switch back to the standard hint under Settings → materialless → Chats and messages → Next chat preview.

**Changed**
- **Consistent settings** Material 3 and Material 3 Expressive share typography, colors and row sizing across nested settings, notifications and search. Expandable sections reserve space for their arrow and counter.
- **Settings cards** The Material 3 Expressive layout preview uses actual settings sections and their headings.
- **Media editor** Tools, video timeline, cover controls and caption surfaces follow the selected theme accent.
- **Version** The revision automatically starts at v1 for each new base version. CI releases use the same revision as the app.

**Fixed**
- **Swipe to the next chat** A quick release past the threshold works before the card appears. Short or cancelled swipes, leaving the chat and selecting messages cancel the transition. The next channel is picked within the current account, including folders and the archive.
- **Chat list** Preserve the visible dialog position when the list is reordered while browsing.
- **Navigation** Restore interaction with the standard tabs once their animation completes.
- **Blur** Reuse the gradient mask between frames while its bounds remain unchanged.

## 1.7.9
**Added**
- **materialless settings** Switches to hide via bot attribution and additional features in Material 3 Expressive.
- **Theme accents** Save up to five Monet presets and create new ones with the plus button.
- **Media selection surfaces** Switch between one shared pill and individual button backgrounds.
- **Blur controls** Separate switches for the header and composer.
- **App icons** Browse five icon families. Restored the original materialless launcher and settings tile icon.

**Changed**
- **Settings** Preview Material 3 Expressive cards and manually change their section, order and visibility.
- **Attachments and media** The active category expands to reveal its label. Media editing and sending tools use Material 3 surfaces.
- **Updates** The revision number within each release appears in update settings, About and the changelog heading.
- **Selection** Chat, message and media counters use wider pills with adjusted button spacing.
- **Composer** Matched the single-line field height to its side buttons and kept system navigation visible. The custom composer adapts to landscape.
- **Blur** A light blur behind the header and composer when the shared backdrop is disabled.
- **Dock** Swipe order follows enabled dock pages, including Saved Messages.
- **Settings and profiles** Connected settings cards, a local-name editing tile and an icon for saving channel changes.
- **App icons** Horizontal icon strip and a larger, color-tinted preview.
- **Search, attachments and updates** Refreshed search tabs, media actions and the update prompt.
- **Settings headers** The header uses the same flat background as the General settings page.
- **Chat selection** Selected card corners animate to the maximum radius. The close button and selection counters for chats and media have their own backgrounds.
- **Chat list and archive** Restored individual header button and title pills with no shared plate.
- **Settings** Material 3 Expressive groups settings automatically. Restored the header backgrounds for Plugin Engine, Badges, Fonts, Theme accents, Dock settings and Settings list. Removed the empty pill in Plugins.
- **Profiles** Group and channel editing is available in a tile next to Leave. A pill fades in behind the name as a profile collapses.
- **Settings** The title and search share one pill. Settings are grouped by task, including Account and security and Chats and storage.
- **Updates and About** Cards have tighter gaps. About uses the update status card proportions, with aligned link arrows and a four-tile project grid.
- **Chat list** Removed the remaining backdrop behind the top buttons. Chat headers and the composer use a stronger edge fade when their backdrops are disabled. The composer no longer draws a second input background.
- **Headers and profile** Restored the background in Plugins, About and Changelog. Aligned the Gram button below the profile actions.
- **Panel backgrounds** Hide the header and bottom bar backgrounds independently while keeping their buttons.
- **Update prompt** Release notes use changelog cards with Later, Update and Skip version below.
- **Chat list** Cards align with the edges of the header buttons. Selected cards get a lighter fill and animated rounding. Reorder handles have a clear background.
- **Header and search** The title pill changes width as search opens. The chat-list menu opens from its glass button.
- **Profile and settings** Adjusted the collapsed profile and settings header spacing. Version details appear in compact trailing pills.
- **Channels** Added backgrounds for profile actions and the swipe-to-next hint.
- **Plugins** Other header buttons hide while search is open.

**Fixed**
- **Settings** Fixed a crash when drawing Material 3 Expressive cards with the bitmap decoration.
- **Saved Messages** The dock and its fade move with the neighboring page, leaving the composer unobstructed.
- **Chat list** Restore the scroll position using decorated card bounds and reduce the extra gap below the first card.
- **Chats** A light edge blur fades out behind the header and composer. The dock is hidden in Saved Messages.
- **Profiles** Guard chat row updates after closing profile editing.
- **Sign-in** Refresh system navigation colors on theme changes and allow longer dialog actions.
- **Settings search** Result cards fill the available width.
- **Registration** Aligned the contact sync checkbox and added a background for the test server option.
- **Fonts and plugins** Fixed crashes when opening Fonts and starting a plugin search.
- **Profiles** Reserved more space for collapsed profile actions and separated media selection buttons.
- **Settings** Wider title backgrounds and restored title and spacing in Privacy and history.
- **Channels** Aligned the bottom action with the channel title.
- **Accent editor** Fields and buttons retain enough height for high-density screens and larger type.
- **Archive** The top chat card rounds according to how much of the archive is visible.

## 1.7.8
**Added**
- **New login design** The welcome screen and every sign-in step (phone number, code, password, registration, email, QR) have a new look in Monet colors, in both light and dark themes. Turn it on or off with the “New login design” switch in settings; it applies the next time you open the login screen.

**Changed**
- **Chat cards** Every chat in the list, in folders and in search now sits on its own rounded tile. The first tile has a strongly rounded top, the last one a strongly rounded bottom, and the ones between them have small corners and a thin gap. The separators between chats are gone.
- **Unread counter** The pill of a muted chat is dim, while a chat with sound gets a brighter one in the accent color.
- **Avatars** Avatars without a photo are flat, with no gradient, in the chat list and in search.
- **Recent contacts** The circles under the search field are larger and their names are bold.
- **Welcome screen** A round theme button, wide “Start Messaging” and language buttons, larger title and a new page indicator. The logo and page animations stay as they were.
- **Login screens** Round back and menu buttons, solid rounded fields that highlight in the accent color when focused, separate tiles for the code digits and a “Next” button. The phone number title and description are left-aligned.
- **Number pad** Rounded keys with larger digits and no letters.
- **Next button** The wide button is replaced by an arrow on a square plate with rounded corners. While the keyboard is open, the password field narrows so the button never covers it.
- **Plates** “Didn’t get the code?”, “Sync contacts” and “Forgot password?” now sit on tiles in the theme colors.
- **“⋮” menu** Slides out of the top-right corner of the button and takes its colors from the theme.
- **Navigation bar** The bar at the bottom matches the background of the sign-in and welcome screens.
- **Page indicator** Moved slightly lower on the welcome screen so it no longer touches the text.

**Fixed**
- **Code fields** The digit tiles are no longer cut off at the bottom.
- **Country picker** The “Country” label no longer overlaps the flag and name, and the arrow on the right is centered in the field.

## 1.7.7
**Added**
- **Search on the left** Scrolling the chat list collapses search into the left corner. If a back arrow or menu is already there, search stays on the right. Choose a side under Navigation and settings.
- **Ghost mode** Show a Ghost button when the left corner is free. Tap it to open settings or hold it to toggle the mode.
- **New Year hat** The hat sits level above the final “ss”. Tilt it to the right under Launch and decoration.

**Changed**
- **Saved Messages** Hold the title to smoothly expand the search field. The controls at the bottom now have a background.
- **File transfers** Material indicators show a wave when uploading and downloading files, videos and voice messages.
- **Holiday lights** Lights appear below the header when you select chats or open the recipient picker, including the Share sheet.

**Fixed**
- **Material settings** Removed the extra space above the first row and fixed clipping while scrolling.
- **Premium emoji** Icons and locks stay fully visible at the edges as you scroll. Reordering packs keeps the selected tab.
- **Back gesture** Cancelling a swipe keeps the current screen and the drawer in place. Changing the transition style takes effect without restarting the app and respects disabled animations.
- **Icons and dock** Fixed switching packs, pasting several icons in a row and reordering tabs. The editor fits narrow windows.
- **Side menu** Dragging an account across several rows keeps the other accounts in order.
- **Composer** Selecting text shows the formatting button. Clearing the selection restores the previous tab.
- **Sharing** Channel direct messages keep the selected recipient whether the comment comes first or last. Fixed the message count when sharing with several recipients who charge Stars.

## 1.7.6
**Added**
- **Fonts** Preview Cyrillic and Latin text in Appearance and navigation, or open a local TTF or OTF file up to 16 MB.
- **Settings cards** Choose compact or large cards. Tiles stack in narrow windows when text is large.
- **Surfaces** Choose Classic, Telegram Liquid Glass or Frosted glass for headers, the composer, channel buttons and message menus.
- **Holiday lights** Selecting chats in Expressive shows a string of colored lights. Turn it off under Launch and decoration.

**Changed**
- **Material 3 Expressive** Updated settings headers and profiles for channels, bots, forum topics and your own account. Added scrolling and screen transitions with a Material animations switch.
- **Player and controls** Updated track transitions, progress indicators, sliders, switches and bottom tabs. QR scanner controls are easier to see against a light background.
- **What’s new** Release notes open full screen. Collapse sections individually on the update screen, even while a download is in progress.
- **Profiles** The header stays in place as you scroll. Expanding a photo leaves a single set of buttons. Gifts, the Gram balance, addresses and the Add to contacts button now match the profile.
- **Profiles and groups** Expressive places chat and call buttons below the name, groups available actions into tiles and highlights member roles.
- Chat list: the header now matches the settings and chat headers. A frosted blur plate with rounded bottom corners sits under the title, the search bar and the folder tabs. Search and ⋮ buttons have solid round backgrounds; the title has none.
- Chat list: the search bar and folder tabs are solid pills instead of transparent glass. The cache-size chip stays inside the search bar.
- Chat list: on scroll the plate shrinks to the title row with the buttons. Pinned folder tabs stay under it, and chats pass beneath the plate only while scrolling.

**Fixed**
- **Composer** Text stays clear of the attachment and emoji buttons. Bot menus and reply keyboards work together. Hold the menu button and slide up to select the paperclip.
- **Appearance** Fixed a crash on screens without a blur source, switching between media and voice tabs, and the About header spacing.
- **Music** Artwork, lyrics and the queue stay with the right track when switching accounts.
- **Monet** Colors refresh when you return to the app after changing wallpaper, even if Android skipped the palette change notification.
- **Android contacts** Contact cards stay with the right account after a name change or when switching between accounts with identical names. Contacts open correctly on Android 17.
- **About** Removed the duplicate heading and extra space above the first card.
- Icon changes now wait for Android to confirm them. You can retry a cancelled pin request. Switching back to a built-in icon disables the custom shortcut and keeps the photo until you reset it.
- The Ghost Mode and plugin Safe Mode home screen shortcuts now open materialless.
- Resetting or replacing an icon preserves images used by other icons. Renaming a pack keeps the latest edits. Reopening the editor during a load now shows the icon list.
- Sharing a second icon pack keeps the first archive available. Packs with nested folders of the same name and legacy exteraGram icon names now load correctly.
- Badge refreshes preserve unpublished edits. If the server list changes, a manual refresh lets you retry publishing or load the server copy.
- If badges move while a menu is open, editing or removing a badge no longer affects its neighbor.
- Badges in Saved Messages now match the open conversation. Multiple badges fit beside the name and mute icon, and tapping a scrolling profile badge shows the caption for the visible emoji.

## 1.7.5
**Added**
- Badges appear to the right of the sender's name in group chat messages (up to three, like in the profile and chat header). Private chats show no name above messages, so badges stay in the header there.
- Issuing badges from a chat or profile (owner only): a “Give a badge” item in the message menu and in the profile “⋮” menu. If the user already has badges, you can add another, change the emoji or text, or revoke one or all; every change is signed and published immediately.
- In the Badges screen: auto-update selection (1, 5, 15, 30 minutes, 1, 6, 24 hours or on app start only) and an “Update everyone now” button.
- Tapping a badge next to a name in a message shows its text, like in the profile; with several badges, the one you tap is the one shown.

**Changed**
- Badges: an open chat picks up a newly loaded list right away, in messages and in the header, without leaving the chat.
- Badges: checks bypass the GitHub cache and use ETag, so published changes reach users within one check interval and an empty check costs almost nothing.
- Badges: the check interval is stored in the list itself (15 minutes by default) and applies to every user; the list is always checked when the app starts.

## 1.7.4
**Fixed**
- Update: cards and check-frequency buttons no longer clip when an update appears or a download starts. Content follows its measured height.
- Update: the Check button is hidden during downloads. Progress and cancellation keep working after leaving and reopening the screen.
- Update: bottom actions now have a frosted panel, use the same internal spacing as header buttons and respect the system navigation inset.
- What's new loads the versioned changelog from the matching GitHub release, including changes since the installed version, headings and full notes instead of commit titles.
- Settings: the space above the profile card follows list dimensions and system insets, preventing the header from overlapping the profile on opening.
- Settings: tiles use the actual window width, including split screen.
- Update: the screen no longer claims the installed version is current before a successful check; release lookup errors appear in the status card.
- Update: fixed an exception when formatting notes with multiple Markdown links.
- exteraless, AyuGram and materialless settings now share one materialless section, grouped into appearance, chats, notifications, privacy and history, plugins and general options.
- Expressive settings use smaller avatars, icons and text. Cards and tiles follow their content height, keeping long labels visible in narrow windows.
- Settings search includes appearance, dock, list, notification, animation, sticker and cloud options. Fixed result titles and matching section names.
- About shows materialless, current versions and project links. It uses a standard list when Expressive is disabled.
- In bots, Open takes the attachment slot. Hold it, slide to the paperclip above and release to make attachment the primary action; repeat to restore Open.
- In a channel you can post to, holding attachment reveals the notification-mode toggle.
- The sticker expansion arrow has a round background matching the composer.
- The updater rejects APKs for incompatible architectures and does not start installation after a canceled download.
- Plugin path and owner checks handle Windows correctly. Updated README and test instructions.
- The updater deletes empty and incomplete files instead of opening the installer. It checks both the response size and the release asset size; invalid version numbers no longer interrupt update checks.
- Fixed text contrast on colored cards and buttons in settings, About and the updater. Long build versions have more room in About.
- Links to quick sticker, message animation and in-app notification settings open the matching screens.
- The attachment popup closes when the composer is hidden, and its accessibility menu resets when the chat changes. Leaving a chat cancels a pending sticker fan gesture.
- In-app notifications retain the source account when opening a chat and checking whether it is already visible.
- Canceling a drag in the settings order editor preserves the previous order and restores list scrolling.
- The update screen respects system font size and places long build details below their labels.
- The feed ignores responses from canceled backfill rounds and preserves destination ambiguity when a request contains messages from different channels.
- The input panel blur switch now disables and restores blur.
- The dock keeps updating its selected tab after rebuilding and excludes hidden accounts. In-app notifications also respect hidden accounts, including actions on an older banner.
- Notifications distinguish topics in the same group: the topic title follows its setting, and opening or marking a message as read preserves its topic.
- Sending a sticker without its set preserves the original cached filename and file; TGS compression writes to a separate file.
- Invalid emoji link ranges no longer throw an exception while parsing a message.
- Resetting text animations stops older frame loops. The tilt sensor clears its registration on release and can register again.
- The two double-tap preview rows no longer control each other's animations, and their animations stop when the screen closes.
- Clearing saved AyuGram history affects only the selected account. Shared attachments are preserved, while unused files and thumbnails are removed from the saved attachments folder.
- Saved dialogs restore after enabling the feature and signing in, and can retry after a temporary database failure. An older result cannot apply to a different owner of the account slot.
- Temporary deletion, read and selection-reset permissions are isolated by account and reset when the owner changes. Manual reads, read-after-send and delayed offline updates retain the source account.
- Fixed the history loading boundary when only one sent message remains in the list.
- Deleted-message and edit-history screens retain the source account and remove their subscriptions after an account switch. Loads completed after closing the screen, changing the owner or starting a newer request cannot replace its contents.
- Merging saved history into a chat stops if the account slot changes owners before the database query or result delivery.
- Dismissing the media-loading dialog, leaving the screen or signing out cancels forwarding. An older load cannot send messages for a different account owner.
- Ghost story viewing is scoped to the account and viewer: closing one viewer preserves another viewer's session. Failed opens release their session, and a stale prompt cannot open stories after the owner changes.
- Copying a sticker set retains the source account in its input dialogs and completion event. An owner change cancels stale actions and response handling.
- Local profile colors and emoji status are saved for the source account. Closed color screens and screens belonging to a previous owner cannot apply changes; clearing a status no longer restores its legacy value during settings migration.
- AyuGram history import adds missing reactions to existing messages without duplicating them on repeated imports. Database copying runs off the UI thread; cancellation and errors remove temporary files, and stale dialogs cannot start an import after the owner changes.
- Stopped AI requests and responses arriving after the sheet closes no longer update the UI or history. `cancelAll()` also cancels queued requests and callbacks waiting for UI delivery; late streaming chunks are discarded.
- Deleting an inactive AI preset keeps the current service selected. Changing settings cancels the previous connection test. Custom roles that share a name with a built-in role keep their instructions and icons.
- The AI editor uses the style selected on the Translate tab for translations.
- Translator settings let you follow the app language again or pin a specific language. Favorites no longer displace the Default option.
- Photo and story translations respect the app language and region. Voice messages use the open transcript. The selected-text dialog offers a retry after a network error.
- Late replies no longer replace a newer translation in the translation sheet, bookmarks or AyuGram history. Switching providers preserves the auto-translation preference.
- The LLM translator takes the key and endpoint from the same preset. Removed message text, chat context and authentication data from translator diagnostic logs.
- Sticker backups keep sets with matching titles. Import waits for the archive and skips sets you already have. You can cancel an import or export, and a failed archive request no longer leaves the progress window open.
- The app reads sticker backups up to 3 MiB in the background. Closing the screen or signing out stops the operation.
- Fixed a crash when displaying the last row of a settings list.
- Translations in different chats no longer interfere when messages have the same ID. Canceling a translation clears pending requests, and failed polls can be translated again.
- Instant View keeps translations on the right page and refreshes them when you change languages or providers. Retry works on short articles, and progress now reaches the final block.
- Switching translation languages quickly now keeps the last choice. Canceling a translated summary stops its request and ignores late replies.
- Translations preserve links with styled text, multiline spoilers and code blocks in the middle of a message. Invalid quote lengths and malformed emoji IDs no longer interrupt formatting.
- Plugin documents open from the account that received the message. Folder previews keep their own account and use distinct IDs for sample tabs.
- Fixed repeated Markdown links, username taps and out-of-range model download progress in the exteraGram plugin interface.
- Opening and reordering folders works with All Chats hidden or temporarily visible. A refresh keeps the selected folder, and edits are saved to the original account.
- AI settings and the model picker now share catalog updates. Closing the picker or changing presets prevents a late selection from overwriting the active model.

## 1.7.3
**Changed**
- Settings: the header buttons are now on separate solid circles like in the chat header, not on transparent glass: “back”/QR, search and “⋮” each have their own circle, and the icons have the same colour as in the chat
- Settings: the gaps of the buttons on the left, on the right and below (down to the bottom of the plate) are now equal, as in the chat header
- Settings: the plate under the header is now on frosted glass like in the chat, with a denser fill: the profile card under it is blurred more and shows through less
- Settings: the search field in the header opens on a solid plate of the same colour as the button circles

**Fixed**
- Settings: the header plate no longer overlaps the profile card even when the list has not been scrolled: the card starts right below the plate

## 1.7.2
**Added**
- Text animation in the chat input field (a port of the “Text Animation” plugin): letters appear from a blur with a slight slide from above, the cursor moves smoothly, letters scatter when deleted (dust, sparks, snowflakes, sakura petals, the letters themselves or falling letters), and when you send, particles fly to the send button. Enabled by default.
- materialless settings now have a text animation section: a main switch, letter appearance speed, blur, slide from above, smooth cursor, scattering on delete and its style, particle burst on send, and haptic feedback.


## 1.7.1
**Fixed**
- Fixed a crash when opening the “Update” screen.
- The plate in Settings no longer overlaps the profile card: the card starts right below it.
- Settings: the “Settings” label always sits in the top bar between the buttons, the big heading is gone and the interface moved up. A blurred plate like the chat header’s sits under the bar.


## 1.7.0
**Added**
- Settings: the “Settings” label now always sits in the top bar between the buttons, the big heading is gone and the whole interface moved up. A blurred plate like the chat header’s now sits under the bar.
- The “Updates” row is now always shown (Expressive style). When a new release is out it is highlighted and shows the version.
- New “Update” screen with the same bar and plate: a compact status card, client version, API version, build number, a “Check” button (checks right away) and “Download and install” with progress.
- Auto-check frequency: off, 1, 6, 12 hours or once a day.
- Settings tiles are now square (1:1): materialless, exteraless, ayugram and “Plugins”. Tiles of disabled clients are hidden.


## 1.6.9
**Changed**
- Chat header search: the search field and the back arrow in it are now on solid plates of the same colour as the header buttons, not transparent glass
- Chat header search: the back circle now stands exactly where the normal back button is (it used to be shifted to the screen edge), and the search plate starts after it with the same gap
- Pinned message bar: the pinned text now sits on a solid plate of the same colour as the header buttons, from the left edge of the back circle to the right edge of the chat title plate, as tall as the circles; the pinned line and text are inside it
- Pinned message bar: the plate with the text slides in from top to bottom when it appears and slides back up when it hides (for example, when search opens)
- The pinned message button slides out from under the “⋮” button from top to bottom and slides back the same way
- Chat header search: the word “Search” and the cursor are no longer pressed against the left edge of the plate; the text now has padding inside it
- Header paperclip removed: when the input field has text, the “⋮” button no longer turns into a paperclip and always stays “⋮”
- Pinned message bar: the pin button now stands on its own round plate under “⋮”, and the text plate runs from the back circle to the right edge of the chat title plate; in comments, where there is no pin button, the plate runs the whole length from the back circle to the end of the search button
- Pinned messages screen (“N pinned messages”): the title plate now stretches to the right edge (there are no buttons on the right to leave room for), and “Unpin all messages” sits on one long plate

**Fixed**
- Pinned message button no longer jumps to the left after closing the search; it stays under the “⋮” button
- The “⋮” button no longer shifts to the right edge after closing the search
- When the search closes, the “⋮” button and its plate no longer slide away and come back: the plate stays in place and fades in smoothly, and the right edge of the title plate no longer jumps at the end of the animation
- When the search closes, the two buttons on the right no longer flash in the default glass style for a moment and no longer slide away: the default menu plate is not drawn, and the circles under the buttons fade in smoothly as the search closes
- Comments: the search button and the button next to it work again (touches on them were being dropped)
- The back arrow no longer jumps at the end of a transition into or out of a section: during the transition it is now drawn exactly where the real arrow stands
- Pinned message bar: the line and text no longer start outside the plate (the plate used to start after the back circle)

## 1.6.8
**Changed**
- Reply panel: the “Replying to…” texts now start on the left edge of the input pill and end on its right edge (they used to start under the circles); the message preview picture stands on the same left edge, and the texts sit to the right of it
- Reply panel: the reply circle and the cross are now separated from the circles below them (“Ai”, “expand”, paperclip, microphone) by the same gap as “Ai” and the paperclip, so they no longer touch or overlap, both with a single line and with a tall field
- Input plate: with the “Ai” and “expand” circles shown, the margin from the plate's top edge to them is now equal to the side margins (it used to get smaller at the top when the field grew)
- Scroll-down arrow, “@” and reactions: the size is now taken from the real width of the input panel (it was calculated from the screen width minus 7dp margins and came out about 4% smaller than the microphone circle)

**Fixed**
- Reply panel: the message preview picture no longer covers the beginning of the “Replying to…” texts

## 1.6.7
**Changed**
- Input field: the avatar now has the same margin to the left edge and to the bottom edge of the field; the emoji button and the text moved a little to the right to keep the gap after the avatar
- Scroll-down arrow and “@”: now the same size as the paperclip circle (they were 90% of it)
- Reply panel: the reply icon on the left and the close cross are back on round plates, the same size and colour as the other circles of the input panel; the margin from the plate to them is equal on the left, on the right and on top. The “Replying to…” texts moved to fit
- Paid-message “$” icon: the margin to the right edge of the field is now the same as the sticker button's margin to the left edge, and the text no longer goes under it

**Fixed**
- Reply panel with a tall field: the reply and close buttons no longer overlap the “Ai” and “expand” circles, and the text you reply to is no longer hidden under the field; the panel makes room above the field

## 1.6.6
**Changed**
- Voice-to-text field (paused): the extra send plane in the field's top-right corner, next to the text, is gone; the field no longer reserves room for it, and sending stays on the bottom bar button
- Plates now take the header's colour: the circles under the paperclip, trash, “Ai”, “expand”, the scroll-down arrow and “@”, the voice-to-text field with its gear, language, “Enhance” and ↶ pills, and the input pill all use the same fill as the header buttons
- Scroll-down arrow and “@”: one even solid circle at 90% of the microphone circle (it was a smaller glass ring over a second circle, so it looked small and doubled); it now stands right above the real top of the input plate, so it no longer sits on it or gets cut by it when the field grows
- Voice message preview: the timer strip now fills the whole pill, with fully rounded ends, instead of a thinner band inside a taller plate

**Fixed**
- The input plate's top edge now glides to its new height when the field grows or shrinks instead of jumping step by step
- The “Ai” and “expand” circles are no longer cut off at the top while the field is growing

## 1.6.5
**Changed**
- Scroll-down arrow and “@” buttons: now 75% of the microphone circle, solid (no transparency), and centred exactly above the microphone button
- Input field: the “Ai” and “expand” buttons now sit on dark circles the same size as the paperclip and microphone buttons; “Ai” is in the paperclip column and “expand” in the microphone column, level with the top of the field, with the same margin to the plate edges as the bottom buttons
- When these two buttons are shown, the field is at least as tall as two circles so they never overlap the paperclip and microphone
- Paid-message “$” icon: now on the same level as the emoji button
- Voice-to-text field (paused / listening): the field, the gear, the language and “Enhance” pills and the ↶ button are now solid dark plates in the input plate colour; the field has the same side margins as the bottom buttons and the height of the input pill, the gear sits in the paperclip column, the row above the field is 75% of the bottom circles and the send circle sits inside the field with an even margin
- Update banner: tapping it now opens a full “Update” page (version card, “What’s new” grouped from the GitHub changelog, “About the client”, a Download button at the bottom)
- Update checks: you can now choose how often to check automatically (1, 3, 6, 12 or 24 hours) in the update sheet
- Input plate: the extra paperclip above the arrow/@ buttons is gone, and the arrow and @ now sit above the plate instead of overlapping it
- The emoji button now has the same margin to the left and to the bottom edge of the field, at any field height
- Voice message preview: the bin is on a round plate like the other buttons, the send button stays in the bottom bar level with the bin, and the timer slider fills the dark input fieldmargin
  
## 1.6.4
**Changed**
- Reply panel: the round plate behind the reply icon on the left and the close-reply cross is removed; the icons stay in place, in the paperclip and camera columns
- Translate bar: the round plate behind the settings icon is removed; the icon stays in the “⋮” button column

## 1.6.3
**Changed**
- Reply panel: the reply icon on the left is now a 46dp circle in the input plate colour, with the icon in the paperclip icon colour; it sits in the same column as the paperclip
- Reply panel: the “Replying to…” texts and the preview are shifted to the right so they no longer overlap the circle
- Close-reply cross: its plate and icon colour now come from the input plate, and the button sits in the same column as the microphone and camera
- Scroll-down arrow and “@” buttons: the same size as the input panel circles, the plate is in the colour of the bottom circles, and they are aligned to the microphone column
- If the input plate style is turned off, all these buttons look as before
  
## 1.6.2 
**Added**
- Main settings screen in the Material 3 Expressive style: a profile card with a cookie-shaped avatar and “Accounts” and “Edit profile” buttons, an “Update available” banner, materialless and “Plugins” tiles, and an “About” card. Turned on with the “Material 3 Expressive” switch in materialless settings

**Changed**
- The rest of the settings in the Expressive style: every item is its own card with a cookie-shaped icon, a bold title and a subtitle of up to two lines; groups are labeled with accent headings
- Thin gaps between settings cards instead of large spacing

**Fixed**
- The “Material 3 Expressive” switch applies as soon as you return to the Settings tab, without restarting the app

## 1.5.9
**Fixed**
- Over-the-air (OTA) updates: the app took the first release in the GitHub response, which is not always the newest, so a fresh version was not found and “up to date” was shown; now the newest release is chosen

## 1.5.6
**Fixed**
- Header plate: strong blur instead of near-plain transparency, like the input panel plate (uses the frosted blur source)
- The native Telegram input “island” under the custom input panel plate is no longer drawn
- Header plate: the blur no longer depends on the input panel blur switch
- Input panel plate: real blur (frosted source, same as the header) instead of plain transparency

## 1.5.5
**Added**
- Chat header plate: one solid blurred plate for the whole header, from the top edge to the bottom of the pinned message panel, with rounded bottom corners. The blur is the same as on the glass header buttons, the color comes from the theme like the input panel plate. Turned on with the “Chat header plate” switch in settings, reopen the chat to apply

**Changed**
- While the header plate is on, the separate header “pills” (back, title, menu) and the pinned panel pill are not drawn, the common plate replaces them; the top fade of the message list under it is turned off
- Header plate: the bottom corners are rounded the same way as on the input panel plate (the radius of the button circle)

**Fixed**
- Header plate: instead of plain transparency with the messages showing through, it now has a real blur, the same as the input panel plate

## 1.5.4
**Changed**
- Added blur for your input panel and switcher for this.
- New icon in the GTA VI style.

## 1.5.3
**Changed**
- Channels: the bell no longer hangs above the panel all the time. Long-press the paperclip and it fades in above it; release your finger on the bell to switch the notification mode, and the bell fades away
- “Without author” and “Forward” buttons: now opaque and placed on a common plate, colors come from the (monet) theme

## 1.5.2
**Changed**
- Launch splash: the spinning logo is the same size as the icon on the system splash screen, so the swap between them is not visible

**Fixed**
- Launch splash: the background no longer flashes when the static logo is replaced by the spinning one
- Launch splash: no paper plane is left showing after the reveal ends

## 1.5.1
**Changed**
- Round video recording: the camera switch, flash and pause buttons are beige in the theme color (they used to look white) and adapt to light and dark themes
- Round video recording: flash and camera switch no longer sit on a shared plate, only the round buttons remain
- Round video recording: the timer has a dark plate, like “Cancel”; both plates are as tall as the send button and centered with it
- Round video recording: while the record button is held it stays a regular button instead of a big pulsing circle; the timer has its own plate and “Slide to cancel” gets a plate fitted to the text instead of a long shared one
- Round video recording: pause and “once” stand in a column right above the send button, with the same diameter and center; the timer plate's contents are evenly padded

**Fixed**
- Recorded round video preview: the trash can sits on the plate circle in place of the paperclip
- Recorded round video preview: the scrub strip fits the input plate in width and height
- Recorded round video preview: the camera button sits in the same place as the pause button, above the input plate

## 1.5.0
**Changed**
- Round video recording buttons (camera switch, flash, pause, zoom), their plates and the icons on them now take their colors entirely from the theme: they adapt to light and dark themes instead of keeping one fixed set of colors
- Recorded round video preview: a trash can replaces the paperclip on its circle, and the right button is raised so it no longer sits on the input plate
- Channels: the bell is moved out above the plate and sits on its own round plate

**Fixed**
- Changelog: every version newer than the installed one is shown, not only 1.4.6; versions are compared numerically, and if there is no entry for the current one the window opens on the closest older one

## 1.4.6
**Fixed**
- Plugins: the “required app version” check compared against the client version (1.4.x), so plugins with `__app_version__` / `__min_version__` such as `>=11.12.0` or `>=12.5.1` got a “requires app” error and could not be enabled. It now compares against exteraGram 12.9.2, the API the client is based on

## 1.4.5
**Fixed**
- Over-the-air updates: Actions build releases (a pre-release tagged ci-…) are now found on any update channel, the “Release” channel used to skip them
- Update check: when no release is found, the reason is shown (private repository, no GitHub Release, the release has no APK or ZIP file, every release is marked pre-release) instead of “you have the latest version”

## 1.4.4
**Added**
- Badges for channels and groups: the owner issues them in the “Badges” section by @username or by the channel ID (with a minus, the -100… format works too); the badge shows in the profile, the chat header and the chat list

**Changed**
- Input plate: the gap between the last message and the panel now matches the gap between messages

## 1.4.3
**Fixed**
- Input plate: the bottom edge of the message list is raised, the last messages no longer slide under the plate
- Input plate: while it is enabled, the system navigation bar is hidden in chats (swipe from the edge to show it)

**Changed**
- The materialless screen: groups are labelled “Dock”, “Settings”, “Notifications”, “Messages” and “Stickers”
- “Unlimited favorite stickers” and “Unlinked stickers” moved to the “Stickers” group
- New “Clients” block: “ayugram settings” and “exteraless settings” switches, both on by default

## 1.4.2
**Fixed**
- Changelog: the plate has borders at the top and bottom, the text slides under them when scrolling and no longer reaches the very edge of the plate
- Over-the-air update: if a release contains a ZIP archive with an APK, it is downloaded, the APK is extracted from it automatically and the install starts

**Changed**
- The “exteraless settings” and “ayugram settings” icons in the settings list now match materialless: a dark cookie on a light tile with a light glyph
- The exteraless and Ayugram section headers inside settings: new icons, a light circle with a dark cookie and a light glyph

## 1.4.1
**Changed**
- The exteraless and Ayugram section headers inside settings: light icons (a dark cookie on a beige background, like the light materialless icon)
- Changelog: the plate has borders at the top and bottom, the text slides under them when scrolling

## 1.4.0
**Fixed**
- Input bar plate: when replying or editing, the top of the plate now sits right above the reply panel instead of leaving a large empty gap
- Input bar plate: after closing the reply the plate top returns to its place immediately, without leaving the screen

**Changed**
- Changelog: the text sits on a dark rounded plate
- The “exteraless settings” and “ayugram settings” icons are light: a light cookie on a dark tile

## 1.3.9
**Fixed**
- Input bar plate: the paperclip, the input field and the right button are finally no longer clipped at the top (the native input row height, 44dp, was cutting them)

## 1.3.8
**Fixed**
- Input bar plate: the top corners now follow the paperclip and right button circles, the gap to the buttons is equal on every side, and the plate is lower and covers fewer messages
- Input bar plate: the input field, the paperclip and the right button are no longer clipped at the top (the panel container’s padding was cutting them)

## 1.3.7
**Fixed**
- The changelog is now shown on the first launch after an update: the app waits until the main screen is open and tries again if the window could not be shown
- The input bar plate is raised higher: the paperclip, the input field and the right button are no longer clipped at the top

## 1.3.6
**Fixed**
- Input bar plate while editing a message: the check button now has the same size and shape as the emoji circle and sits on the same line
- Input bar plate: the check icon is dark, like the right button in the normal mode
- Input bar plate: the check button is no longer clipped at the edges

## 1.3.5
**New**
- “materialless light” is now the default icon and sits second in the list, right after “Custom icon”
- All icons except the New Year one are recolored in the “materialless light” palette: the light versions come right after the main ones, the old ones stay available below
- “Changelog” is now a regular item of the “Settings list”: drag it around like any other button

**Fixed**
- A link copied by long-pressing an item in materialless settings now opens that setting instead of saying it doesn’t exist
- The changelog is now shown after an update even when the app was restored without the splash screen

## 1.3.4
**New**
- Over-the-air (OTA) updates: the app checks GitHub releases (bodyaga1/materialless) on its own, shows the changelog, downloads the APK and starts the installation
- The “materialless light” icon now comes right after “Custom icon” and the main icon

**Fixed**
- Source links and request headers point to the materialless repository

## 1.3.3
**New**
- “Message animations” in materialless settings (formerly the Message Motion plugin): effect and speed for incoming and own messages, a wave when a chat opens, an effect while scrolling and a preview
- “Quick stickers” in materialless settings (formerly the QuickStickers plugin): hold the sticker button to open a fan of favorite and recent stickers
- “Settings list”: a switch for the “Changelog” button

**Fixed**
- Input plate: the right button is the same size as the paperclip and mirrors its position
- Input plate: buttons are no longer clipped
- Input plate: the right button is opaque with a dark icon, the paperclip and emoji use the theme color
- Input plate: the paperclip, text field and right button share one height and one line

## 1.3.2
**New**
- “Changelog” button at the very top of settings, separate from the other sections
- The changelog can be paged back to older versions with the “‹ Newer” / “Older ›” buttons or by swiping
- Items on the main settings screen are grouped in blocks of 3. The second account joins the first block with two items
- “Settings list”: second account, “Changelog” and sections of 3 items, including “Junk” items when they are not hidden
- Icon picker: “Reset” on the left with a dark background, “Keep this one” on the right

**Fixed**
- The plus on “Custom icon” is centered
- “Custom icon” no longer disappears when another icon is chosen. The photo is removed only with “Reset”
- If a custom icon photo is already chosen, the app no longer asks to pick it again

## 1.0.0
**New**
- Changelog shown after the app is updated: a centered window over a blurred background
- “Separate Ayugram settings” switch in materialless settings: Ayumoments move to their own “Ayugram settings” tab under exteraless settings, with the same header as the other sections
- Launch animation: the cookie and plane fade out, the background dissolves outward from the center. Speed is chosen in materialless settings
- The materialless, exteraless and ayugram icons in the settings list are larger
- Custom home screen icon: the “+” button comes first in the icon picker
- exteraless settings can be moved out of the main settings with a switch in “Features”
