## 1.9.5-beta.2

**Navigation and settings**
- Reorganized the Materialless settings menu. The setup wizard is near the top, with clearer categories and descriptions for appearance, chats, notifications, transfer and maintenance.
- Dock settings are easier to find. Advanced animation, surface, launch and decoration options are collapsible; search expands the correct section and highlights the target setting.
- The default compact menu uses meaningful categories instead of arbitrary groups of three. Custom order, hidden items and saved appearance preferences are preserved.
- Fixed repeated opening of settings search results by creating fresh screens, including translation settings. The reorder editor measures rows for wrapped text, larger font sizes and RTL while preserving uniform drag slots.

**Native Floating Dock Studio**
- Replaced the bundled Python editor with a native Java studio. Settings, launcher button editing and opening `.fdock` files all use the same studio and native live preview.
- Added ten new appearance presets with distinct frames, indicators, surfaces and typography. Personal button order, labels, search placement and action settings remain intact.
- Preserved custom profiles and styles, history, recent colors and the existing `.fdock` format. Unconfirmed previews do not write live settings.
- Fixed lost buttons when importing partial presets, inconsistent search placement, clipped labels, oversized icons and inaccurate 40–47 dp previews. Corrected menu and press motion settings, lifecycle refresh and stale actions.

**Appearance and accessibility**
- Closed.26: Neighboring account buttons slide aside at full size while the account menu opens and closes in sync. Fixed unexpected profile collapse during late updates, action-row layout and long name clipping. The accent editor fits ordinary screens without scrolling and renders actual message text again. Forward options no longer clip native switches. Channel, username and bio menus use connected M3E morphing rows.
- Closed.26: Gift details collapse together with the bottom sheet, retain the collapse state while swiping, and use one fixed Done button and a handle. The visibility row matches the sender row; fixed gift loading and display when opening other users’ gift tabs.
- Closed.26: Round-video recording/playback and file transfers now use the native flat Material 3 Expressive indicator from Material Components 1.14.0: stable thickness, rounded endpoints, track gaps and smooth real progress without a wave. Unknown-length transfers retain a moving arc; pause keeps the same thickness. The separate iOS recorder, classic UI and players are preserved.
- Closed.26: The Materialless attachment control remains visible during external-activity returns and composer restoration. Round-video zoom controls disappear as soon as sending starts, including during the outgoing message animation. The closing profile dropdown stays opaque and follows the display’s physical bottom-corner radii. The selected forum in the rail retains the geometry of neighboring cards and changes only its fill. Telegram Original restores Telegram’s native Liquid Glass toolbar, pinned messages, translation, and mini-players; the iOS header switch changes layout without changing the selected material, including Liquid Glass. Seals emerge from behind the avatar in sequence and recede behind it when collapsed, preserving orbit physics, music pulses and NFT gifts.
- Closed.26: Forum navigation now preserves a decorated visible-row anchor throughout the animation and restores the list without a second vertical offset. The main and topic headers hand off without overlapping readable text; chat labels fade in place, compact unread badges cover less of the portrait, and canceled swipes restore the forum while clearing the pressed row. Long forum titles use an ellipsis. Updated both README languages with explicit orbit authorship, upstream credits and the stable/development feature overview.
- Closed.25: Original Telegram header mode restores the native chat bar, pinned messages, translation and compact voice/music player surfaces. Scrolling the forward preview no longer moves its surrounding menu; small screens retain independent menu scrolling. Profile card geometry is retained during the list rebind on app resume.
- Closed.25 M3E: unified retargetable spring tokens; connected header, dock, profile and confirmation controls; grouped settings hierarchy and consistent chat panel spacing/state. Original Telegram mode, theme settings and iOS round video recording are preserved.
- Closed.24: Fixed header switching: disabling the iOS layout keeps the selected Materialless header and its connected panels (pinned message, translation and voice mini-player) on opaque themed surfaces. Original Telegram headers and independent blur, backdrop and composer preferences are preserved.
- Improved legibility of primary and secondary text on generated light/dark palettes, tinted settings cards and destructive sheet actions, preserving colors that already meet contrast requirements.
- Prevented repeated callbacks when rapidly pressing dismissing action sheets. Text and cards adapt better to narrow displays and larger font sizes.

**Media and mini player**
- Closed.25: Fixed iOS-style round video controls by using the real camera buttons, hiding the previous composer during recording, and preventing delayed transition restarts and expensive UI-thread frame readbacks. The shape selector keeps its right edge anchored and moves the left controls without fading them out. Pause and resume use a sequential transition with no overlapping composer controls or abrupt button resizing.
- Closed.25: Player design retained; interrupted presses and drags reset safely, and actions are bound to the displayed current track to avoid controlling media that has already changed.
- Closed.24: Reworked the optional Telegram iOS-style recorder using the supplied open Zentiba prototype: live circle/heart/hexagon/squircle spring morphs, expanding drag-to-select shape picker, lower contour progress, curved zoom, real-camera genie opening/reverse cancel, controls collapsing into the bin on pause, native trimming and a spring flight to the chat bubble. Shapes are local to the recorder preview; Telegram's protocol, classic and M3 Expressive recorders are unchanged.
- Closed.23: added a separate optional Telegram iOS-inspired round-video recorder style: circular camera, floating 40 dp controls, a white progress arc, short pinch retains zoom and a long pinch resets to 1×. Muting the paused preview does not remove outgoing audio. Native trimming, resumed recording, the send-to-message transition and long video messages remain supported; existing classic and M3 Expressive interfaces are unchanged.
- The mini player adapts secondary controls to available width while preserving the title and essential controls; wider windows restore user-selected artwork and actions.
- Fixed round-video preview polling after an error and stale events from a replaced player.
- Improved local LRC parsing: global timing offsets apply irrespective of tag order, including BOM and zero-time word synchronization.
- Media picker results are bound to their originating chat, account and topic. Stale callbacks no longer open another screen or change selection; unused temporary copies are cleaned up. Restored the rich-editor picker route.

**Plugins**
- Removed three redundant bundled Python plugins whose functions already have native implementations. Third-party plugin SDK, existing installed plugins and backups remain supported.
- Fixed merging distinct journal events, copying or expanding the wrong row after refresh, delayed settings highlights, and duplicate or late journal exports.

**Updates and stability**
- Fixed inconsistent automatic update intervals and switching Beta/Stable while downloading: obsolete downloads are canceled and the selected channel is checked again.
- Full version labels are readable; duplicate download requests terminate correctly, malformed asset URLs and unavailable optional changelogs are handled separately, and metadata requests have a bounded timeout.
- APK integrity and signing checks are preserved. Android build code 1393. Public Beta 1.9.5-beta.2; Stable 1.9.4 is unchanged.

## 1.9.5-beta.1

**New design**
- Redesigned ordinary and collectible Telegram gift details: the large preview collapses on scroll, while the overflow menu stays accessible. Stars conversion uses a bottom sheet with explicit confirmation.
- Active-install statistics have a new hero card, daily and weekly figures, header refresh and expandable privacy details. Consent and deletion are retained.
- The changelog hero uses themed colors and a morphing check-mark background without a divider; the remaining sections are unchanged.
- Redesigned font chooser with a live specimen, system/library/custom fonts and weight selection. Theme accents use a real local message preview and active icon-pack assets.
- The compact voice player features an M3E elapsed-only wave, seeking and smooth settling on pause. Music players are unchanged.
- Optional integrated round-video recording panel, hold and locked states, smooth icon transitions and M3E progress. The switch in Chats and messages → New video message recorder is off by default; native gestures, zoom, flash and paused preview are retained.
- Morphing lock backing on the access-restriction screen; dock settings now open in native app lists.

**Profiles and seals**
- Avatar appearance settings, including avatar-derived colors, are consolidated in Profile Studio. Settings and profile previews share native background and Premium emoji, and the palette applies to cards and actions.
- For side-positioned avatars, seals orbit around the upper profile card without obscuring the name. Fixed the action grid in user, group and channel profiles.
- Improved signed catalog and showcase refresh; New Year trees appear in the admin menu. Collection refresh moved to the header.
- Added a choice to hide wearable collectible seals from names while preserving ownership, showcase and orbit. Public synchronization requires a separate Worker and D1 upgrade; the action is unavailable until supported.

**Fixes**
- Removed lingering blur when dismissing the bottom chat preview.
- Fixed displaced scroll-down and neighboring controls after leaving fullscreen video.
- Redesigned edit-history and add-subscriber headers; repaired the overlapping call action in chat headers.
- Fixed scrolling chat appearance in both directions; settings card collapse now follows profile behavior.
- Android build code 1392. Stable 1.9.4 is unchanged.

## 1.9.5

- Redesigned forwarding options as a bottom-attached M3E sheet with a drag handle, dynamic title and recipient, and a rounded live message preview using the current chat wallpaper. Sender and caption visibility use switches (caption only when selected messages have captions); changing the recipient preserves the exact selection. Equal-width morphing “Do not forward” and “Apply” buttons sit at the bottom. Existing confirmation, message selection, scroll and back behavior remain; disabling redesigns restores the classic view.

**Closed Beta audit fixes**

- Temporarily disabled unsafe cross-account forwarding. The client no longer guesses the relayed message from matching text/timestamps or deletes intermediate messages. Regular forwarding within an account remains available; ambiguous destinations are rejected before sending.
- Forwarding previews no longer confuse matching message IDs from different chats. Corrected sender visibility and topic selection; notification and scheduling parameters are tied to the selected destination.
- Fixed profile editing with partial network failures, missing initial data and view recreation. Only fields that were not confirmed by the server are retried. The accounts menu falls back to a scrollable sheet when space is limited.
- Hiding a channel in the local feed now affects the selected category; undo preserves that scope. The global badge no longer depends on the open category. Settling the viewport no longer marks the entire loaded timeline as read.
- Fixed recovery from failed voice history lookups; both music players preserve send parameters. A failed audio merge keeps the original recording segments. CameraX safely cancels an initial preview that fails to start before recording. Cloud transcription limits audio size and concurrent requests and streams audio instead of buffering the entire Base64 payload.
- Isolated plugin mode no longer starts plugins if mandatory protection is unavailable. Strengthened AI, translation, external artwork search and token privacy; external artwork requires separate opt-in. AI history is enabled per account and service; old unscoped history is not sent. Ghost and Ayu storage exceptions are account- and peer-type-specific; ambiguous legacy permissions and exceptions may need to be configured again.
- The updater validates archive/APK sizes, available disk space and package signing before opening the Android installer. Crash reports survive until the user completes an explicit action. Fixed stuck notification-image loading and multi-account observation, cloud sync date formatting and stale README information.
- Opted-in active install statistics retry failures and refresh during long foreground sessions. Revoking a seal checks its verified owner and cannot remove a seal transferred to another person.
- Added regression checks before release builds and separated build and publication permissions. This is a closed test branch; public update channels are unchanged.

- All shared M3E confirmation and action menus now morph their buttons on touch and hold, including cancel, confirm, destructive and selectable actions and the inner corners of grouped rows. Existing sizes, colors, accessibility and action ordering remain unchanged.

- As the Accounts menu expands, adjacent camera and edit controls smoothly move apart, scaling down on narrow screens instead of overlapping the menu. Closing reverses the movement. The Accounts button keeps its avatar palette across profile editing, and the editor no longer automatically focuses a field and scrolls the list on entry; initial data binding avoids extra animations.

- Four experimental collectibles (End Crystal, Totem of Undying, Golden Apple and Skippy) are temporarily unavailable in the catalogue, profiles, orbit, showcase and issuance until their models are refined. Existing signed records and serials are preserved.

**Current closed Beta**

- The Settings Accounts button expands directly into a single accent-colored menu. Tap to open or hold and drag to select a row with gentle haptic feedback; releasing outside cancels, and logout still opens the native confirmation flow.

- Pinned NFT gifts use the same glass renderer, sizes, elastic physics and music pulse as exteraGram seals. Gifts and seals share a single collision orbit; original animated NFT artwork and gift opening are preserved. The chosen classic seal appearance remains available.

- The music mini-player now joins pinned messages, translation and other adjacent chat top panels into one gapless outline, preserving album colors, controls and its standalone style.

- Both seal orbits and the avatar respond more strongly to real materialless player audio: bass, transients, tempo, playback speed and volume. Collision radii follow the pulse; pause, silence and reduced motion stop the effect.

- Profile seals now contract into the moving avatar along the NFT gift collapse path, shrinking and fading only near it; reverse scrolling brings them back out continuously.

- Removed profile and settings action flicker: one continuous shape animation replaces overlapping ripple and scale effects, and palette refreshes preserve the current press phase.
- exteraGram orbit retains its glass appearance, path, beat pulse and local frame lighting. A seal follows the finger throughout the card; throws use the native materialless spring and elastic contacts, transfer momentum to neighboring seals, rebound from the playfield edges and return to reserved slots without overlaps.
- Added shape-morph feedback on both quick taps and held presses for Edit, Accounts, Photo, the profile player, Gram and the collapsed seal showcase. Shapes return smoothly without changing click or long-press actions.
- The Settings account card now collapses the portrait toward the camera cutout and moves the name and subtitle into the fixed header, matching the profile. The camera and edit shortcuts use the profile action surface while Accounts keeps its accent.
- Fixed the login keypad: digits and backspace target the active phone editor, retain formatting and cursor position, and empty-number backspace returns to the country code.
- Refined lighting, colors and materials on the four new seals, enlarged model previews and added themed particles. Collection and detail rotation use 48 views, gesture rendering no longer switches resolution partway through and return motion is softer. Hidden previews pause; issuance permissions and serials are unchanged.
- The chat-top voice mini-player, translation and pinned rows now follow the effective header style, including centered headers and Saved Messages. Restored the avatar, circular progress, rounded surfaces and consistent row geometry; the independent music player is preserved.
- Added a separate Telegram · original choice under Interface → Headers → Header style. It restores native header and top-panel routing while preserving card, composer and recorder redesigns and the saved preferences of the other styles.
- Preserved the original Settings account card layout. Accounts, camera and edit buttons now draw colors directly from the avatar photo, independently of the native Premium cover.
- Claude Orange turns smoothly over 4.8 seconds and no longer jumps between vertical angles in the orbit. Native 3D detail supports unrestricted rotation on both axes with softened inertia and return motion.
- Re-rendered the four new seals from their supplied 3D models: 320px transparent detail frames, smooth 24 FPS loops, and 48 sharp manual yaw views without ghosted silhouette blending. The crystal and rune ring hover above the fixed base, the Totem gently rocks, Skippy retains facial expression, and the apple keeps its vivid golden glint. Existing seals and serials are unchanged.
- The exteraGram seal orbit reserves each collectible’s moving slot while dragged, returns it smoothly without repeatedly searching for a new position, and follows an even-distance centered path around the avatar and name. Seal dimensions, beat response, local frame lighting, and the classic orbit are preserved.
- Overflow motion now follows the reference more closely: the backing expands first, rows cascade into it, and on closing the content disappears before the surface retracts. Removed mid-transition translucency.
- Fixed header style routing. Chat-list action capsules remain available while selecting chats or disabling the independent common backdrop. Pinned messages follow the actual chat header instead of falling back to Liquid Glass. Chosen surface materials and blur preferences remain intact.
- The Settings account card now follows the profile’s collapse behavior: three stable positions (full, actions only, hidden), matching thresholds and smooth gesture settling. The avatar frame uses the same scaled stroke, shape and collapse fade while retaining Studio preferences.
- Overflow menus use exteraGram’s spring expansion from the button, staggered row entrance and smooth reverse collapse, retaining materialless colors, materials and gestures.
- When switching voice messages, the wave and slider move smoothly from their last displayed position to the actual position of the new or resumed note. Offline lookup uses available local history; secret chats never use remote search.
- Added four numbered collectibles: End Crystal, Totem of Undying, Golden Apple and Skippy (Cyberpunk 2077). They use the supplied 3D models, seamless motion loops and rotation in the detail card. The new types support showcase, orbit and signed catalogue issuance; shared presentation settings require the updated Worker.
- The profile story grid has a dedicated viewport below Posts, Archived posts and album tabs; the visible tab and mini-player boundary is respected while scrolling, switching tabs and animating.
- Redesigned interface settings into Headers, Surfaces and composer, and Chat list. Blur toggles are merged into a scope selection; composer backdrop and blur are edited together with a live preview. Surface materials use three visual choices, while send/voice/video button shapes morph in the preview. Chat cards now have one editor with three spacing and corner presets, four backdrops, and real DialogCell previews. Draft changes are only applied on confirmation.
- Fixed independent header backdrop and blur options, header-only versus full chat-stack blur, bottom panel backdrop and composer blur. The transparent mode no longer forcibly disables the backdrop.
- Header actions are permanently grouped while materialless redesigns are enabled; the redundant switch is removed. Separate media selection actions remain independently configurable.
- A shape button is available in both camera implementations and both recording layouts: circle, heart, rounded hexagon and squircle. Shapes morph without restarting the camera; non-circular previews show progress below the mask, including placeholder masking. Selection stays local; layer 237 sends ordinary round video messages without shape metadata.
- The exteraGram orbit now uses Materialless seal sizes and flight paths while retaining elastic glass bubbles in front of the avatar. Bubbles and portrait respond to music rhythm. The bubbles push against each other even while pulsing, dragging and flinging; each bubble illuminates only the nearby contour segment, preserving the original color elsewhere.
- Fixed tapping the story pill in expanded profiles: the transparent header passes story touches through, and ordinary taps are no longer limited to 100 ms. Long presses and swipes remain separate gestures.
- The voice player now has five controls in one row: previous/next voice notes across the available history of the same chat or topic (including previously unloaded messages), ±5 seconds, and a large play/pause button. Paired side controls use M3E corners and morphing; paused playback stays paused when switching.
- The bottom chat preview expands on one animation clock: real header actions and composer appear progressively as the card grows, and status/navigation insets reach their full-screen geometry before the transition commits. Removed the final message-list jump and secondary inset animation. Controls are enabled only when the transition finishes.
- All visible messages now participate in the bottom-to-top opening wave, removing the 12-message limit without increasing its duration.
- Admin and per-user management lists display each collectible seal’s actual name, serial, date and original thumbnail, including the New Year seal. Scrolling no longer drags the sheet itself; bulk seal and ordinary badge revocation are separate destructive actions. Confirmation, signed catalog and collectible protections are preserved.
- Paging between gifts with and without a message now updates the card height on every horizontal animation step, rather than only on redraw. The incoming card’s displayed position is retained until its new layout is measured; any remaining difference eases out. Done stays fixed and retouches or list updates do not rebind a gift mid-swipe. The sheet’s top inset matches its sides (14 dp).
- The chat preview follows the finger: drag its upper area or action panel upwards to expand and downwards to dismiss. An incomplete gesture settles back without interrupting message scrolling.
- In other users’ profiles, late-loaded music and call controls appear smoothly; the hero card height and list anchor update together.
- Dismissing a chat preview by tapping outside no longer interrupts its closing animation; it completes just like the back gesture.
- The active voice-message speed is readable on its light surface and uses a contrasting check mark. The selection and menu corner radii match. Hold the speed button and drag between choices, receiving haptic feedback when the selection changes. Ordinary taps and the speed slider are preserved.
- The changelog opens a complete release overview with all categories immediately visible. Scroll the version strip freely rather than paging by a single revision; technical build history is available separately without exact duplicates.
- Seal collection → Seal animation lets you choose the existing materialless orbit or the exteraGram-style animation for seals around the avatar. The exteraGram mode uses glass objects, elastic holding, flinging and collisions; the original materialless orbit remains the default.
- Voice messages and round videos in profiles use the same compact 48 dp playback bar as chats. Story tiles have a dedicated viewport with a 12 dp gap below the tab pill, keeping the grid separate from the header when scrolling, switching tabs or zooming.

**exteraless base update**
- Updated from exteraless 13.3.1 to 13.4.6 (Telegram API layer 237). All materialless changes and the native Dock Studio were retained when merging the closed-beta branches.
- Unified Feed supports local channels, Telegram News and automatic selection. Camera zoom, photo/video saving, sending gallery videos as round videos and automatic scrolling after sending have been updated.
- Added spoilers without blur; updated plugin settings and the Solar/Remix icon packs. Improved memory use, startup, SQLite, video, audio, camera, cache and the plugin engine.
- Fixed WebView, swipe-back stripes on Mali, folder deletion crashes, deleted-message avatars, formatted text copying and sending files from the app cache.

**New exteraGram features**
- Interactive keyboard dismissal while scrolling. Choose off, ordinary or interactive mode; older Android versions use ordinary dismissal.
- Predictive Back for stories, topics, attachments and bottom sheets; restored the right-edge system gesture in the voice recording area.
- Independently resize emoji, sticker and GIF grids with a two-finger pinch without changing ordinary gestures.
- Import Google Fonts, select variable-font axes and configure fallback fonts; imported files are not applied without confirmation.
- Local round-video shapes: heart, hexagon and squircle. The shape does not change the outgoing video and remains local on layer 237.
- Live Updates on supported Android 16+ devices for transfers, calls and live location.
- Optional inline currency, time and unit conversions; exchange rates are requested only after tapping.
- WebSocket proxy with separate connection modes, TLS validation and the priority of existing proxy types preserved.

**Voice messages and round videos**
- In the bottom player, speed sits next to the avatar and playback actions occupy the lower row. The play/pause and ±5-second buttons smoothly morph when pressed.
- The speed menu expands from its own button and collapses back into it, with a Material 3 Expressive slider. Swipe down to dismiss the player.
- ±5-second seeking works while paused without resuming playback; the wave transitions smoothly to the new position. Fixed the partial mini-player press highlight.
- The optional round-video recorder keeps its controls, zoom and flash at the bottom. Fixed gesture interception that could prevent its buttons from responding.
- Fixed playback surface switching and premature preview removal that could produce black round videos. Fixed obsolete player events and repeated preview polling after an error.

**Interface and animation fixes**
- Fixed accent and font headers and the previous screen showing through; save accents with a check mark in the header.
- The compact new-login warning sits below chat folders and uses the header palette.
- Fixed composer and emoji icons, the overly strong speaker highlight in group calls, and abrupt local-name sheet movement with the keyboard.
- Improved the avatar-frame transition into stories, round-video cancellation, link opening, gift exchange and seal dialogs; fixed clipped prices and swipe-to-dismiss gift cards.
- Fixed the initial response to the two-finger blur gesture and improved accessibility of the message timestamp control.

**Integration and reliability**
- Restored the original avatar and seal sizes. Side avatars change only the orbit trajectory; the centered orbit retains its original physics. Seals can be dragged across the entire profile card, including the Gram area.
- Player artwork is processed off the UI thread; stable settings search IDs and native Dock Studio routes are preserved.
- The closed build retains signing continuity and opt-in active-install statistics. The public update channel is untouched.

**New design**
- Redesigned ordinary and collectible Telegram gift details: the large preview collapses on scroll, while the overflow menu stays accessible. Stars conversion uses a bottom sheet with explicit confirmation.
- Active-install statistics have a new hero card, daily and weekly figures, header refresh and expandable privacy details. Consent and deletion are retained.
- The changelog hero retains its themed, morphing check-mark background. Each version opens a complete cumulative document; technical revisions are available separately in the build archive, and version chips scroll freely.
- Redesigned font chooser with a live specimen, system/library/custom fonts and weight selection. Theme accents use a real local message preview and active icon-pack assets.
- The compact voice player features an M3E elapsed-only wave, seeking and smooth settling on pause. Music players are unchanged.
- Optional integrated round-video recording panel, hold and locked states, smooth icon transitions and M3E progress. The switch in Chats and messages → New video message recorder is off by default; native gestures, zoom, flash and paused preview are retained.
- Morphing lock backing on the access-restriction screen; dock settings now open in native app lists.

**Profiles and seals**
- Avatar appearance settings, including avatar-derived colors, are consolidated in Profile Studio. Settings and profile previews share native background and Premium emoji, and the palette applies to cards and actions.
- For side-positioned avatars, seals orbit around the upper profile card without obscuring the name. Fixed the action grid in user, group and channel profiles.
- Improved signed catalog and showcase refresh; New Year trees appear in the admin menu. Collection refresh moved to the header.
- Added a choice to hide wearable collectible seals from names while preserving ownership, showcase and orbit. Public synchronization requires a separate Worker and D1 upgrade; the action is unavailable until supported.

**Fixes**
- Removed lingering blur when dismissing the bottom chat preview.
- Fixed displaced scroll-down and neighboring controls after leaving fullscreen video.
- Redesigned edit-history and add-subscriber headers; repaired the overlapping call action in chat headers.
- Fixed scrolling chat appearance in both directions; settings card collapse now follows profile behavior.

**Navigation and settings**
- Reorganized the Materialless settings menu. The setup wizard is near the top, with clearer categories and descriptions for appearance, chats, notifications, transfer and maintenance.
- Dock settings are easier to find. Advanced animation, surface, launch and decoration options are collapsible; search expands the correct section and highlights the target setting.
- The default compact menu uses meaningful categories instead of arbitrary groups of three. Custom order, hidden items and saved appearance preferences are preserved.
- Fixed repeated opening of settings search results by creating fresh screens, including translation settings. The reorder editor measures rows for wrapped text, larger font sizes and RTL while preserving uniform drag slots.

**Native Floating Dock Studio**
- Replaced the bundled Python editor with a native Java studio. Settings, launcher button editing and opening `.fdock` files all use the same studio and native live preview.
- Added ten new appearance presets with distinct frames, indicators, surfaces and typography. Personal button order, labels, search placement and action settings remain intact.
- Preserved custom profiles and styles, history, recent colors and the existing `.fdock` format. Unconfirmed previews do not write live settings.
- Fixed lost buttons when importing partial presets, inconsistent search placement, clipped labels, oversized icons and inaccurate 40–47 dp previews. Corrected menu and press motion settings, lifecycle refresh and stale actions.

**Appearance and accessibility**
- Improved legibility of primary and secondary text on generated light/dark palettes, tinted settings cards and destructive sheet actions, preserving colors that already meet contrast requirements.
- Prevented repeated callbacks when rapidly pressing dismissing action sheets. Text and cards adapt better to narrow displays and larger font sizes.

**Media and mini player**
- The mini player adapts secondary controls to available width while preserving the title and essential controls; wider windows restore user-selected artwork and actions.
- Fixed round-video preview polling after an error and stale events from a replaced player.
- Improved local LRC parsing: global timing offsets apply irrespective of tag order, including BOM and zero-time word synchronization.
- Media picker results are bound to their originating chat, account and topic. Stale callbacks no longer open another screen or change selection; unused temporary copies are cleaned up. Restored the rich-editor picker route.

**Plugins**
- Removed three redundant bundled Python plugins whose functions already have native implementations. Third-party plugin SDK, existing installed plugins and backups remain supported.
- Fixed merging distinct journal events, copying or expanding the wrong row after refresh, delayed settings highlights, and duplicate or late journal exports.

**Updates and stability**
- Fixed inconsistent automatic update intervals and switching Beta/Stable while downloading: obsolete downloads are canceled and the selected channel is checked again.
- Full version labels are readable; duplicate download requests terminate correctly, malformed asset URLs and unavailable optional changelogs are handled separately, and metadata requests have a bounded timeout.

## 1.9.3-beta.3

**First launch and settings**
- The new Bloom welcome offers direct sign-in or optional setup. Material Studio previews your chat list and settings with layout, color, font and motion choices before you decide whether to save.
- Clean installations start with Material 3 Expressive, chat cards, compact settings and standard navigation. Existing saved appearance choices are not overwritten.
- Settings and appearance options are grouped by task, with existing actions and search routes preserved. Linked settings are highlighted above their own card, and recycled switches no longer inherit another setting's animation.

**Chats and everyday use**
- Pin up to 15 hashtags in chat settings. They appear first in composer suggestions and stay local to the account.
- Cross-chat replies preserve existing drafts, including their account and topic. Selecting multiple group participants keeps your search query.
- The feed no longer treats a temporary request failure as the end of its history. Empty automatic loads are limited and a manual retry is available.
- Online status follows the displayed account, confirmed taps stay bound to the original row, and Local Premium decorations respect the active owner and current consent.

**Plugins and backups**
- Plugin minimum app-version requirements use the upstream Telegram/exteraGram base (13.3.1), not the materialless release label. Eligible higher requirements still need approval for that specific plugin file; SDK, permission and safe-mode checks remain active.
- Improved recovery after unsuccessful plugin replacement, metadata and localization loading, and permission handling.
- Cloud backups validate allowed settings and saved parts before publication. Failed restore writes have recovery handling and incomplete recovery is reported. The chat-list background preset is included in backups.

**Interface and stability**
- Preserved the option to hide the Local Premium star and name emoji, Local Premium decorations in chats and the recipient picker, and the redesigned sign-in screens from Stable 1.9.2 v2. These changes were already restored in Beta 3.
- Improved login recovery badge handling, story reply plate positioning and solid share-picker surfaces. The latter no longer registers an unused blur drawable.
- Proxy checks stop when the proxy is disabled or the app goes to the background. Quick toggles respect the app lock.
- Fixed selected audio/video resource handling, secret-chat buffer cleanup, file-descriptor path lookup, call drawing and unnecessary progress redraws.

**Updates**
- This cumulative build combines 1.9.2-beta.3, the fixes from the earlier 1.9.3 Betas and the new setup wizard. It supersedes 1.9.3-beta.1 and 1.9.3-beta.2, which were built before the changes from Stable 1.9.2 v2 were included.
- Before publishing a Beta, the build pipeline verifies that its branch includes the latest Stable revision and relevant prior Beta commits, and matches the current Beta branch. The two erroneous builds are no longer offered as updates.
- Stable updates remain discoverable even after many Beta releases, without deleting release history.
- Android build code is now 1348. Beta remains separate from Stable.

## 1.9.2-beta.1
- Updated account recovery sheets, themed actions and shaped icons.
- Smoothed settings switches and made the forwarding copy button opaque.
- Separated story reply controls and improved small profile avatar quality.
- Fixed settings link recognition and card outline highlighting.

## 1.9.2
- Aligned the sign-in header buttons with the edges used in proxy settings.
- Restyled the phone-number confirmation, call permission, and official-app prompts in Material 3 Expressive with system fonts.
- The phone country picker uses theme colors and keeps the search field in place. Header buttons have individual surfaces.
- Restyled the new sign-in warning with a rounded card and distinct confirmation and denial buttons.

**v2 updates**
- Phone confirmation actions have equal widths, and the change-number prompt shows the current number on its own surface.
- Local Premium emoji are visible in chats and recipient pickers. A new setting hides the name star and emoji while preserving Premium features and badges.
- Profile avatars with stories have two rings, with the level badge overlaid. Closing a story smoothly restores the cookie shape.
- Updated the story reply field to match materialless and restored exteraless switch geometry and motion.

**Beta stabilization (local changes)**
**Chats and interface**
- Pulling to the next unread chat no longer activates while newer messages in the current chat remain to be loaded.
- Touching with a second finger cancels the quick sticker gesture. Double-tapping your own channel posts now follows the outgoing-message setting.
- In the bottom-navigation account menu opened by long-pressing Profile, labels respect the system font size; account names and selected state are exposed through accessibility metadata.

**Plugins**
- Plugins that require a newer app version can be tried after separate confirmation for that specific file. SDK checks, permissions and safe mode remain in effect.
- Elyx metadata and localization files in Python are read as simple assignments without executing their code. Resetting plugin settings removes saved keys instead of replacing their values with null.

**Stability**
- The shared Local Premium appearance cache no longer returns expired data. A late response cannot restore invalidated appearance.
- Removed the unnecessary drawing loop for an empty progress bar. Call background buffers are reused, and the reveal animation stops when the call view detaches.
- Fixed handling of empty and status audio buffers during video processing. Audio codecs and related resources are released even if an error occurs.
- Fixed double release of a buffer while processing local secret-chat data and file-path lookup by file descriptor.

**Updates**
- Switching between Stable and Beta during an update check retries the active check for the selected channel.
- Stable GitHub release notes now cover changes since the last published stable release, in both Russian and English.

## 1.9.1
- Updates are split into Stable and Beta channels: update settings now include a “Get beta updates” switch.
- Beta builds are published as pre-releases, show a Beta badge in the changelog, and are excluded from the stable channel while the switch is off.
- The Select Range button no longer falls back to Reply and shows a hint when a range cannot be selected yet.

## 1.9.0
- Added a first-launch screen for choosing the client's appearance and settings.
- Plugins from another client can be imported in a disabled state and enabled manually after review.
- After signing in, settings can be restored from your Telegram cloud backup.
- Fixed the layout of the Beta badge beside the version number in the changelog.
- Fixed the Select Range action in message selection: it no longer turns into Reply when only one message is selected.
- An explanatory hint appears when the action is unavailable, rather than performing a different action.
- Stable and beta releases are now published separately.
- Redesigned the account switcher in the bottom navigation, aligning avatars, icons and labels.
- The active account has an accent ring and highlighted row. The menu anchors to the Profile button, and Add Account fits on one line.
- Added an opaque themed background to the chat mini-player so messages no longer show through it.
- The mini-player now applies appearance settings for shape, cover, colors, compact mode, artist visibility and buttons.
- Fixed the download speed boost slider in Network and downloads: Fast and Ultra can now be selected by tap or drag and are saved.
- Moved the AI button into its own slot in the media edit panel so it no longer overlaps the Edit and Replace buttons.
- Aligned the edit panel with the composer pill and collapse button labels to icons on narrow screens. The AI button returns to the composer after leaving edit mode.
- Aligned call headers, participant microphones and audio device icons.
- Moved the broadcast action into its own row below the video sources.
- Refined participant picker cards and headers and animated the waiting wave.
- Calls, encryption details, reactions and the message field now follow the app theme.
- Aligned controls and emoji, rounded the participant list and fixed the broadcast button layout.
- Updated the call link sheet and both sizes of the participant picker.
- Added rounded backgrounds to profile details and personal channels.
- Redesigned call screens, participant cards and broadcast source selection with larger controls.
- Reduced the label size for single actions below chats.
- Fixed clipping of the Material 3 wave in Downloads.

## 1.8.9
- Main tabs use a spring slide with a fade for the outgoing screen.
- The Settings profile card shows the profile background color, emoji pattern, and Premium status.
- materialless settings links open without an exteraless channel preview.
- The wavy Material 3 Expressive transfer indicator follows the button edge.
- Profile gifts grow when pressed and use translucent backgrounds.
- Long-press profile rows to reorder them. The order is saved per profile.

**v2 updates**
- The dock hides immediately when opening Saved Messages. Tabs slide and fade with smooth easing.
- Chat selection buttons align with the chat card edges. The Add Contact and Block panel has equal side spacing and a centered divider.
- The gift screen has a redesigned back button and Stars balance pill.
- Settings use short https://materialless/materialless links. Copying a link adds the @oppochatt channel for its preview. Previously shared links still open.
- Added support for Local Premium reactions in regular private chats between linked accounts.

**v3 updates**
- The gallery send button aligns with the caption field and moves with it.
- Interface taps have light haptic feedback and respect Android haptic preferences.
- Sections appear with a short, vertical transition. Saved Messages opens above the dock like a regular chat.
- Interface fonts have a weight slider with a live preview and a saved value per family.
- Profile rows for users, groups and channels use their standard order.

**v4 updates**
- Settings use colorful shaped icon backgrounds. Materialless tiles press inward and highlight along their outlines.
- The group creation screen has a redesigned header, search field, contact cards, and Next button.
- List animation sliders are larger and can also be adjusted with minus and plus buttons.
- Screen transitions have four presets, playback preview, duration, and travel controls.
- Fixed a crash when opening Screen transitions.
- Local Premium has its own settings page. Enabling it connects profile appearance sharing and premium reactions in private materialless chats.
- Badge administration is restricted to the catalogue owner.

**v5 updates**
- Chat, Saved Messages, and chat-selection header controls share consistent edges. The chat-list title moves smoothly when the downloads button appears.
- Chat selection keeps the list anchored. Pinned messages leave room for the empty menu slot on the right.
- Selected files and photos can be downloaded from the chat. The wavy progress indicator fits inside the download row.
- Profile action cards are back, and story outlines follow the shape of the avatar.
- Call screens and broadcast selection use colors from the active theme and slowly rotating background shapes.
- Materialless settings search opens full-screen. The in-chat badge picker loads animated emoji and pack tabs.

## 1.8.8
- Profile icons use more varied shapes and colors, and the add-contact icon keeps its proportions.
- Links render in the Links tab, and shared media sections have a title background again.
- Settings links scroll to the requested row and highlight it after navigation.
- Edited and deleted message icons follow the active icon pack.
- Built-in Floating Dock adds gradient contrast, floating button merge animation, and drag selection in long-press menus.

**v2 changes**
- Integrated the complete Floating Dock Studio with all settings pages, an interactive preview, styles, history, and configuration sharing.
- Redesigned the restricted access screen and added more expressive profile icon shapes.
- The profile menu uses the active icon pack for the saved deletions and edits entries.
- The profile title keeps its background while scrolling media tabs. Links and first-open common group loading have been improved.
- Pinned messages use a single background in chat previews.
- The gift recipient picker now has backgrounds behind its title and header buttons.

**v3 changes**
- materialless settings cards use tinted surfaces and the shaped icon backgrounds from profiles.
- Profile actions and grouped rows use a flat background, with more Material 3 Expressive icon shapes.
- Removed About from the Accounts menu.

**v4 changes**
- Premium emoji packs appear in the reaction picker tabs again. Restyled the emoji, GIF, stickers, and settings bar.
- The gallery send button stays within its bounds. The overflow button gains a background when the gallery is fully expanded.
- Main tabs and screens open with a slight spring. Media transfer progress follows the button edge.

**v5 changes**
- Screen and main tab transitions slow down more smoothly and settle with a subtle spring.
- Added a Navigation spring switch under Appearance and navigation.

## 1.8.7
- Added materialless decorative gift collections, with unlimited free copies and support for using a public Telegram gift as artwork.
- Gifts can be worn next to your name in your profile and chat header or given to another user by Telegram ID.
- The shop has points and numbered limited editions.

**v3 improvements**
- Decorations use the original gift's model, backdrop, and pattern. Collections, badges, and transfers are visible in materialless.
- Limited decorations cost materialless points. The client owner can grant points and issue limited decorations through the bot.

**v4 improvements**
- After choosing a recipient in the normal gift menu, you can open the free materialless gift catalog.
- Visual gifts appear in profile collections and private chats in materialless. Gift cards play animated artwork and an on-screen confetti effect.

## 1.8.6
- Add Contact, Block, and Close share a pill in the chat and its preview. The business bot controls also share a single background.
- Centered the country, registration, and common groups details. The auto-delete timer is aligned with the avatar.
- The Badges screen follows the active theme and displays its title in the top pill.
- Contacts gained quick-action tiles and an alphabetical index showing how many contacts each letter contains.

**Changes in v2**
- Pinned gifts orbit the centered profile avatar. Drag or throw them to push other gifts around.
- Aligned the level badge with the avatar edge. The Message and Call buttons have rounded outer corners and tighter inner corners.
- Profiles show available stories from current data and keep cached posts visible during refresh.
- Removed the extra alphabet strip from Contacts. Settings cards use a wider range of theme colors.
- The composer hint and typed text align with the center of the sticker button.

**Changes in v3**
- Search moved to the Settings header and About to the Accounts menu. Settings supports centered avatars and more icon background shapes.
- Profiles gained an avatar outline and a configurable shortcut. The primary action buttons are round again.

**Changes in v4**
- AyuGram can share your Local Premium profile color, background emoji, and badge with other materialless users.
- Bot profiles group invitation actions and put the owner’s Edit tile next to Stop. The invitation and chat pickers use the materialless header.
- Storage tabs use the chat folder style. The media picker has a back-button pill and a single background behind the caption and send controls.

**Changes in v5**
- Centered the album title and styled the gallery menu and caption composer. Restyled the move-caption button in the media preview.
- Added the Local Premium sharing switch to Additional settings.
- Both password actions stay visible in the bottom corners as the keyboard opens. App icon swipes transition more smoothly.
- Increased the label size for single actions at the bottom of chats.

**Changes in v6**
- Chats scroll under the header in the group and channel picker. Grouped action buttons have tighter spacing and line up with the edge.
- Deleted messages use the materialless header. The reply hint for channel messages fits in its pill.
- Updated the Premium hint background, dismiss icons, contact action spacing, and translation label alignment.

## 1.8.5
**Search and folders**
- The chat list and search screen use the same search field height. Spacing between the header, search field and folders is consistent.
- The folder strip lines up with chat cards. Search categories match folder tabs, and Clear has its own pill.

**Profiles and chats**
- Fixed the shape of profile avatars with an active story. A separate ring with a gap marks the story.
- Set Profile Photo uses a pinned-message-style pill. The bot keyboard button stays on the right while typing.

**Changes in v2**
- Connection states use the chat list title pill. The last-seen status is centered in collapsed user profiles.
- Reduced the gap between the latest message and the materialless composer.
- The reaction row matches the message menu width. It shows up to five reactions and an arrow to open the full picker.
- The bot command menu and slash-command suggestions use a solid background and align with the outer buttons of the materialless composer.

**Changes in v3**
- The header, search pill, folders, and first chat use consistent spacing with the search pill expanded or collapsed. The search pill has one fully rounded surface.
- The main profile card recalculates its height when music or a balance arrives after opening.
- In channel direct messages, the edit confirmation button lines up with the composer. The paperclip opens the media editor when the message allows it.
- The quick reaction row uses the Telegram or active icon pack chevron and has balanced padding with no tail. Narrow menus show up to four reactions.
- The new badge sheet combines the emoji grid, preview, and optional caption with an Apply button.

**Changes in v4**
- Settings screens with a single back button use the same symmetrical title pill. Content scrolls under the header and the fading backdrop respects the header blur setting.
- Button menus expand from the button edge and hide their source while open.
- The font screen drops the shared backing surface and fixes Choose font and Apply to the bottom edge.
- Badge issuance has a new sheet with a larger preview, the recipient name and a separate caption field. Existing badge actions also open in a sheet.
- App icon previews follow the drag and settle into place. The thumbnail strip scrolls to the selected icon.

**Changes in v5**
- Added an optional profile layout with a centered avatar and the name below it.
- Global search matches the chat picker. The chat list stays in place when you long-press a chat.
- The composer hint and typed text use the app’s selected font.
- Redesigned the badge management screen.

**Changes in v6**
- The centered profile has a larger avatar with more space above it. The name and status sit lower, and the action buttons are closer to the status.

## 1.8.4
**Appearance**
- Pop-up menus expand from the button you tap. Actions share a rounded surface with thin, darker dividers.
- “Group header buttons” in Appearance and navigation puts adjacent actions on one pill.

**Fixed**
- Edit and Replace have equal widths and shorter surfaces when editing a sent photo or video.
- The chat stays blurred until the profile finishes opening.
- Swiping right in the icon carousel selects the previous icon. The back gesture still works outside the carousel and thumbnail strip.
- The area behind the top buttons stays clear when you scroll past the profile card.
- The About and Changelog headers use the same title pill width as Update. Their full-width backgrounds were removed.

**Builds**
- Pull requests run interface and updater regression tests, and changes to XML resources trigger a build.
- Rerunning publication resumes an unfinished draft or skips a build that has already been published.

## 1.8.3
**Added**
- **Build history** Select v1, v2 and subsequent revisions in the changelog and updates to see each build's changes.
- **Back gestures** The profile folds upward in proportion to internal swipe-back and system predictive back. Cancelling restores it.

**Changed**
- **Pinned messages** The pinned text and right-hand action share one pill.
- **Chat folders** Individual buttons, with an accent-colored selected folder, checkmark and counter.
- **Storage and chat picker** Headers use shared M3E sizing, spacing and surfaces.
- **Save actions** Header save controls use the checkmark with an accessible label.
- **Profiles** Smoother slide down from the top and reverse closing with temporary background blur. A separate switch in appearance settings.
- **List motion** Chat cards start animating while still beneath the floating dock.
- **Channel management** Varied pastel icon backgrounds for members, requests, administrators, blocked users and settings. Removed row dividers.
- **Popup menus** The shared glass backdrop fades away as a header menu opens.
- **Message editor** Updated history controls, formatting, attachment and send surfaces in Material 3 Expressive.
- **Gallery** The top bar uses the shared Material 3 Expressive button and title surfaces.
- **Voice and video messages** The mini player in chats and the dialog list uses a pill with separate playback controls and an inset progress track.
- **Chat picker folders** Updated the tab surface and selected folder indicator.

**Fixed**
- **Build** Fixed registration of the generated revision history directory in the Android source set.
- **Menus** Removed remaining common backings in message, media, gift and mixed popup menus. Quick actions use separate buttons.
- **Profile headers** Removed the flickering full-width surface during scrolling.
- **Channel management** Icons follow the profile detail style. Removed redundant channel settings when the Edit tile is available.
- **Settings headers** Removed the common opaque backing in the settings list, dock, font and list motion editors. Content scrolls beneath individual header controls.
- **Chat selection** Aligned the outer controls and counter, and removed the extra top inset inside the first card.
- **Popup menus** Removed residual backing layers from segmented menus, including separators and nested pages.
- **Chat search** Removed the common backing behind separate search controls and aligned the filter button.
- **Translation** The text and language menu surfaces match the chat header.
- **Message animations** Message content and parent-rendered backgrounds redraw together during and after animations.

## 1.8.2
**Added**
- **Interface fonts** Preview and use Inter, Rubik, Golos Text, Manrope, Montserrat, Nunito, Open Sans, Raleway, Exo 2, Comfortaa, and JetBrains Mono offline.
- **List animation editor** A live scrollable preview with adjustable speed, travel, scale, spring and motion blur intensity, plus a reset to defaults.

**Changed**
- **Header menus** Three-dot menus open from the corner with a smooth scale and fade, then collapse back when dismissed.
- **App icon** The preview is now a carousel with adjacent icons. Swipe or tap the sides to select the previous or next option, including a custom icon.
- **Icons** Updated the Solar and Remix packs from open-source artwork. Solar adds icons for Telegram actions including quotes, stories, and translation.
- **Context menus** Standard popup menu actions use tonal segmented surfaces and rounded press feedback when Material 3 Expressive is enabled.
- **Chat and profile transitions** Refined timing, easing and the profile content reveal when opening and returning.

**Fixed**
- **Chats with topics** Chat cards, avatars, and long unread counts fit inside the sidebar.
- **Menus** Opening and closing are anchored to the actual button position, including left-aligned and upward-opening menus.
- **Nested menus** Removed continuous backing surfaces and dividers from segmented pages while preserving custom content backgrounds.
- **Responsive layout** Long menu labels wrap to two lines, rows adapt to their labels and subtitles, and the landscape icon preview and selector sit side by side.
- **Scrolling** Reduced motion and blur overhead by stopping offscreen entrances, coalescing redraws, and avoiding unnecessary blur updates at low speeds.
- **Context menus** Removed the common backdrop behind individual action cards in chat, sticker and other segmented menus.
- **Landscape mode** Composer side button diameter and pill spacing match the header controls.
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

## 1.9.3-beta.6
- Profile and channel photo, name, username, ID and badge menus now use grouped Material 3 Expressive actions with separate destructive rows.
- The country list scrolls behind the sign-in header while individual button and search surfaces remain visible.
- The cloud password screen uses Telegram’s original animation without the shield or colored tile.
- The gallery scroll handle follows the theme palette. Its menu button aligns with the back button.
- Pending sign-in warnings are recovered from device sessions when the original update was missed.
- Fixed a first-launch preview crash caused by a translucent color in contrast calculations.

## 1.9.3-beta.7
- Fixed revision tab ordering and removed duplicate Beta entries when source revision history is available. Added Russian and English descriptions for previous revisions.
- Replaced triangular icon surfaces with a soft asymmetric shape. The top icons in Updates and About now morph smoothly.
- Checking for updates changes the shape during the check, then shows an available update or returns to the idle shape.
- Beta switch labels keep their position. Sign-in header buttons use the same spacing as Proxy Settings.
- Read notifications are cleared even when in-app notification banners are enabled.
- The media selection toolbar starts with an album download action, including files that are not cached yet.

## 1.9.3-beta.8
- Redesigned channel creation and new contact forms with tonal fields, grouped first and last names, a separate photo card and the client’s standard sync switch.
- Fixed gallery menu positioning. The status inset is no longer counted twice, and alignment is preserved during keyboard movement.
- Added 15 missing shapes from the supplied SVG, including the arch, tilted pill, slant, sun, clovers, burst, flower, heart, gem, fan, bun and ghost. Original contours, rotation and rounded strokes are preserved. Removed the previous asymmetric shape.
- Restored the full smooth reveal of the reaction menu instead of opening it almost fully expanded. Interrupted animations and disabled motion are respected.


## 1.9.3-beta.9
- Reworked new-contact and channel-creation forms to match the references: separate outlined fields, a rounded contact sheet and a compact photo button. The channel header now follows the client’s shared header style.
- Restored the standard Telegram animation on email and account-recovery screens instead of the envelope badge.
- The update status card keeps the same height while checking, switching channels, showing errors or displaying an available release. Toggling beta updates no longer shifts the settings below it.
- Fixed missing gradient backgrounds behind long messages underneath the transparent header and input panel when opening the message action menu.


## 1.9.3-beta.10
- Equalized the new-contact card gaps to 10 dp, matching the first-name/last-name gap. An empty phone hint no longer reserves space; useful phone-status messages remain visible.
- Channel creation now has a separate confirmation-button surface and a header background matching the page. Removed input underlines and made the description the same height as the channel name.
- Chat-list titles center without reserving space for a hidden Premium star or an inactive ghost status.
- Removed the tilted oval and fan silhouettes and filled the clover’s central gap. Update badges switch faster between cookie and sun shapes, rotate while idle and use distinct outlines for version details. About uses a single rotating cookie outline.
- Added All to the changelog to show every update for the selected version. Horizontal swipes in both directions switch revisions without closing the screen; the header arrow and bottom button close it.

## 1.9.3-beta.11
- Long-press and drag your portrait in your own profile or the settings header to choose left, center, or right. The drop zones use theme colors, with haptic feedback and spring motion when enabled.
- Titles, status and controls adapt to the selected position. The preference is shared by profiles and the settings header, persists across launches, and can be restored with cloud settings.
- Appearance settings now offer a position picker with a live preview. Existing centered or side layouts are preserved on update.

## 1.9.3-beta.12

**Music and media**
- Added the optional exteraGram music player with swipeable covers, a beat-reactive background, wavy seeking, queue search, lyrics, playback speed and pitch controls. Choose between it and the existing materialless player in Settings → materialless → Appearance and navigation → Music. The existing player remains the default.
- Redesigned video controls: animated progress and a thin progress indicator when controls are hidden.
- Sent-media viewers now have circular Back and More buttons and a title pill; video speed is the first item in the More menu.
- Redesigned full-screen profile photos with rounded media, a thumbnail strip and Material-style header. Fixed the uncovered navigation inset and accidental switching to Settings when pulling open an avatar.

**Chats and stories**
- Stories now use a rounded media card, circular sound/menu controls and a redesigned reply, share and reaction bar.
- Unified the spacing and rounded surfaces of pinned messages, audio playback and translation in chat headers; added an optional whole-header blur in Appearance and navigation → Backgrounds and chats.
- Redesigned the mute sheet with edge-to-edge surfaces and grouped duration buttons, preserving the original notification actions.
- Dock menu items animate their pressed state as you hold and drag across them.

**Build**
- Beta 12 includes all Beta 11 changes; Android build code 1357.

## 1.9.3-beta.13

**Profile Studio**
- Open Profile Studio from a profile’s More menu, or from Settings → materialless → Appearance and navigation to edit your own profile. Preview changes before applying them.
- Choose from five presets, four cover styles and seven palette options. Set avatar placement and display action cards as a grid or a list. Customizations are saved per profile on this device.
- Copy and import a short style code to transfer the look without including photos or account data.

**Avatars and profile photos**
- The avatar picker offers 40 shapes; the arch was removed. Customize the frame style, thickness and color, or turn the frame off.
- Zoom and move your profile photo inside its avatar shape without editing or re-uploading the original. “Colors from avatar” can match the profile card and buttons to the photo.
- Avatar previews and the Settings header use the correct account for photos and colors when multiple accounts are active.
- The full-screen profile photo viewer uses a square image area and follows the current light or dark theme instead of always using the dark media palette.

**Stories**
- The story header and action buttons have more room. The compact reply bar smoothly expands into the composer as the keyboard opens, with the story and reaction controls repositioned so they remain visible.

**Build**
- Beta 13 includes the changes from Beta 12; Android build code 1358.

## 1.9.3-beta.14

**Profile Studio**
- Profile Studio is now a full-screen Material 3 Expressive editor with a live profile preview and four tabs: Avatar, Cover, Colors, and Layout.
- The Avatar tab combines all 40 shapes, single and double frames, custom outline color and thickness, and cropping for your own photo. Drag the avatar in the preview to change its placement.
- Other profiles can have individual avatar shapes and frames or inherit the shared appearance. Your own avatar appearance remains in sync with the Settings header.
- Browse presets and copy or import a short style code, including previously saved codes. Changes remain draft-only until Done; cancelling keeps the previous appearance.

**Settings**
- Removed the thin legacy dividers drawn over Material cards, retaining their spacing and corner shapes and the compact-list divider preferences.

**Build**
- Beta 14 includes the changes from Beta 13; Android build code 1359.

## 1.9.3-beta.15

**Profiles and avatars**
- Full-screen profile photos use rounded corners from the first opening frame. Header buttons use the same theme colors as other materialless screens.
- Closing a photo returns it to its matching avatar in the profile. A fade is used if the original photo is unavailable.
- Profile Studio now has a confirmation checkmark, a centered preview card and correctly clipped tab edges.
- Orbits have smooth Material motion. Material and Orbit ornaments can coexist with Premium profile colors and background emoji or be hidden when those customizations are active.
- The live preview includes actual background emoji, name badges and status emoji.

**Chats and gestures**
- Added configurable message swipe actions: reply, react, copy, forward, edit, save, repeat, delete and translate. Chats → Gestures → Swipe actions includes reordering, looping, reverse scrolling and an interactive preview. The existing swipe-to-reply behavior remains the default.
- Fixed top and bottom screen-edge rendering during interactive back gestures, including interrupted and cancelled animations.
- Fixed the delayed appearance and alignment of the More button in the attachment gallery header.

**Build**
- Beta 15 includes the changes from Beta 14; Android build code 1360.

## 1.9.3-beta.16

**Stories**
- The header with avatar, name, progress and actions is separate from the rounded story card. Photos and videos retain their aspect ratio.
- The reply field and reaction buttons move smoothly when the keyboard opens and closes, with consistent spacing.

**Chats and gestures**
- Swipe actions use exteraGram's spring motion and selection behavior: quicker gesture response, smoothly moving icons, and the existing order, looping and reverse-scroll preferences.
- Message deletion, pinning and repeat confirmations, and story viewing mode selection, use Material bottom sheets with no side or bottom gaps. Special warnings and existing confirmation rules are preserved.

**Navigation and settings**
- The drawer icon is centered in its circular surface and follows the selected icon pack.
- Search in the chat-list header has its own circular button.
- Cards in each main Settings section share a color and icon shape, like materialless settings. Colors follow the theme; ordering and actions are preserved.

**Build**
- Beta 16 includes the changes from Beta 15; Android build code 1361.

## 1.9.4

**Profiles and collectible seals**
- Numbered 3D seals with individual effects, the primary seal beside the name, independent interactive avatar orbits, and a collapsible showcase. Project support tiers cost 15, 25, 50 and 100 Telegram Stars; seals are awarded after verification.
- New Year greeting and free numbered tree: December 31 through January 14 inclusive (UTC).
- Profile Studio, avatar shapes and frames, combinable live covers, quick profiles and two-stage settings card collapse.

**Chats and interface**
- Live bottom chat preview without marking messages read, square action tiles. Redesigned topic nav and list, direct opening of common groups.
- Configurable swipes, long-message editor, motion and per-chat styling, refreshed composer and menus, shape morphing in settings hero cards.
- Material 3 Expressive improvements to stories, media viewer, group calls and round videos; player choice, themes and icon packs are retained.
- Redesigned ordinary and collectible Telegram gift previews and collection creation/renaming. Corrected the collection name placeholder inset and gift display.
- Fixed outgoing read-check rendering, delayed search animations, panel scrolling and other interface issues.

**Privacy and updates**
- Optional active-install statistics use a random installation code and client version, without Telegram ID, phone number, contacts or messages. Opt-out and deletion are available.
- Includes previous Beta 29 changes; Android build 1391. Native gifts and numbered seals remain; the separate materialless visual NFT feature was removed.

**Detailed changes from the Beta cycle**

**Stories and sharing**
- Story progress uses Material 3 Expressive styling: completed segments use the theme accent, upcoming ones are muted, and the active segment is slightly thicker with a smooth wave. The wave straightens on pause and does not advance offscreen or when motion is restricted.
- Story replies use the microphone only, regardless of the previously selected recording mode in chats. Microphone and send-permission checks are retained.
- Copy link is now a wide accent button with an icon from the active pack, sentence-case text and safe internal padding in a full-width bottom panel. Sharing and copying behavior is unchanged.

**Confirmation dialogs**
- Contact, profile photo and chat deletion, blocking, logout, clearing local deleted-message history and cancelling forwarding use edge-to-edge Material bottom panels. Side-by-side buttons have equal widths; destructive actions are red.
- Checkboxes, original warnings, additional confirmations and stale account or target checks are preserved.

**Chats and composer**
- Added 15 selectable shapes for send, voice and video-message buttons, with a live preview and the standard option.
- The full-screen text editor can now also be opened when editing a long message that has already been sent. The existing message is edited without sending a duplicate.

**Round videos and recording**
- The familiar recording and dictation interface has been restored. Only the trash icon positioning, the red recording dot and the fit of the paused progress strip were corrected.
- Round-video playback and recording now use a matching Material 3 Expressive progress ring: a moving thematic wave, a subdued remaining track and a straight ring on pause or reduced-motion settings. Original recording and playback controls are unchanged.

**Profiles, calls and sharing**
- Redesigned the group-call exit confirmation and the profile phone, gift and local-name menus as Material bottom sheets.
- Moved the expanded-profile photo counter below the image, away from the top menu.
- Removed the extra dark background behind the Copy link button.

**Beta 3 updates**

**Round videos and recording**
- The entire circular progress track now carries the same traveling Material 3 Expressive wave, during recording and playback. The elapsed and remaining segments retain their own colors and the existing time and seek behavior.
- The selected composer-button shape now applies to the recording send button too.
- Increased the distance between the red recording dot and the timer.
- The recording/preview trash occupies the attachment slot instead of overlapping the paperclip. After the bin animation, the attachment action grows smoothly from the same position; recording, pause, deletion and send actions are unchanged.

**Fullscreen editor**
- The expand button is recalculated from measured text, including when a long sent message is edited again.
- Closing an ordinary edit with a link preview exits the edit in one step. The preview can still be removed through its own options.
- The fullscreen checkmark commits the original edit in one step instead of returning to a second confirmation. Existing link-preview selection and message identity are preserved.

**Profiles and navigation**
- The profile name, status and badges stay visible and travel smoothly to the left as the avatar expands. The photo counter moves to the right of the name on the same row, with space reserved for long names.
- The drawer icon uses the active icon pack, including packs that replace the three-dot icon.
- The chat-list title pill expands and contracts smoothly when the search field moves to its separate row.
- All profile ID-menu copy-link actions now use the icon from the selected pack.

**Build**
- Beta 3 includes all previous Beta 2 and Stable 1.9.3 changes. Android build code 1364; Stable is unchanged.

**Beta 4 updates**

**Profiles, media and appearance**
- Improved collapsed group and channel avatar quality by loading a larger image with the thumbnail as a temporary fallback.
- Removed dark corners from the mini-player. Media viewing and send-preview headers now use separate buttons and a title pill in the shared materialless palette; the selected-item counter no longer overlaps the title.
- The music-player style chooser is a centered dialog with the selected option and a Cancel action.
- Cards and shaped icon backgrounds are consistent within each materialless settings subsection.
- Press feedback for adding contacts or participants is limited to the action pill.

**Round videos and voice messages**
- The M3E wave travels smoothly along the entire elapsed portion of the ring during round-video recording and playback. The remaining track is a muted flat arc; the wave straightens on pause or when motion is restricted.
- The recording send button keeps its normal size and selected shape. Pausing a round video no longer enlarges the button.

**Fixes**
- Group profiles request the correct linked-channel preview; empty or failed responses no longer leave the gray loading placeholders indefinitely.
- Fixed unexpected expansion of Media and Saved tabs during profile updates.
- Disabled plugins can be removed after refreshing the list: the action uses the current registration.
- Improved plugin installation on filesystems that forbid hard links: supported Android 11+ devices use safe atomic publication without overwriting an unrelated file. If unavailable, the report includes the reason. Compatibility and permission checks remain in place.

**Build**
- Beta 4 includes previous Betas 1–3 and Stable 1.9.3. Android build code 1365; Stable is unchanged.

**Beta 5 updates**

**Numbered 3D supporter seals**
- Added a branded three-dimensional materialless seal based on the original caramel logo. Drag to rotate it on two axes, with inertia when motion is enabled. Its number is engraved on the back.
- Tapping an official seal in a message, profile or chat header opens a Material sheet with its serial number, support date and details. Preview it in Settings → materialless → Support the project.
- The owner can manually issue numbered seals from a user's badge menu. Official status is verified against the signed catalogue; duplicate numbers are not shown as valid. Ordinary badges remain available. Automatic purchases are not connected yet.

**Fixes**
- Removed an unnecessary forum topic-list refresh on touch-down which could prevent ordinary taps from opening topics. Tap validation during actual row changes remains intact.
- Added the compatible `elyxcore._plugin_engine` module for zwylib 3.2.1 loading and correct hook-owner lookup during regular and Elyx plugin initialization. Permission checks and isolation remain in place.

**Build**
- Beta 5 includes all changes from Betas 1–4 and Stable 1.9.3. Android build code 1366; Stable is unchanged.

**Beta 6 updates**

**3D supporter seal**
- Redesigned the reverse face: a chocolate flower with a centered engraved number and no duplicate paper plane. Corrected the outline and bevel alignment during rotation.
- The seal makes a full turn when opened. While idle it occasionally reveals the reverse and returns to the front, varying direction, tilt, speed and pauses.
- Touching immediately interrupts automatic rotation. After manual rotation, the seal smoothly returns to the front after a brief delay.
- Added animated stars beside the seal in chats, profiles, chat list, settings, drawer and detail sheet. Particles slow during rotation; effects respect motion and visibility settings.
- The numbered seal stays alongside ordinary emoji status in the chat list. Profiles, chat list and settings refresh the seal when the verified catalogue changes. Authenticity checks and Telegram warning precedence are preserved. Automatic purchases are not connected yet.

**Build**
- Beta 6 includes all changes from Betas 1–5 and Stable 1.9.3. Android build code 1367; Stable is unchanged.

**Beta 7 updates**

**Collectible 3D seals**
- New Year Cookie 2027: an extruded gingerbread tree with green icing, a golden star, ornaments, snowflakes and an engraved year and serial number.
- Orbit: a faceted violet star with an independently rotating silver ring, sparks and a serial engraved on the reverse.
- Drag to rotate either seal. Both animate on opening and while idle, interrupt automatic motion on touch and smoothly return to the front after release.
- Preview them in Settings → materialless → Collectible seals. The owner can manually issue each type from a user's badge menu; serials are unique within each series. Authenticity is verified through the signed catalogue; ordinary badges and the supporter seal are preserved.
- The seals appear in profiles, messages, chat headers and the chat list; settings and the drawer display the first available numbered seal. Automatic purchases are not connected.

**Fixes**
- Seal serials now have an inset dark well and shaded/lit inner bevels instead of raised bright text.
- The Plugins screen search icon uses the active icon pack with the normal fallback.

**Build**
- Beta 7 includes all changes from Betas 1–6 and Stable 1.9.3. Android build code 1368; Stable is unchanged.

**Beta 13 updates**

**Collectible seals**
- Gift, confirmation, incoming and outgoing offer, and receipt windows now use Material 3 Expressive: cards with artwork, serial and date, a readable Telegram ID field, and separate accept and decline actions.
- Inspect a seal immediately after verified receipt. Fixed the last unpaired collection card collapsing; the seasonal offer remains the first card.
- The three-seal profile limit message uses the new style.

**Chats**
- Avatar long press opens the quick profile when Materialless redesigns are enabled, independently of the selected chat header style. Classic mode retains the standard preview.
- Fluid header-menu animation: the button merges into the growing surface, menu items appear later, and the surface returns to the button on dismissal. Animation preferences and classic mode are preserved.

**Build**
- Beta 13 includes prior betas; Android build code 1374. Stable is unchanged.

**Beta 12 updates**
**First-run setup**
- Expanded setup wizard with chat list, conversation, profile and settings previews, 40 avatar shapes, 16 send/record button shapes, three avatar positions and additional fonts. Colors follow the theme.
- Animation studio with 20 settings and five local demonstrations: typing, incoming and outgoing message effects, chat opening wave, message scrolling, list entrance and route transitions.
- Music player selector with visual comparison of materialless and exteraGram; the standard Telegram player remains available.
- Configure ordinary or grouped message menus, 24 optional actions and nine swipe actions with ordering, looping, reversal and interactive preview. Changes apply only after explicit setup confirmation.

**Appearance and chats**
- Per-chat local appearance: palettes, bubble radii, composer shapes and header contours.
- Animation Studio with four presets and a live sample.
- Quick profile on avatar long press: photo, name, available information, badges and quick actions.

**Collectible seals**
- New numbered Pioneer seal for early contributors.
- Transfer Orbit and the three guitars to another user after recipient acceptance; the serial and issue date stay unchanged. Both participants need an updated client. Older versions can display the previous owner.
- More colorful New Year tree and smoother guitar edges while rotating.

**Build**
- Beta 12 includes prior betas; Android build code 1373. Stable is unchanged.

**Beta 11 updates**

**Collectible seals**
- Three new numbered K-ON!-inspired 3D seals: Yui's and Azusa's guitars and Mio's left-handed bass. Reference-matched silhouettes, individual materials, rear engraving, dynamic lighting and musical particles.
- Free New Year Cookie 2027: December 31 through January 7 inclusive (UTC), one unique serial per verified account. The seal remains owned permanently; grants are signed by the server.
- Redesigned badge administration with dedicated badge, access and settings tabs, a blocked-user list and access restoration.

**Appearance**
- Live covers in Profile Studio: northern lights, starry sky, snowfall and iridescent gradients that respond to device tilt. Existing profile decorations are preserved.

**Round video**
- Gallery videos can be sent as round video messages after cropping and preview, without a separate toggle.
- Optional extended round-video recording with configurable segment length, total limit and progress. Long recordings are split before sending; chat restrictions are preserved.

**Interface**
- Redesigned profile music style selection and duplicate sign-in dialogs in Material 3 Expressive.

**Build**
- Beta 11 includes the previous beta changes. Android build code 1372; Stable is unchanged.

**Beta 10 updates**

**Collectible seals**
- Increased the opening particle burst: stars and snow appear immediately without touch, then continue moving smoothly.
- All visible 3D seals in the showcase continuously play randomized motions; the tree emits snow even when stationary.
- Fixed the collection header and spacing, aligned card buttons and removed redundant checkmarks. Selected seals remain color-highlighted.

**Interface**
- The Add to contacts or Add members card in profiles reacts to pressing without changing its touch area.

**Build**
- Beta 10 includes the previous beta changes. Android build code 1371; Stable is unchanged.

**Beta 9 updates**

**Collectible seals**
- New collection showcase with interactive 3D previews of the supporter seal, Orbit and tree.
- Display up to three owned seals on a profile; choose a separate main badge for chats. Preferences synchronize through the verified account without changing the signed ownership catalogue.
- Ten randomized motions for the supporter seal and Orbit, an opening starburst and varied particle directions with smooth slowdown during interaction.
- Snow continuously radiates from the tree, even when it is stationary.

**Interface and fixes**
- Avatar selection opens the preview on the first tap, including repeated gallery entry.
- Tapping avatar viewer edges uses the same paging animation as swiping.
- Haptic feedback when opening avatar menus and tapping profile badges.
- Only the selected Updates card reacts to a press, not the whole screen.
- Comment search expands and collapses smoothly without jumping or overlapping header text.

**Build**
- Beta 9 includes the previous beta changes. Android build code 1370; Stable is unchanged.

**Beta 8 updates**

**Collectible seals**
- Five randomized idle animations for the supporter seal and Orbit, without immediate repeats; the tree rotates on opening.
- Dynamic lighting on the bevels and ring as they rotate; denser snow radiates from the tree’s silhouette.

**Interface and fixes**
- The Local Premium star visibility preference now applies to the Settings header.
- Consistent press feedback for Settings, Updates and changelog cards while preserving scrolling and nested actions.
- Avatar selection opens the preview with one tap; the hidden checkbox no longer intercepts it.
- The full-screen editor shows available Local Premium emoji packs using the same policy as the regular composer.

**Usage statistics**
- Optional active-install counts over 24 hours, 7 and 30 days. No data is sent without explicit consent; withdrawing consent removes the installation from the counter.
- Counts installations, not Telegram accounts: random installation identifier, app version and activity time, without phone number, Telegram ID or chat contents.
- Settings → materialless → Usage statistics, public aggregates and a Cloudflare Worker + D1.

**Build**
- Beta 8 includes all changes from Betas 1–7 and Stable 1.9.3. Android build code 1369; Stable is unchanged.


**Version and changelog**
- Beta numbers and changelog pages now follow actual published releases rather than maintenance commits. The 1.9.4 history maps Beta 1–13 to their own changes, and this build displays Beta 14 without duplicate v14/v15/v16 pages.
- Android build code 1375; Stable is unchanged.

**Interface**
- Improved liquid opening and closing motion for three-dot menus, including chat selection and shared profile, chat, and settings header menus.
- Redesigned channel-leave and delete confirmations: Material 3 Expressive bottom sheet, equal-width buttons, and a warning and action that change with the delete-for-everyone option. Existing permissions and ownership confirmations remain intact.
- Channel type settings use separate circular back and confirmation buttons, a centered title plate, and current theme colors.
- The bottom channel activity-log settings and help controls match the materialless style.
- The welcome messages editor header is aligned with the other chat screens; the synthetic title no longer displays an unrelated seal.
- The profile collection fits all seals in a responsive grid without clipping. While ownership is being verified, a sync state replaces the incomplete count.
- Seal number entry and early participation verification use readable inputs and separate sections while retaining authority checks and eligibility criteria.
- Improved renewal of signed transferable-seal ownership data to avoid gaps caused by late refreshes. Signature, expiry and actual-owner checks are preserved.
- Profile Studio supports combinations of up to two different live covers with a joint preview.
- Added three header formats with visual previews: materialless, Profile Studio and Telegram. Shared headers, profiles, settings and media viewers use the chosen parameters without changing existing actions or theme colors.
- Removed duplicate dimming at the top and bottom of the closing chat during an interactive back swipe; the preceding screen retains its normal shading.
- The trusted plugin access confirmation (Hooks and app modification) uses Material 3 Expressive. Clear warnings and explicit consent remain; a stale confirmation or missing host cannot grant access.

**Headers and menus**
- Telegram-style headers use opaque theme-colored surfaces again; the outer and inner gaps follow the selected Telegram geometry.
- The iOS chat header puts the title and status in an independent central pill, with a separate circular avatar surface matching the back button. Menu actions are preserved.
- Reworked liquid-menu opening and closing without stretching rows or flashing backgrounds. Chat-selection overflow now participates in the animation.

**Profile appearance**
- Combine all eight Profile Studio covers, including Material and orbits alongside animated covers. Existing appearance codes remain compatible; new combinations use MLP5.
- Added separate synchronization of the owner's public profile appearance across materialless clients: shape, frame, crop, palette, covers and Premium star visibility. The owner confirms activation; Local Premium is not required. Requires the updated server.
- Hidden Premium stars are not displayed to other materialless users supporting the new synchronization; real Premium capabilities are unchanged.

**Settings**
- Composite switches, nested settings, sliders and previews inherit their section colors. Classic screens remain unchanged.
**Collectible seals**
- Select up to four seals for the profile from the showcase, with a selection counter. The main chat seal and ownership checks are unchanged. Older clients see the first three.

**Launch, profiles and media**
- A Material 3 Expressive launch animation is available with live preview, theme-colored glow and morphing shape. The classic splash and off option remain available.
- Fixed channel profile cards shifting when action buttons and permissions load: the visible upper card retains its position, while deliberate scrolling to media is preserved.
- Voice and round-video mini-players smoothly join the pinned-message surface and retract from it. Playback speed, play/pause and close controls remain.
- Attachment discard and external video fallback confirmations use Material bottom sheets. Safe external access and explicit confirmation are preserved.

**Reactions and profiles**
- Group chats with custom reactions enabled support device-local visual Premium reactions. Group data is not sent to an external service; Telegram reaction restrictions and private-chat synchronization remain intact.
- Reaction hearts, edit clocks and read checkmarks align with the ordinary context-menu columns.
- Premium emoji appear more smoothly as the photo collapses into the avatar shape; header buttons transition between the profile and fullscreen viewer.
- The gift shortcut beside Message is hidden by default for ordinary profiles. Add a shortcut from the overflow menu, or remove or replace it with a long press.

- Android build code 1376; Stable remains unchanged.

**Profiles and collectible seals**
- Standardized Material 3 Expressive profile-card spacing to 12 dp, including action tiles, collection, music, channel, and information.
- The collection showcase is available in classic styling, including the owner's profile and settings. It displays up to eight seals in two rows, while preserving the full ownership count and the choice of up to four seals beside the name.
- Public profile designs are revalidated when opening a profile, including after switching accounts. Fixed selected palette priority and hiding the synthetic Premium star and Local Premium emoji in other users' profiles, chats, and lists. Genuine Telegram statuses and Premium entitlements are unchanged.
- The Share profile design setting now supports explicitly resyncing an already approved design. Private designs are never published automatically.

**Headers, menus, and calls**
- In the iOS Saved Messages header, search and view switching replace the right-side avatar and share one background; native actions are preserved.
- The chat-list background picker now uses Material 3 Expressive with four themed previews and a selection indicator.
- Group-call header button sizing and spacing are aligned, and the right actions share one background. The leave dialog uses the current theme.
- Group-call join and invitation-link dialogs now use themed Material bottom sheets. Access checks, microphone settings, and original actions are preserved.
- Removed the duplicate Hide via @bot signature item from the plugins overflow menu; the setting itself remains available.
- Card size, motion blur strength, surface style, startup speed, and music player selectors, plus the open-link confirmation, now use themed Material bottom sheets with their original actions.
- Fixed the right header pill jumping at the end of title collapse. Settings deep links scroll smoothly and center the target card.

**Startup**
- Restored the regular launcher animation: Material 3 Expressive begins after Android's system splash hands over, shows a visible shape morph, then smoothly reveals the ready chats. Classic splash, Off, and speed settings remain available; lock and system reduced-motion policies are respected.

- Android build code 1377; Stable remains unchanged.

**Fixes**
- Fixed a crash when opening Downloads and settings: late FAQ and search responses no longer update a missing or recreated list; valid account data is retained for the current screen.
- Removed the checkmark and its reserved space from the selected chat folder. The active fill, unread counts, and folder switching are preserved.
- The Material 3 Expressive startup animation now uses the genuine, larger LoadingIndicator with spring morphing between seven shapes and rotation. The themed glow is preserved, without photos. Classic splash, Off, speed, and system motion restrictions are retained.
- Restored the previous own-profile appearance priority: avatar-derived colors no longer override the native or chosen Local Premium color. Public profile design writes are verified using the same public read other clients use, with actionable error and resync statuses. Sharing remains optional, with a separate Local Premium color and background emoji sync setting.

- Android build code 1378; Stable remains unchanged.

**Settings and startup**
- Fixed opening Settings when a seal collection is already cached: the list is populated only after the RecyclerView and header are initialized. FAQ is loaded only when search opens; a dock long-press provides a separate Settings entry.
- Reduced the Material 3 Expressive startup morph indicator and added a circular translucent theme-accent container. The soft glow, seven shapes, and animation settings remain.

**Group calls**
- Aligned the call header controls and broadcast preview back button. The call background is opaque and uniform, with improved active speaker-icon contrast.
- Tapping a participant opens a themed bottom profile card with avatar, seals, biography, and available actions; moderation permissions and volume controls are retained.
- Fixed the add-participant picker: stable header while expanding and scrolling, opaque search and invite-link areas, correct name and avatar spacing, selection, and up-to-date search results. Native audio and video invite actions are preserved.

- Android build code 1379; Stable remains unchanged.

**Chat list and navigation**
- Pinned chats use a tonal theme color and a shaped M3 Expressive pin badge on the avatar. Previews and timestamps are calmer without changing card sizes.
- Default dock colors match header buttons; custom colors are preserved. The top search can be hidden while a working search is available in the dock.

**Chats and calls**
- The voice and round-video mini-player has a wavy progress ring around pause that settles smoothly on pause and completion; the extra speed-button background is removed.
- Pinned messages and translation share one surface, including when the speech mini-player is present.
- Fixed swipe-down group-call collapse: the background moves with the screen instead of covering the chat. The broadcast preview back button matches the selected header style; the add-participant sheet has a rounded top and aligned spacing.
- Call confirmation, microphone permission guidance, and Local Premium linking use themed M3 Expressive bottom sheets; original actions and permission checks are preserved.

**Profiles and seals**
- The seal showcase is removed from the main Settings screen and retained in profiles. The collection settings offer one row of up to 4 or two rows of up to 8 seals.
- Saving in Profile Studio automatically publishes the selected cover, shape, frame, palette, crop and star visibility for a linked account. The separate off switch is removed; an unlinked account requires one approved link. Previously private settings are not published until an explicit save. Local Premium synchronization remains separate.

- Android build code 1380; Stable remains unchanged.

**Stories**
- Video and its preview fit the width of the rounded card while preserving aspect ratio. Sound and menu buttons share one pill the height of the avatar.
- Views and reactions on your own story have a surface, and the forward button matches other stories. The story share search top inset matches its side insets.
- The volume bar above story progress is straight, theme-colored and aligned to both progress edges; the duration indicator remains wavy.

**Chats and calls**
- The voice and round-video mini-player uses the actual exteraGram wavy progress implementation with smooth settling; the extra speed-button background is removed. Attribution is retained.
- Read-receipt menus and reaction strips match the action menu corners and colors. Forward uses the selected icon pack and the expand arrow is no longer clipped.
- Hashtag search has a redesigned header and centered result count; the pinned-message button stays in place during changes.
- Fixed overlapping shapes in the broadcast preview and the rounded top edge and spacing during group-call collapse.

**Profiles and seals**
- Three support tiers: Silver, Gold and Diamond, each with distinctive particles, a thin relief finish and an engraved number. All ten seals have dynamic moving reflections.
- Reserved personal #0000 for each seal kind, issued only to the project owner through signed self-grants; ordinary numbering starts at 1. A server update is required before issuing the new kinds and #0000.
- Explicitly saving in Profile Studio automatically sends the necessary linking command to the bot if the account is not linked yet; existing links are reused. Previously private designs are not published without saving.

**Settings**
- The beta-update switch matches the theme and its rendering is fixed. Card-size and interface-font choices use selected color without redundant checkmarks.

- Android build code 1381; Stable remains unchanged.

**Profiles and seals**
- Added the 11th collectible, Claude Orange. The original GLB is preserved byte for byte with unchanged geometry, materials and textures. Interactive viewing uses renders of the original model and a separate orange-gold particle layer. The serial is displayed separately without modifying the model.
- The grant menu contains just two actions: Grant badge and Grant seal; all seal kinds appear in a separate list.
- Owners choose and order seals for their public showcase (one row of up to four or two rows of up to eight), or hide the showcase from visitors without losing ownership or preferences.
- An independent setting lets up to three chosen seals orbit the avatar with highlights, depth scaling and respect for reduced motion.
- Premium emoji tint in Settings matches the profile; multicolored emoji retain their original colors.

**Stories, chats and calls**
- Story progress, avatar, controls and footer align with the rounded story card.
- The community arrow uses a theme-colored Material 3 Expressive shape with a compact muted indicator and no duplicate title marker.
- Fixed jumping group-call notifications, the speaker button's theme colors and the sheet's top corner radii.

- Public showcase and new seal synchronization require the D1 migration and an updated SharedLocalPremium Worker.
- Android build code 1382; Stable remains unchanged.


**Profiles and seals**
- Fixed endless showcase refresh: manual retries refresh the data, while failures and timeouts no longer leave the screen loading indefinitely.
- Up to eight selected seals around the avatar use the existing NFT gift physics, including finger dragging, collisions, elastic wall bounces, rotation and individual particles.
- Claude Orange now renders continuously on the GPU at full size with the original geometry, materials and textures. Removed grain from the previous renders, improved interactive rotation and refreshed miniature previews.

**Chats and stories**
- New actions in the profile and chat selection menus can be selected by holding the three-dot button and dragging to an action.
- Restored the mute indicator next to the chat title and gave the community arrow a distinct theme-colored expressive shape.
- Story access settings, including the album variant, use theme-aware Material 3 Expressive styling without changing visibility rules.

**Calls**
- The screen sharing backdrop shape is centered and remains visible behind both camera previews.
- The personal-call participant picker matches the group-call style; speaker, camera and microphone controls use the selected icon pack, and the camera has a single strike-through.
- The muted microphone banner uses theme colors; the broadcast preview smoothly expands from the camera button and returns to it when dismissed.
- The connection status pill morphs smoothly and fits the timer and network icon during an active call.

- Android build code 1383; Stable remains unchanged. No additional Worker deployment is required.

**Profiles and seals**
- Up to eight avatar seals can be selected and ordered independently of the showcase. Tinted translucent bubbles deform elastically on collisions and wall bounces.
- Collection cards are compact; retries and timeouts preserve verified ownership rather than substituting unverified data.
- The grant menu shows seal previews, checks occupied serials, and suggests the next available serial.
- Bulk grant and revoke for eligible seals require explicit confirmation, independent serial validation, and an available #0000 option for the project owner. Ordinary badges are unaffected.
- Quick profiles inherit the user's public profile styling, including the cover, avatar shape and frame.

**Interface**
- The voice and round-video player in the chat list now matches the in-chat player as a standalone pill.
- Fixed disappearing three-dot button backgrounds, rectangular chat-card press highlights, and chat-list jumps when search is hidden.
- Fixed missing video-viewer header backgrounds in certain entry paths.
- Four bottom message-menu actions are evenly spaced across the full width, including edge gaps.
- Decorative settings icon shapes rotate smoothly while pressed and settle on release; glyphs remain upright.

**Statistics**
- The header and counts are synchronized; automatic loading and retry retain the last verified value.
- A one-time voluntary statistics consent prompt appears at the first suitable launch after updating. No reporting without consent; declining and disabling remain available.

- Android build code 1384; Stable remains unchanged. The SharedLocalPremium Worker has already been updated for independent avatar-seal selection.

**Seals and profile**
- The main verified seal remains beside the name independently of showcase and avatar orbit choices; up to three additional seals can be selected.
- Avatar seals emerge smoothly from behind the avatar when opening a profile and retract behind it with their bubbles and particles when collapsing it. They also fade out and in with the inline photo expansion and contraction, matching premium background emoji.
- Seals move freely through the field and under the avatar; inter-seal collisions and wall bounces are preserved.
- Showcase thumbnails use individual snow, music notes, metallic glints and sparks without additional heavy 3D renderers.
- Select multiple seals with checkboxes and issue the selected batch with serial validation and confirmation. Fixed scrolling conflicts with swipe-to-dismiss in both grant sheets.
- Verified non-transferable seals stay in orbit during transfer verification failures; unverified ownership is never substituted. The status distinguishes catalogue mismatch from other verification errors.

**Interface and statistics**
- The selected photo/video title pill matches the adjacent three-dot button in height, corner radius and theme color.
- Removed the technical service URL from the consent prompt while retaining the data-processing explanation. The choice is remembered per installation independently of network and account; no repeat prompt after an explicit decision.

- Android build code 1385; Stable remains unchanged. No additional Worker deployment is required.

## 1.9.4-beta.29

- Long-pressing a chat-list avatar opens a bottom sheet with a live scrollable conversation, square action tiles, and separate open and delete buttons. Previewing does not mark messages as read; native actions and delete confirmation are retained.
- Long-press the seal showcase to collapse it into a compact profile pill. Without Gram, both the showcase and player can be compact; with Gram, one remains expanded.
- Top, bottom and side topic navigation, transitions and the topic list use Material 3 Expressive styling. The community arrow moves smoothly; the header and Join button have been refreshed.
- Fixed main settings card collapse during scrolling. About and Update hero cards now morph their shapes smoothly without a circular backing.
- Support seals feature redesigned claim instructions, native Telegram Stars icons and a donation button linking to @letzlarp. Swipe down on blank space to dismiss the seal preview without interrupting scrolling or rotation.
- Native ordinary and collectible Telegram gift previews have consistent rounded corners, compact artwork and equal-width action menus. Collection creation and renaming use a themed M3E sheet.
- Removed the separate materialless visual NFT feature; native Telegram gifts and numbered seals remain intact.
- Android build code 1390; Stable is unchanged.

## 1.9.4-beta.28

- The main settings card collapses in two stages: first the avatar, name and background emoji smoothly shrink or fade, then the action row and card background. Scrolling back reverses the sequence; the Settings title stays unchanged. A toggle is available in Appearance and navigation → Motion and transitions.
- Fixed the cropped ghost button in landscape.
- Fixed overlapping story controls, reply field spacing and paid-message price display; existing send checks remain intact.
- Support the project now lists four numbered seals with 3D previews: regular — 15 ⭐, silver — 25 ⭐, gold — 50 ⭐, diamond — 100 ⭐. Gift instructions point to project owner @letzlarp; seals are granted after manual verification.
- Android build code 1389; Stable is unchanged.

## 1.9.4-beta.27

- A full-screen New Year welcome appears on the first eligible entry: themed background, snowfall, side confetti bursts, and the 3D tree growing from a star. The gift button opens the collection without automatically issuing a seal. The owner can replay the preview; motion preferences are respected.
- Fixed a chat-list crash caused by delayed search animations after the header is destroyed. Animation callbacks stop accessing detached views and pending animations are cancelled on fragment destruction; normal search transitions are preserved.
- Android build code 1388; Stable remains unchanged.

## 1.9.4-beta.26

**New Year 2027 campaign**
- The free numbered tree can be claimed from December 31 through January 14 inclusive (UTC). Client and server dates agree; the database migration preserves issued numbers, signatures and keys.
- A seasonal announcement in the main chat list shows the animated tree, gift details and a link to the collection. The owner account has a separate one-time preview (available again in decoration settings) without issuing a seal, changing its number or requesting a claim. Other users see the announcement only during the event.

**Seals and access management**
- Adjacent collection cards align titles, serials, dates and buttons to each field's natural height without truncating long names.
- Showcase editor scrolling is no longer intercepted by sheet dismissal. Selection and reorder animate without rebuilding rows, and arrows use the active icon pack.
- The Telegram ID editor and restrict/restore access confirmations use themed Material 3 Expressive sheets with ID validation and a separate confirmation; authorization and signed catalogue checks remain intact.

**Interface**
- The forwarding search header uses matching top and side spacing, and the forwarding statistics arrow has its own themed surface.
- The group-call message composer has separate input and send/hide-keyboard action surfaces, even spacing, theme colors and active-pack icons.

- Android build code 1387; Stable remains unchanged. The campaign Worker was updated separately.

## 1.9.4-beta.25

**Profile seals**
- Orbiting seals now render above the avatar and name rather than behind them.
- When grabbed, the seal, bubble and particles smoothly grow by 30%, like an NFT gift, and return to normal size on release.
- Free movement, collisions, rebounds, smooth entry and fading during profile collapse and photo expansion remain intact. Empty space does not intercept touches.

- Android build code 1386; Stable remains unchanged. No Worker deployment is required.

## 1.9.4-beta.24

**Seals and profile**
- The main verified seal remains beside the name independently of showcase and avatar orbit choices; up to three additional seals can be selected.
- Avatar seals emerge smoothly from behind the avatar when opening a profile and retract behind it with their bubbles and particles when collapsing it. They also fade out and in with the inline photo expansion and contraction, matching premium background emoji.
- Seals move freely through the field and under the avatar; inter-seal collisions and wall bounces are preserved.
- Showcase thumbnails use individual snow, music notes, metallic glints and sparks without additional heavy 3D renderers.
- Select multiple seals with checkboxes and issue the selected batch with serial validation and confirmation. Fixed scrolling conflicts with swipe-to-dismiss in both grant sheets.
- Verified non-transferable seals stay in orbit during transfer verification failures; unverified ownership is never substituted. The status distinguishes catalogue mismatch from other verification errors.

**Interface and statistics**
- The selected photo/video title pill matches the adjacent three-dot button in height, corner radius and theme color.
- Removed the technical service URL from the consent prompt while retaining the data-processing explanation. The choice is remembered per installation independently of network and account; no repeat prompt after an explicit decision.

- Android build code 1385; Stable remains unchanged. No additional Worker deployment is required.

## 1.9.4-beta.23

**Profiles and seals**
- Up to eight avatar seals can be selected and ordered independently of the showcase. Tinted translucent bubbles deform elastically on collisions and wall bounces.
- Collection cards are compact; retries and timeouts preserve verified ownership rather than substituting unverified data.
- The grant menu shows seal previews, checks occupied serials, and suggests the next available serial.
- Bulk grant and revoke for eligible seals require explicit confirmation, independent serial validation, and an available #0000 option for the project owner. Ordinary badges are unaffected.
- Quick profiles inherit the user's public profile styling, including the cover, avatar shape and frame.

**Interface**
- The voice and round-video player in the chat list now matches the in-chat player as a standalone pill.
- Fixed disappearing three-dot button backgrounds, rectangular chat-card press highlights, and chat-list jumps when search is hidden.
- Fixed missing video-viewer header backgrounds in certain entry paths.
- Four bottom message-menu actions are evenly spaced across the full width, including edge gaps.
- Decorative settings icon shapes rotate smoothly while pressed and settle on release; glyphs remain upright.

**Statistics**
- The header and counts are synchronized; automatic loading and retry retain the last verified value.
- A one-time voluntary statistics consent prompt appears at the first suitable launch after updating. No reporting without consent; declining and disabling remain available.

- Android build code 1384; Stable remains unchanged. The SharedLocalPremium Worker has already been updated for independent avatar-seal selection.

## 1.9.4-beta.22

**Profiles and seals**
- Fixed endless showcase refresh: manual retries refresh the data, while failures and timeouts no longer leave the screen loading indefinitely.
- Up to eight selected seals around the avatar use the existing NFT gift physics, including finger dragging, collisions, elastic wall bounces, rotation and individual particles.
- Claude Orange now renders continuously on the GPU at full size with the original geometry, materials and textures. Removed grain from the previous renders, improved interactive rotation and refreshed miniature previews.

**Chats and stories**
- New actions in the profile and chat selection menus can be selected by holding the three-dot button and dragging to an action.
- Restored the mute indicator next to the chat title and gave the community arrow a distinct theme-colored expressive shape.
- Story access settings, including the album variant, use theme-aware Material 3 Expressive styling without changing visibility rules.

**Calls**
- The screen sharing backdrop shape is centered and remains visible behind both camera previews.
- The personal-call participant picker matches the group-call style; speaker, camera and microphone controls use the selected icon pack, and the camera has a single strike-through.
- The muted microphone banner uses theme colors; the broadcast preview smoothly expands from the camera button and returns to it when dismissed.
- The connection status pill morphs smoothly and fits the timer and network icon during an active call.

- Android build code 1383; Stable remains unchanged. No additional Worker deployment is required.

## 1.9.4-beta.21

**Profiles and seals**
- Added the 11th collectible, Claude Orange. The original GLB is preserved byte for byte with unchanged geometry, materials and textures. Interactive viewing uses renders of the original model and a separate orange-gold particle layer. The serial is displayed separately without modifying the model.
- The grant menu contains just two actions: Grant badge and Grant seal; all seal kinds appear in a separate list.
- Owners choose and order seals for their public showcase (one row of up to four or two rows of up to eight), or hide the showcase from visitors without losing ownership or preferences.
- An independent setting lets up to three chosen seals orbit the avatar with highlights, depth scaling and respect for reduced motion.
- Premium emoji tint in Settings matches the profile; multicolored emoji retain their original colors.

**Stories, chats and calls**
- Story progress, avatar, controls and footer align with the rounded story card.
- The community arrow uses a theme-colored Material 3 Expressive shape with a compact muted indicator and no duplicate title marker.
- Fixed jumping group-call notifications, the speaker button's theme colors and the sheet's top corner radii.

- Public showcase and new seal synchronization require the D1 migration and an updated SharedLocalPremium Worker.
- Android build code 1382; Stable remains unchanged.

## 1.9.4-beta.20

**Stories**
- Video and its preview fit the width of the rounded card while preserving aspect ratio. Sound and menu buttons share one pill the height of the avatar.
- Views and reactions on your own story have a surface, and the forward button matches other stories. The story share search top inset matches its side insets.
- The volume bar above story progress is straight, theme-colored and aligned to both progress edges; the duration indicator remains wavy.

**Chats and calls**
- The voice and round-video mini-player uses the actual exteraGram wavy progress implementation with smooth settling; the extra speed-button background is removed. Attribution is retained.
- Read-receipt menus and reaction strips match the action menu corners and colors. Forward uses the selected icon pack and the expand arrow is no longer clipped.
- Hashtag search has a redesigned header and centered result count; the pinned-message button stays in place during changes.
- Fixed overlapping shapes in the broadcast preview and the rounded top edge and spacing during group-call collapse.

**Profiles and seals**
- Three support tiers: Silver, Gold and Diamond, each with distinctive particles, a thin relief finish and an engraved number. All ten seals have dynamic moving reflections.
- Reserved personal #0000 for each seal kind, issued only to the project owner through signed self-grants; ordinary numbering starts at 1. A server update is required before issuing the new kinds and #0000.
- Explicitly saving in Profile Studio automatically sends the necessary linking command to the bot if the account is not linked yet; existing links are reused. Previously private designs are not published without saving.

**Settings**
- The beta-update switch matches the theme and its rendering is fixed. Card-size and interface-font choices use selected color without redundant checkmarks.

- Android build code 1381; Stable remains unchanged.

## 1.9.4-beta.19

**Chat list and navigation**
- Pinned chats use a tonal theme color and a shaped M3 Expressive pin badge on the avatar. Previews and timestamps are calmer without changing card sizes.
- Default dock colors match header buttons; custom colors are preserved. The top search can be hidden while a working search is available in the dock.

**Chats and calls**
- The voice and round-video mini-player has a wavy progress ring around pause that settles smoothly on pause and completion; the extra speed-button background is removed.
- Pinned messages and translation share one surface, including when the speech mini-player is present.
- Fixed swipe-down group-call collapse: the background moves with the screen instead of covering the chat. The broadcast preview back button matches the selected header style; the add-participant sheet has a rounded top and aligned spacing.
- Call confirmation, microphone permission guidance, and Local Premium linking use themed M3 Expressive bottom sheets; original actions and permission checks are preserved.

**Profiles and seals**
- The seal showcase is removed from the main Settings screen and retained in profiles. The collection settings offer one row of up to 4 or two rows of up to 8 seals.
- Saving in Profile Studio automatically publishes the selected cover, shape, frame, palette, crop and star visibility for a linked account. The separate off switch is removed; an unlinked account requires one approved link. Previously private settings are not published until an explicit save. Local Premium synchronization remains separate.

- Android build code 1380; Stable remains unchanged.

## 1.9.4-beta.18

**Settings and startup**
- Fixed opening Settings when a seal collection is already cached: the list is populated only after the RecyclerView and header are initialized. FAQ is loaded only when search opens; a dock long-press provides a separate Settings entry.
- Reduced the Material 3 Expressive startup morph indicator and added a circular translucent theme-accent container. The soft glow, seven shapes, and animation settings remain.

**Group calls**
- Aligned the call header controls and broadcast preview back button. The call background is opaque and uniform, with improved active speaker-icon contrast.
- Tapping a participant opens a themed bottom profile card with avatar, seals, biography, and available actions; moderation permissions and volume controls are retained.
- Fixed the add-participant picker: stable header while expanding and scrolling, opaque search and invite-link areas, correct name and avatar spacing, selection, and up-to-date search results. Native audio and video invite actions are preserved.

- Android build code 1379; Stable remains unchanged.

## 1.9.4-beta.17

**Fixes**
- Fixed a crash when opening Downloads and settings: late FAQ and search responses no longer update a missing or recreated list; valid account data is retained for the current screen.
- Removed the checkmark and its reserved space from the selected chat folder. The active fill, unread counts, and folder switching are preserved.
- The Material 3 Expressive startup animation now uses the genuine, larger LoadingIndicator with spring morphing between seven shapes and rotation. The themed glow is preserved, without photos. Classic splash, Off, speed, and system motion restrictions are retained.
- Restored the previous own-profile appearance priority: avatar-derived colors no longer override the native or chosen Local Premium color. Public profile design writes are verified using the same public read other clients use, with actionable error and resync statuses. Sharing remains optional, with a separate Local Premium color and background emoji sync setting.

- Android build code 1378; Stable remains unchanged.

## 1.9.4-beta.16

**Profiles and collectible seals**
- Standardized Material 3 Expressive profile-card spacing to 12 dp, including action tiles, collection, music, channel, and information.
- The collection showcase is available in classic styling, including the owner's profile and settings. It displays up to eight seals in two rows, while preserving the full ownership count and the choice of up to four seals beside the name.
- Public profile designs are revalidated when opening a profile, including after switching accounts. Fixed selected palette priority and hiding the synthetic Premium star and Local Premium emoji in other users' profiles, chats, and lists. Genuine Telegram statuses and Premium entitlements are unchanged.
- The Share profile design setting now supports explicitly resyncing an already approved design. Private designs are never published automatically.

**Headers, menus, and calls**
- In the iOS Saved Messages header, search and view switching replace the right-side avatar and share one background; native actions are preserved.
- The chat-list background picker now uses Material 3 Expressive with four themed previews and a selection indicator.
- Group-call header button sizing and spacing are aligned, and the right actions share one background. The leave dialog uses the current theme.
- Group-call join and invitation-link dialogs now use themed Material bottom sheets. Access checks, microphone settings, and original actions are preserved.
- Removed the duplicate Hide via @bot signature item from the plugins overflow menu; the setting itself remains available.
- Card size, motion blur strength, surface style, startup speed, and music player selectors, plus the open-link confirmation, now use themed Material bottom sheets with their original actions.
- Fixed the right header pill jumping at the end of title collapse. Settings deep links scroll smoothly and center the target card.

**Startup**
- Restored the regular launcher animation: Material 3 Expressive begins after Android's system splash hands over, shows a visible shape morph, then smoothly reveals the ready chats. Classic splash, Off, and speed settings remain available; lock and system reduced-motion policies are respected.

- Android build code 1377; Stable remains unchanged.

## 1.9.4-beta.15

**Headers and menus**
- Telegram-style headers use opaque theme-colored surfaces again; the outer and inner gaps follow the selected Telegram geometry.
- The iOS chat header puts the title and status in an independent central pill, with a separate circular avatar surface matching the back button. Menu actions are preserved.
- Reworked liquid-menu opening and closing without stretching rows or flashing backgrounds. Chat-selection overflow now participates in the animation.

**Profile appearance**
- Combine all eight Profile Studio covers, including Material and orbits alongside animated covers. Existing appearance codes remain compatible; new combinations use MLP5.
- Added separate synchronization of the owner's public profile appearance across materialless clients: shape, frame, crop, palette, covers and Premium star visibility. The owner confirms activation; Local Premium is not required. Requires the updated server.
- Hidden Premium stars are not displayed to other materialless users supporting the new synchronization; real Premium capabilities are unchanged.

**Settings**
- Composite switches, nested settings, sliders and previews inherit their section colors. Classic screens remain unchanged.
**Collectible seals**
- Select up to four seals for the profile from the showcase, with a selection counter. The main chat seal and ownership checks are unchanged. Older clients see the first three.

**Launch, profiles and media**
- A Material 3 Expressive launch animation is available with live preview, theme-colored glow and morphing shape. The classic splash and off option remain available.
- Fixed channel profile cards shifting when action buttons and permissions load: the visible upper card retains its position, while deliberate scrolling to media is preserved.
- Voice and round-video mini-players smoothly join the pinned-message surface and retract from it. Playback speed, play/pause and close controls remain.
- Attachment discard and external video fallback confirmations use Material bottom sheets. Safe external access and explicit confirmation are preserved.

**Reactions and profiles**
- Group chats with custom reactions enabled support device-local visual Premium reactions. Group data is not sent to an external service; Telegram reaction restrictions and private-chat synchronization remain intact.
- Reaction hearts, edit clocks and read checkmarks align with the ordinary context-menu columns.
- Premium emoji appear more smoothly as the photo collapses into the avatar shape; header buttons transition between the profile and fullscreen viewer.
- The gift shortcut beside Message is hidden by default for ordinary profiles. Add a shortcut from the overflow menu, or remove or replace it with a long press.

- Android build code 1376; Stable remains unchanged.

## 1.9.4-beta.14

**Version and changelog**
- Beta numbers and changelog pages now follow actual published releases rather than maintenance commits. The 1.9.4 history maps Beta 1–13 to their own changes, and this build displays Beta 14 without duplicate v14/v15/v16 pages.
- Android build code 1375; Stable is unchanged.

**Interface**
- Improved liquid opening and closing motion for three-dot menus, including chat selection and shared profile, chat, and settings header menus.
- Redesigned channel-leave and delete confirmations: Material 3 Expressive bottom sheet, equal-width buttons, and a warning and action that change with the delete-for-everyone option. Existing permissions and ownership confirmations remain intact.
- Channel type settings use separate circular back and confirmation buttons, a centered title plate, and current theme colors.
- The bottom channel activity-log settings and help controls match the materialless style.
- The welcome messages editor header is aligned with the other chat screens; the synthetic title no longer displays an unrelated seal.
- The profile collection fits all seals in a responsive grid without clipping. While ownership is being verified, a sync state replaces the incomplete count.
- Seal number entry and early participation verification use readable inputs and separate sections while retaining authority checks and eligibility criteria.
- Improved renewal of signed transferable-seal ownership data to avoid gaps caused by late refreshes. Signature, expiry and actual-owner checks are preserved.
- Profile Studio supports combinations of up to two different live covers with a joint preview.
- Added three header formats with visual previews: materialless, Profile Studio and Telegram. Shared headers, profiles, settings and media viewers use the chosen parameters without changing existing actions or theme colors.
- Removed duplicate dimming at the top and bottom of the closing chat during an interactive back swipe; the preceding screen retains its normal shading.
- The trusted plugin access confirmation (Hooks and app modification) uses Material 3 Expressive. Clear warnings and explicit consent remain; a stale confirmation or missing host cannot grant access.

## 1.9.4-beta.13

**Collectible seals**
- Gift, confirmation, incoming and outgoing offer, and receipt windows now use Material 3 Expressive: cards with artwork, serial and date, a readable Telegram ID field, and separate accept and decline actions.
- Inspect a seal immediately after verified receipt. Fixed the last unpaired collection card collapsing; the seasonal offer remains the first card.
- The three-seal profile limit message uses the new style.

**Chats**
- Avatar long press opens the quick profile when Materialless redesigns are enabled, independently of the selected chat header style. Classic mode retains the standard preview.
- Fluid header-menu animation: the button merges into the growing surface, menu items appear later, and the surface returns to the button on dismissal. Animation preferences and classic mode are preserved.

**Build**
- Beta 13 includes prior betas; Android build code 1374. Stable is unchanged.

## 1.9.4-beta.12

**First-run setup**
- Expanded setup wizard with chat list, conversation, profile and settings previews, 40 avatar shapes, 16 send/record button shapes, three avatar positions and additional fonts. Colors follow the theme.
- Animation studio with 20 settings and five local demonstrations: typing, incoming and outgoing message effects, chat opening wave, message scrolling, list entrance and route transitions.
- Music player selector with visual comparison of materialless and exteraGram; the standard Telegram player remains available.
- Configure ordinary or grouped message menus, 24 optional actions and nine swipe actions with ordering, looping, reversal and interactive preview. Changes apply only after explicit setup confirmation.

**Appearance and chats**
- Per-chat local appearance: palettes, bubble radii, composer shapes and header contours.
- Animation Studio with four presets and a live sample.
- Quick profile on avatar long press: photo, name, available information, badges and quick actions.

**Collectible seals**
- New numbered Pioneer seal for early contributors.
- Transfer Orbit and the three guitars to another user after recipient acceptance; the serial and issue date stay unchanged. Both participants need an updated client. Older versions can display the previous owner.
- More colorful New Year tree and smoother guitar edges while rotating.

**Build**
- Beta 12 includes prior betas; Android build code 1373. Stable is unchanged.

## 1.9.4-beta.11

**Collectible seals**
- Three new numbered K-ON!-inspired 3D seals: Yui's and Azusa's guitars and Mio's left-handed bass. Reference-matched silhouettes, individual materials, rear engraving, dynamic lighting and musical particles.
- Free New Year Cookie 2027: December 31 through January 7 inclusive (UTC), one unique serial per verified account. The seal remains owned permanently; grants are signed by the server.
- Redesigned badge administration with dedicated badge, access and settings tabs, a blocked-user list and access restoration.

**Appearance**
- Live covers in Profile Studio: northern lights, starry sky, snowfall and iridescent gradients that respond to device tilt. Existing profile decorations are preserved.

**Round video**
- Gallery videos can be sent as round video messages after cropping and preview, without a separate toggle.
- Optional extended round-video recording with configurable segment length, total limit and progress. Long recordings are split before sending; chat restrictions are preserved.

**Interface**
- Redesigned profile music style selection and duplicate sign-in dialogs in Material 3 Expressive.

**Build**
- Beta 11 includes the previous beta changes. Android build code 1372; Stable is unchanged.

## 1.9.4-beta.10

**Collectible seals**
- Increased the opening particle burst: stars and snow appear immediately without touch, then continue moving smoothly.
- All visible 3D seals in the showcase continuously play randomized motions; the tree emits snow even when stationary.
- Fixed the collection header and spacing, aligned card buttons and removed redundant checkmarks. Selected seals remain color-highlighted.

**Interface**
- The Add to contacts or Add members card in profiles reacts to pressing without changing its touch area.

**Build**
- Beta 10 includes the previous beta changes. Android build code 1371; Stable is unchanged.

## 1.9.4-beta.9

**Collectible seals**
- New collection showcase with interactive 3D previews of the supporter seal, Orbit and tree.
- Display up to three owned seals on a profile; choose a separate main badge for chats. Preferences synchronize through the verified account without changing the signed ownership catalogue.
- Ten randomized motions for the supporter seal and Orbit, an opening starburst and varied particle directions with smooth slowdown during interaction.
- Snow continuously radiates from the tree, even when it is stationary.

**Interface and fixes**
- Avatar selection opens the preview on the first tap, including repeated gallery entry.
- Tapping avatar viewer edges uses the same paging animation as swiping.
- Haptic feedback when opening avatar menus and tapping profile badges.
- Only the selected Updates card reacts to a press, not the whole screen.
- Comment search expands and collapses smoothly without jumping or overlapping header text.

**Build**
- Beta 9 includes the previous beta changes. Android build code 1370; Stable is unchanged.

## 1.9.4-beta.8

**Collectible seals**
- Five randomized idle animations for the supporter seal and Orbit, without immediate repeats; the tree rotates on opening.
- Dynamic lighting on the bevels and ring as they rotate; denser snow radiates from the tree’s silhouette.

**Interface and fixes**
- The Local Premium star visibility preference now applies to the Settings header.
- Consistent press feedback for Settings, Updates and changelog cards while preserving scrolling and nested actions.
- Avatar selection opens the preview with one tap; the hidden checkbox no longer intercepts it.
- The full-screen editor shows available Local Premium emoji packs using the same policy as the regular composer.

**Usage statistics**
- Optional active-install counts over 24 hours, 7 and 30 days. No data is sent without explicit consent; withdrawing consent removes the installation from the counter.
- Counts installations, not Telegram accounts: random installation identifier, app version and activity time, without phone number, Telegram ID or chat contents.
- Settings → materialless → Usage statistics, public aggregates and a Cloudflare Worker + D1.

**Build**
- Beta 8 includes all changes from Betas 1–7 and Stable 1.9.3. Android build code 1369; Stable is unchanged.

## 1.9.4-beta.7

**Collectible 3D seals**
- New Year Cookie 2027: an extruded gingerbread tree with green icing, a golden star, ornaments, snowflakes and an engraved year and serial number.
- Orbit: a faceted violet star with an independently rotating silver ring, sparks and a serial engraved on the reverse.
- Drag to rotate either seal. Both animate on opening and while idle, interrupt automatic motion on touch and smoothly return to the front after release.
- Preview them in Settings → materialless → Collectible seals. The owner can manually issue each type from a user's badge menu; serials are unique within each series. Authenticity is verified through the signed catalogue; ordinary badges and the supporter seal are preserved.
- The seals appear in profiles, messages, chat headers and the chat list; settings and the drawer display the first available numbered seal. Automatic purchases are not connected.

**Fixes**
- Seal serials now have an inset dark well and shaded/lit inner bevels instead of raised bright text.
- The Plugins screen search icon uses the active icon pack with the normal fallback.

**Build**
- Beta 7 includes all changes from Betas 1–6 and Stable 1.9.3. Android build code 1368; Stable is unchanged.

## 1.9.4-beta.6

**3D supporter seal**
- Redesigned the reverse face: a chocolate flower with a centered engraved number and no duplicate paper plane. Corrected the outline and bevel alignment during rotation.
- The seal makes a full turn when opened. While idle it occasionally reveals the reverse and returns to the front, varying direction, tilt, speed and pauses.
- Touching immediately interrupts automatic rotation. After manual rotation, the seal smoothly returns to the front after a brief delay.
- Added animated stars beside the seal in chats, profiles, chat list, settings, drawer and detail sheet. Particles slow during rotation; effects respect motion and visibility settings.
- The numbered seal stays alongside ordinary emoji status in the chat list. Profiles, chat list and settings refresh the seal when the verified catalogue changes. Authenticity checks and Telegram warning precedence are preserved. Automatic purchases are not connected yet.

**Build**
- Beta 6 includes all changes from Betas 1–5 and Stable 1.9.3. Android build code 1367; Stable is unchanged.

## 1.9.4-beta.5

**Numbered 3D supporter seals**
- Added a branded three-dimensional materialless seal based on the original caramel logo. Drag to rotate it on two axes, with inertia when motion is enabled. Its number is engraved on the back.
- Tapping an official seal in a message, profile or chat header opens a Material sheet with its serial number, support date and details. Preview it in Settings → materialless → Support the project.
- The owner can manually issue numbered seals from a user's badge menu. Official status is verified against the signed catalogue; duplicate numbers are not shown as valid. Ordinary badges remain available. Automatic purchases are not connected yet.

**Fixes**
- Removed an unnecessary forum topic-list refresh on touch-down which could prevent ordinary taps from opening topics. Tap validation during actual row changes remains intact.
- Added the compatible `elyxcore._plugin_engine` module for zwylib 3.2.1 loading and correct hook-owner lookup during regular and Elyx plugin initialization. Permission checks and isolation remain in place.

**Build**
- Beta 5 includes all changes from Betas 1–4 and Stable 1.9.3. Android build code 1366; Stable is unchanged.

## 1.9.4-beta.4

**Profiles, media and appearance**
- Improved collapsed group and channel avatar quality by loading a larger image with the thumbnail as a temporary fallback.
- Removed dark corners from the mini-player. Media viewing and send-preview headers now use separate buttons and a title pill in the shared materialless palette; the selected-item counter no longer overlaps the title.
- The music-player style chooser is a centered dialog with the selected option and a Cancel action.
- Cards and shaped icon backgrounds are consistent within each materialless settings subsection.
- Press feedback for adding contacts or participants is limited to the action pill.

**Round videos and voice messages**
- The M3E wave travels smoothly along the entire elapsed portion of the ring during round-video recording and playback. The remaining track is a muted flat arc; the wave straightens on pause or when motion is restricted.
- The recording send button keeps its normal size and selected shape. Pausing a round video no longer enlarges the button.

**Fixes**
- Group profiles request the correct linked-channel preview; empty or failed responses no longer leave the gray loading placeholders indefinitely.
- Fixed unexpected expansion of Media and Saved tabs during profile updates.
- Disabled plugins can be removed after refreshing the list: the action uses the current registration.
- Improved plugin installation on filesystems that forbid hard links: supported Android 11+ devices use safe atomic publication without overwriting an unrelated file. If unavailable, the report includes the reason. Compatibility and permission checks remain in place.

**Build**
- Beta 4 includes previous Betas 1–3 and Stable 1.9.3. Android build code 1365; Stable is unchanged.

## 1.9.4-beta.1

**Stories and sharing**
- Story progress uses Material 3 Expressive styling: completed segments use the theme accent, upcoming ones are muted, and the active segment is slightly thicker with a smooth wave. The wave straightens on pause and does not advance offscreen or when motion is restricted.
- Story replies use the microphone only, regardless of the previously selected recording mode in chats. Microphone and send-permission checks are retained.
- Copy link is now a wide accent button with an icon from the active pack, sentence-case text and safe internal padding in a full-width bottom panel. Sharing and copying behavior is unchanged.

**Round videos, voice and dictation**
- Locked recording groups delete, a live waveform and timer, pause and send; resume is placed beside the preview player where space allows. Round videos have compact zoom controls, aligned camera actions and a thin themed progress ring.
- The recording and preview trash icon follows the active icon pack, with centered geometry and theme color. Existing deletion animations, trimming, pausing and previews remain intact.
- Dictation and live speech input use compact theme-colored surfaces without excess glow. Controls and language selection adapt to the available field width.

**Confirmation dialogs**
- Contact, profile photo and chat deletion, blocking, logout, clearing local deleted-message history and cancelling forwarding use edge-to-edge Material bottom panels. Side-by-side buttons have equal widths; destructive actions are red.
- Checkboxes, original warnings, additional confirmations and stale account or target checks are preserved.

**Build**
- 1.9.4 Beta 1 includes all changes from 1.9.3 Beta 16; Android build code 1362. Stable is unchanged.

## 1.9.4-beta.2

**Chats and composer**
- Added 15 selectable shapes for send, voice and video-message buttons, with a live preview and the standard option.
- The full-screen text editor can now also be opened when editing a long message that has already been sent. The existing message is edited without sending a duplicate.

**Round videos and recording**
- The familiar recording and dictation interface has been restored. Only the trash icon positioning, the red recording dot and the fit of the paused progress strip were corrected.
- Round-video playback and recording now use a matching Material 3 Expressive progress ring: a moving thematic wave, a subdued remaining track and a straight ring on pause or reduced-motion settings. Original recording and playback controls are unchanged.

**Profiles, calls and sharing**
- Redesigned the group-call exit confirmation and the profile phone, gift and local-name menus as Material bottom sheets.
- Moved the expanded-profile photo counter below the image, away from the top menu.
- Removed the extra dark background behind the Copy link button.

**Build**
- Beta 2 includes Beta 1's story and confirmation-sheet improvements and all prior 1.9.3 Stable changes. Android build code 1363; Stable is unchanged.

## 1.9.4-beta.3

**Round videos and recording**
- The entire circular progress track now carries the same traveling Material 3 Expressive wave, during recording and playback. The elapsed and remaining segments retain their own colors and the existing time and seek behavior.
- The selected composer-button shape now applies to the recording send button too.
- Increased the distance between the red recording dot and the timer.
- The recording/preview trash occupies the attachment slot instead of overlapping the paperclip. After the bin animation, the attachment action grows smoothly from the same position; recording, pause, deletion and send actions are unchanged.

**Fullscreen editor**
- The expand button is recalculated from measured text, including when a long sent message is edited again.
- Closing an ordinary edit with a link preview exits the edit in one step. The preview can still be removed through its own options.
- The fullscreen checkmark commits the original edit in one step instead of returning to a second confirmation. Existing link-preview selection and message identity are preserved.

**Profiles and navigation**
- The profile name, status and badges stay visible and travel smoothly to the left as the avatar expands. The photo counter moves to the right of the name on the same row, with space reserved for long names.
- The drawer icon uses the active icon pack, including packs that replace the three-dot icon.
- The chat-list title pill expands and contracts smoothly when the search field moves to its separate row.
- All profile ID-menu copy-link actions now use the icon from the selected pack.

**Build**
- Beta 3 includes all previous Beta 2 and Stable 1.9.3 changes. Android build code 1364; Stable is unchanged.
