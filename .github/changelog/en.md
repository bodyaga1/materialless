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

## 1.9.5 v1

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

## 1.9.4 v1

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

## 1.9.4 v29

- Long-pressing a chat-list avatar opens a bottom sheet with a live scrollable conversation, square action tiles, and separate open and delete buttons. Previewing does not mark messages as read; native actions and delete confirmation are retained.
- Long-press the seal showcase to collapse it into a compact profile pill. Without Gram, both the showcase and player can be compact; with Gram, one remains expanded.
- Top, bottom and side topic navigation, transitions and the topic list use Material 3 Expressive styling. The community arrow moves smoothly; the header and Join button have been refreshed.
- Fixed main settings card collapse during scrolling. About and Update hero cards now morph their shapes smoothly without a circular backing.
- Support seals feature redesigned claim instructions, native Telegram Stars icons and a donation button linking to @letzlarp. Swipe down on blank space to dismiss the seal preview without interrupting scrolling or rotation.
- Native ordinary and collectible Telegram gift previews have consistent rounded corners, compact artwork and equal-width action menus. Collection creation and renaming use a themed M3E sheet.
- Removed the separate materialless visual NFT feature; native Telegram gifts and numbered seals remain intact.
- Android build code 1390; Stable is unchanged.

## 1.9.4-beta.29

- Long-pressing a chat-list avatar opens a bottom sheet with a live scrollable conversation, square action tiles, and separate open and delete buttons. Previewing does not mark messages as read; native actions and delete confirmation are retained.
- Long-press the seal showcase to collapse it into a compact profile pill. Without Gram, both the showcase and player can be compact; with Gram, one remains expanded.
- Top, bottom and side topic navigation, transitions and the topic list use Material 3 Expressive styling. The community arrow moves smoothly; the header and Join button have been refreshed.
- Fixed main settings card collapse during scrolling. About and Update hero cards now morph their shapes smoothly without a circular backing.
- Support seals feature redesigned claim instructions, native Telegram Stars icons and a donation button linking to @letzlarp. Swipe down on blank space to dismiss the seal preview without interrupting scrolling or rotation.
- Native ordinary and collectible Telegram gift previews have consistent rounded corners, compact artwork and equal-width action menus. Collection creation and renaming use a themed M3E sheet.
- Removed the separate materialless visual NFT feature; native Telegram gifts and numbered seals remain intact.
- Android build code 1390; Stable is unchanged.

## 1.9.4 v28

- The main settings card collapses in two stages: first the avatar, name and background emoji smoothly shrink or fade, then the action row and card background. Scrolling back reverses the sequence; the Settings title stays unchanged. A toggle is available in Appearance and navigation → Motion and transitions.
- Fixed the cropped ghost button in landscape.
- Fixed overlapping story controls, reply field spacing and paid-message price display; existing send checks remain intact.
- Support the project now lists four numbered seals with 3D previews: regular — 15 ⭐, silver — 25 ⭐, gold — 50 ⭐, diamond — 100 ⭐. Gift instructions point to project owner @letzlarp; seals are granted after manual verification.
- Android build code 1389; Stable is unchanged.

## 1.9.4-beta.28

- The main settings card collapses in two stages: first the avatar, name and background emoji smoothly shrink or fade, then the action row and card background. Scrolling back reverses the sequence; the Settings title stays unchanged. A toggle is available in Appearance and navigation → Motion and transitions.
- Fixed the cropped ghost button in landscape.
- Fixed overlapping story controls, reply field spacing and paid-message price display; existing send checks remain intact.
- Support the project now lists four numbered seals with 3D previews: regular — 15 ⭐, silver — 25 ⭐, gold — 50 ⭐, diamond — 100 ⭐. Gift instructions point to project owner @letzlarp; seals are granted after manual verification.
- Android build code 1389; Stable is unchanged.

## 1.9.4 v27

- A full-screen New Year welcome appears on the first eligible entry: themed background, snowfall, side confetti bursts, and the 3D tree growing from a star. The gift button opens the collection without automatically issuing a seal. The owner can replay the preview; motion preferences are respected.
- Fixed a chat-list crash caused by delayed search animations after the header is destroyed. Animation callbacks stop accessing detached views and pending animations are cancelled on fragment destruction; normal search transitions are preserved.
- Android build code 1388; Stable remains unchanged.

## 1.9.4-beta.27

- A full-screen New Year welcome appears on the first eligible entry: themed background, snowfall, side confetti bursts, and the 3D tree growing from a star. The gift button opens the collection without automatically issuing a seal. The owner can replay the preview; motion preferences are respected.
- Fixed a chat-list crash caused by delayed search animations after the header is destroyed. Animation callbacks stop accessing detached views and pending animations are cancelled on fragment destruction; normal search transitions are preserved.
- Android build code 1388; Stable remains unchanged.

## 1.9.4 v26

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

## 1.9.4 v25

**Profile seals**
- Orbiting seals now render above the avatar and name rather than behind them.
- When grabbed, the seal, bubble and particles smoothly grow by 30%, like an NFT gift, and return to normal size on release.
- Free movement, collisions, rebounds, smooth entry and fading during profile collapse and photo expansion remain intact. Empty space does not intercept touches.

- Android build code 1386; Stable remains unchanged. No Worker deployment is required.

## 1.9.4-beta.25

**Profile seals**
- Orbiting seals now render above the avatar and name rather than behind them.
- When grabbed, the seal, bubble and particles smoothly grow by 30%, like an NFT gift, and return to normal size on release.
- Free movement, collisions, rebounds, smooth entry and fading during profile collapse and photo expansion remain intact. Empty space does not intercept touches.

- Android build code 1386; Stable remains unchanged. No Worker deployment is required.

## 1.9.4 v24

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

## 1.9.4 v23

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

## 1.9.4 v22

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

## 1.9.4 v21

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

## 1.9.4 v20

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

## 1.9.4 v19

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

## 1.9.4 v18

**Settings and startup**
- Fixed opening Settings when a seal collection is already cached: the list is populated only after the RecyclerView and header are initialized. FAQ is loaded only when search opens; a dock long-press provides a separate Settings entry.
- Reduced the Material 3 Expressive startup morph indicator and added a circular translucent theme-accent container. The soft glow, seven shapes, and animation settings remain.

**Group calls**
- Aligned the call header controls and broadcast preview back button. The call background is opaque and uniform, with improved active speaker-icon contrast.
- Tapping a participant opens a themed bottom profile card with avatar, seals, biography, and available actions; moderation permissions and volume controls are retained.
- Fixed the add-participant picker: stable header while expanding and scrolling, opaque search and invite-link areas, correct name and avatar spacing, selection, and up-to-date search results. Native audio and video invite actions are preserved.

- Android build code 1379; Stable remains unchanged.

## 1.9.4-beta.18

**Settings and startup**
- Fixed opening Settings when a seal collection is already cached: the list is populated only after the RecyclerView and header are initialized. FAQ is loaded only when search opens; a dock long-press provides a separate Settings entry.
- Reduced the Material 3 Expressive startup morph indicator and added a circular translucent theme-accent container. The soft glow, seven shapes, and animation settings remain.

**Group calls**
- Aligned the call header controls and broadcast preview back button. The call background is opaque and uniform, with improved active speaker-icon contrast.
- Tapping a participant opens a themed bottom profile card with avatar, seals, biography, and available actions; moderation permissions and volume controls are retained.
- Fixed the add-participant picker: stable header while expanding and scrolling, opaque search and invite-link areas, correct name and avatar spacing, selection, and up-to-date search results. Native audio and video invite actions are preserved.

- Android build code 1379; Stable remains unchanged.

## 1.9.4 v17

**Fixes**
- Fixed a crash when opening Downloads and settings: late FAQ and search responses no longer update a missing or recreated list; valid account data is retained for the current screen.
- Removed the checkmark and its reserved space from the selected chat folder. The active fill, unread counts, and folder switching are preserved.
- The Material 3 Expressive startup animation now uses the genuine, larger LoadingIndicator with spring morphing between seven shapes and rotation. The themed glow is preserved, without photos. Classic splash, Off, speed, and system motion restrictions are retained.
- Restored the previous own-profile appearance priority: avatar-derived colors no longer override the native or chosen Local Premium color. Public profile design writes are verified using the same public read other clients use, with actionable error and resync statuses. Sharing remains optional, with a separate Local Premium color and background emoji sync setting.

- Android build code 1378; Stable remains unchanged.

## 1.9.4-beta.17

**Fixes**
- Fixed a crash when opening Downloads and settings: late FAQ and search responses no longer update a missing or recreated list; valid account data is retained for the current screen.
- Removed the checkmark and its reserved space from the selected chat folder. The active fill, unread counts, and folder switching are preserved.
- The Material 3 Expressive startup animation now uses the genuine, larger LoadingIndicator with spring morphing between seven shapes and rotation. The themed glow is preserved, without photos. Classic splash, Off, speed, and system motion restrictions are retained.
- Restored the previous own-profile appearance priority: avatar-derived colors no longer override the native or chosen Local Premium color. Public profile design writes are verified using the same public read other clients use, with actionable error and resync statuses. Sharing remains optional, with a separate Local Premium color and background emoji sync setting.

- Android build code 1378; Stable remains unchanged.

## 1.9.4 v16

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

## 1.9.4 v15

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

## 1.9.4 v14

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

## 1.9.4 v13

**Collectible seals**
- Gift, confirmation, incoming and outgoing offer, and receipt windows now use Material 3 Expressive: cards with artwork, serial and date, a readable Telegram ID field, and separate accept and decline actions.
- Inspect a seal immediately after verified receipt. Fixed the last unpaired collection card collapsing; the seasonal offer remains the first card.
- The three-seal profile limit message uses the new style.

**Chats**
- Avatar long press opens the quick profile when Materialless redesigns are enabled, independently of the selected chat header style. Classic mode retains the standard preview.
- Fluid header-menu animation: the button merges into the growing surface, menu items appear later, and the surface returns to the button on dismissal. Animation preferences and classic mode are preserved.

**Build**
- Beta 13 includes prior betas; Android build code 1374. Stable is unchanged.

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

## 1.9.4 v12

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

## 1.9.4 v11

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

## 1.9.4 v10

**Collectible seals**
- Increased the opening particle burst: stars and snow appear immediately without touch, then continue moving smoothly.
- All visible 3D seals in the showcase continuously play randomized motions; the tree emits snow even when stationary.
- Fixed the collection header and spacing, aligned card buttons and removed redundant checkmarks. Selected seals remain color-highlighted.

**Interface**
- The Add to contacts or Add members card in profiles reacts to pressing without changing its touch area.

**Build**
- Beta 10 includes the previous beta changes. Android build code 1371; Stable is unchanged.

## 1.9.4-beta.10

**Collectible seals**
- Increased the opening particle burst: stars and snow appear immediately without touch, then continue moving smoothly.
- All visible 3D seals in the showcase continuously play randomized motions; the tree emits snow even when stationary.
- Fixed the collection header and spacing, aligned card buttons and removed redundant checkmarks. Selected seals remain color-highlighted.

**Interface**
- The Add to contacts or Add members card in profiles reacts to pressing without changing its touch area.

**Build**
- Beta 10 includes the previous beta changes. Android build code 1371; Stable is unchanged.

## 1.9.4 v9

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

## 1.9.4 v8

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

## 1.9.4 v7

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

## 1.9.4 v6

**3D supporter seal**
- Redesigned the reverse face: a chocolate flower with a centered engraved number and no duplicate paper plane. Corrected the outline and bevel alignment during rotation.
- The seal makes a full turn when opened. While idle it occasionally reveals the reverse and returns to the front, varying direction, tilt, speed and pauses.
- Touching immediately interrupts automatic rotation. After manual rotation, the seal smoothly returns to the front after a brief delay.
- Added animated stars beside the seal in chats, profiles, chat list, settings, drawer and detail sheet. Particles slow during rotation; effects respect motion and visibility settings.
- The numbered seal stays alongside ordinary emoji status in the chat list. Profiles, chat list and settings refresh the seal when the verified catalogue changes. Authenticity checks and Telegram warning precedence are preserved. Automatic purchases are not connected yet.

**Build**
- Beta 6 includes all changes from Betas 1–5 and Stable 1.9.3. Android build code 1367; Stable is unchanged.

## 1.9.4-beta.6

**3D supporter seal**
- Redesigned the reverse face: a chocolate flower with a centered engraved number and no duplicate paper plane. Corrected the outline and bevel alignment during rotation.
- The seal makes a full turn when opened. While idle it occasionally reveals the reverse and returns to the front, varying direction, tilt, speed and pauses.
- Touching immediately interrupts automatic rotation. After manual rotation, the seal smoothly returns to the front after a brief delay.
- Added animated stars beside the seal in chats, profiles, chat list, settings, drawer and detail sheet. Particles slow during rotation; effects respect motion and visibility settings.
- The numbered seal stays alongside ordinary emoji status in the chat list. Profiles, chat list and settings refresh the seal when the verified catalogue changes. Authenticity checks and Telegram warning precedence are preserved. Automatic purchases are not connected yet.

**Build**
- Beta 6 includes all changes from Betas 1–5 and Stable 1.9.3. Android build code 1367; Stable is unchanged.

## 1.9.4 v5

**Numbered 3D supporter seals**
- Added a branded three-dimensional materialless seal based on the original caramel logo. Drag to rotate it on two axes, with inertia when motion is enabled. Its number is engraved on the back.
- Tapping an official seal in a message, profile or chat header opens a Material sheet with its serial number, support date and details. Preview it in Settings → materialless → Support the project.
- The owner can manually issue numbered seals from a user's badge menu. Official status is verified against the signed catalogue; duplicate numbers are not shown as valid. Ordinary badges remain available. Automatic purchases are not connected yet.

**Fixes**
- Removed an unnecessary forum topic-list refresh on touch-down which could prevent ordinary taps from opening topics. Tap validation during actual row changes remains intact.
- Added the compatible `elyxcore._plugin_engine` module for zwylib 3.2.1 loading and correct hook-owner lookup during regular and Elyx plugin initialization. Permission checks and isolation remain in place.

**Build**
- Beta 5 includes all changes from Betas 1–4 and Stable 1.9.3. Android build code 1366; Stable is unchanged.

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

## 1.9.4 v4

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

## 1.8.3 v7

**Interface**
- Profile actions fade in near the end of the opening animation. The title background fades smoothly while scrolling.
- Aligned the chat picker's header controls. Contact sorting moved to the left, and Settings search moved above the bottom navigation bar.
- The chat header and composer gained blur that fades at the edges.

**Icons and media**
- Swipe to preview app icons. Previews and thumbnails have rounded corners, and the confirmation button is labeled “Apply.”
- Updated photo and video send colors. “Edit” and “Replace” share a pill with two separate buttons.

## 1.8.3 v8

**Photos and videos**
- The editing toolbar and Send button now line up. The caption, cover picker, and preview tools share a consistent palette. When editing a sent photo or video, “Edit” and “Replace” sit in a single segmented pill.

**Chats and profiles**
- Chat translation and language settings share one pill. The spacing below the pinned message matches the spacing above it.
- In group and channel profiles, Edit moved from the header to a tile to the left of Report when both actions are available.
- Blur behind the chat header and composer is stronger and fades more gradually into the conversation.

**Appearance**
- The “Materialless redesigns” switch in Appearance and navigation restores the classic exteraless look while keeping your appearance preferences.

## 1.8.4 v2

**Profiles and settings**
- The area behind the top buttons stays clear when you scroll past the profile card.
- About and Changelog have transparent headers with title pills that match Update.

**Builds**
- Pull requests run regression tests and build when Android XML changes.
- Rerunning publication resumes a draft or skips a finished release.

## 1.8.4 v3

**Headers**
- After the profile card collapses, tiles scroll behind the toolbar and stay visible between its controls. Update and Changelog behave the same way.
- Update and Changelog respect the “Blur behind the header” setting.

## 1.8.4 v4

**Chats and menus**
- The search result count is back in the middle of the bar. “As list” sits on the right, and the bar matches the header buttons in height.
- The voice and round-video player lines up with the pinned message card and uses the same spacing.
- Grouped header buttons have no outline. Popup menus align with their buttons and use thin separators between rows.

## 1.8.5 v2

**Chats and profiles**
- Connecting, Updating, and Waiting for network use the same title pill as the chat list.
- Reduced the gap between the latest message and the materialless composer. The last-seen status is centered in collapsed user profiles.

**Reactions and bot commands**
- The quick reaction row matches the message menu width. It shows up to five reactions, and the arrow opens the full list of available reactions.
- The bot command menu and slash-command suggestions use a solid background and align with the outer buttons of the materialless composer.

## 1.8.5 v3

**Chat list and profiles**
- The header, search pill, folders, and first chat use consistent spacing with the search pill expanded or collapsed. The search pill has one fully rounded surface.
- The main profile card recalculates its height when music or a balance arrives after opening.

**Messages and badges**
- In channel direct messages, the edit confirmation button lines up with the composer. The paperclip opens the media editor when the message allows it.
- The quick reaction row uses the Telegram or active icon pack chevron and has balanced padding with no tail. Narrow menus show up to four reactions.
- The new badge sheet combines the emoji grid, preview, and optional caption with an Apply button.

## 1.8.5 v4

- Settings screens with a single back button use the same symmetrical title pill. Content scrolls under the header and the fading backdrop respects the header blur setting.
- Button menus expand from the button edge and hide their source while open.
- The font screen drops the shared backing surface and fixes Choose font and Apply to the bottom edge.
- Badge issuance has a new sheet with a larger preview, the recipient name and a separate caption field. Existing badge actions also open in a sheet.
- App icon previews follow the drag and settle into place. The thumbnail strip scrolls to the selected icon.

## 1.8.5 v5

- Added an optional profile layout with a centered avatar and the name below it.
- Global search matches the chat picker. The chat list stays in place when you long-press a chat.
- The composer hint and typed text use the app’s selected font.
- Redesigned the badge management screen.

## 1.8.5 v6

- The centered profile has a larger avatar with more space above it. The name and status sit lower, and the action buttons are closer to the status.

## 1.8.6 v1

- Add Contact, Block, and Close share a pill in the chat and its preview. The business bot controls also share a single background.
- Centered the country, registration, and common groups details. The auto-delete timer is aligned with the avatar.
- The Badges screen follows the active theme and displays its title in the top pill.
- Contacts gained quick-action tiles and an alphabetical index showing how many contacts each letter contains.

## 1.8.6 v2

- Pinned gifts orbit the centered profile avatar. Drag or throw them to push other gifts around.
- Aligned the level badge with the avatar edge. The Message and Call buttons have rounded outer corners and tighter inner corners.
- Profiles show available stories from current data and keep cached posts visible during refresh.
- Removed the extra alphabet strip from Contacts. Settings cards use a wider range of theme colors.
- The composer hint and typed text align with the center of the sticker button.

## 1.8.6 v3

- Search moved to the Settings header and About to the Accounts menu. Settings supports centered avatars and more icon background shapes.
- Profiles gained an avatar outline and a configurable shortcut. The primary action buttons are round again.

## 1.8.6 v4

- AyuGram can share your Local Premium profile color, background emoji, and badge with other materialless users.
- Bot profiles group invitation actions and put the owner’s Edit tile next to Stop. The invitation and chat pickers use the materialless header.
- Storage tabs use the chat folder style. The media picker has a back-button pill and a single background behind the caption and send controls.

## 1.8.6 v5

- Centered the album title and styled the gallery menu and caption composer. Restyled the move-caption button in the media preview.
- Added the Local Premium sharing switch to Additional settings.
- Both password actions stay visible in the bottom corners as the keyboard opens. App icon swipes transition more smoothly.
- Increased the label size for single actions at the bottom of chats.

## 1.8.6 v6

- Chats scroll under the header in the group and channel picker. Grouped action buttons have tighter spacing and line up with the edge.
- Deleted messages use the materialless header. The reply hint for channel messages fits in its pill.
- Updated the Premium hint background, dismiss icons, contact action spacing, and translation label alignment.

## 1.8.7 v1

- Added materialless decorative gift collections, with unlimited free copies and support for using a public Telegram gift as artwork.
- Gifts can be worn next to your name in your profile and chat header or given to another user by Telegram ID.
- The shop has points and numbered limited editions.

## 1.8.7 v2

- materialless decorations and new editions use the model, backdrop, and pattern of a public Telegram gift.
- The client owner can grant points and issue limited decorations through the bot.

## 1.8.7 v3

- Gift decorations with original artwork are visible in materialless. Limited editions use client points and the bot issues materialless decorations.

## 1.8.7 v4

- After choosing a recipient in the normal gift menu, you can open the free materialless catalog using Telegram's gift cards.
- Visual gifts appear in materialless profile collections and private chats, with animated artwork and confetti.

## 1.8.8 v1
- Profile icons use more varied shapes and colors, and the add-contact icon keeps its proportions.
- Links render in the Links tab, and shared media sections have a title background again.
- Settings links scroll to the requested row and highlight it after navigation.
- Edited and deleted message icons follow the active icon pack.
- Built-in Floating Dock adds gradient contrast, floating button merge animation, and drag selection in long-press menus.

## 1.8.8 v2
- Integrated the complete Floating Dock Studio with all settings pages, an interactive preview, styles, history, and configuration sharing.
- Redesigned the restricted access screen and added more expressive profile icon shapes.
- The profile menu uses the active icon pack for the saved deletions and edits entries.
- The profile title keeps its background while scrolling media tabs. Links and first-open common group loading have been improved.
- Pinned messages use a single background in chat previews.
- The gift recipient picker now has backgrounds behind its title and header buttons.

## 1.8.8 v3
- materialless settings cards use tinted surfaces and the shaped icon backgrounds from profiles.
- Profile actions and grouped rows use a flat background, with more Material 3 Expressive icon shapes.
- Removed About from the Accounts menu.

## 1.8.8 v4
- Premium emoji packs appear in the reaction picker tabs again. Restyled the emoji, GIF, stickers, and settings bar.
- The gallery send button stays within its bounds. The overflow button gains a background when the gallery is fully expanded.
- Main tabs and screens open with a slight spring. Media transfer progress follows the button edge.

## 1.8.8 v5
- Screen and main tab transitions slow down more smoothly and settle with a subtle spring.
- Added a Navigation spring switch under Appearance and navigation.

## 1.8.9 v1
- Main tabs use a spring slide with a fade for the outgoing screen.
- The Settings profile card shows the profile background color, emoji pattern, and Premium status.
- materialless settings links open without an exteraless channel preview.
- The wavy Material 3 Expressive transfer indicator follows the button edge.
- Profile gifts grow when pressed and use translucent backgrounds.
- Long-press profile rows to reorder them. The order is saved per profile.

## 1.8.9 v2
- The dock hides immediately when opening Saved Messages. Tabs slide and fade with smooth easing.
- Chat selection buttons align with the chat card edges. The Add Contact and Block panel has equal side spacing and a centered divider.
- The gift screen has a redesigned back button and Stars balance pill.
- Settings use short https://materialless/materialless links. Copying a link adds the @oppochatt channel for its preview. Previously shared links still open.
- Added support for Local Premium reactions in regular private chats between linked accounts.

## 1.8.9 v3
- The gallery send button aligns with the caption field and moves with it.
- Interface taps have light haptic feedback and respect Android haptic preferences.
- Sections appear with a short, vertical transition. Saved Messages opens above the dock like a regular chat.
- Interface fonts have a weight slider with a live preview and a saved value per family.
- Profile rows for users, groups and channels use their standard order.

## 1.8.9 v4
- Settings use colorful shaped icon backgrounds. Materialless tiles press inward and highlight along their outlines.
- The group creation screen has a redesigned header, search field, contact cards, and Next button.
- List animation sliders are larger and can also be adjusted with minus and plus buttons.
- Screen transitions have four presets, playback preview, duration, and travel controls.
- Fixed a crash when opening Screen transitions.
- Local Premium has its own settings page. Enabling it connects profile appearance sharing and premium reactions in private materialless chats.
- Badge administration is restricted to the catalogue owner.

## 1.8.9 v5
- Chat, Saved Messages, and chat-selection header controls share consistent edges. The chat-list title moves smoothly when the downloads button appears.
- Chat selection keeps the list anchored. Pinned messages leave room for the empty menu slot on the right.
- Selected files and photos can be downloaded from the chat. The wavy progress indicator fits inside the download row.
- Profile action cards are back, and story outlines follow the shape of the avatar.
- Call screens and broadcast selection use colors from the active theme and slowly rotating background shapes.
- Materialless settings search opens full-screen. The in-chat badge picker loads animated emoji and pack tabs.

## 1.9.0 v1
- Added rounded backgrounds to profile details and personal channels.
- Redesigned call screens, participant cards and broadcast source selection with larger controls.
- Reduced the label size for single actions below chats.
- Fixed clipping of the Material 3 wave in Downloads.

## 1.9.0 v2
- Calls, encryption details, reactions and the message field now follow the app theme.
- Aligned controls and emoji, rounded the participant list and fixed the broadcast button layout.
- Updated the call link sheet and both sizes of the participant picker.

## 1.9.0 v3
- Aligned call headers, participant microphones and audio device icons.
- Moved the broadcast action into its own row below the video sources.
- Refined participant picker cards and headers and animated the waiting wave.

## 1.9.0 v4
- Moved the AI button into its own slot in the media edit panel so it no longer overlaps the Edit and Replace buttons.
- Aligned the edit panel with the composer pill and collapse button labels to icons on narrow screens. The AI button returns to the composer after leaving edit mode.

## 1.9.0 v5
- Fixed the download speed boost slider in Network and downloads: Fast and Ultra can now be selected by tap or drag and are saved.

## 1.9.0 v6
- Added an opaque themed background to the chat mini-player so messages no longer show through it.
- The mini-player now applies appearance settings for shape, cover, colors, compact mode, artist visibility and buttons.

## 1.9.0 v7
- Redesigned the account switcher in the bottom navigation, aligning avatars, icons and labels.
- The active account has an accent ring and highlighted row. The menu anchors to the Profile button, and Add Account fits on one line.

## 1.9.0 v8
- Stable and beta releases are now published separately.

## 1.9.0 v9
- Fixed the Select Range action in message selection: it no longer turns into Reply when only one message is selected.
- An explanatory hint appears when the action is unavailable, rather than performing a different action.

## 1.9.0 v10
- Fixed the layout of the Beta badge beside the version number in the changelog.

## 1.9.0 v11
- Added a first-launch screen for choosing the client's appearance and settings.
- Plugins from another client can be imported in a disabled state and enabled manually after review.
- After signing in, settings can be restored from your Telegram cloud backup.

## 1.9.1 v1
- Updates are split into Stable and Beta channels: update settings now include a “Get beta updates” switch.
- Beta builds are published as pre-releases, show a Beta badge in the changelog, and are excluded from the stable channel while the switch is off.
- The Select Range button no longer falls back to Reply and shows a hint when a range cannot be selected yet.

## 1.9.2 v1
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

## 1.9.3 v2
**First launch**
- Polished setup when returning from file pickers, rotating the screen or resuming after Android recreates it. Import progress and interrupted-file results are clearer, and migrating plugins still does not enable them automatically.
- Previewing a font does not replace the active font. Theme, card and font choices are applied when saved, with existing settings preserved when you cancel.

**Backups and plugins**
- Local backup files are checked and prepared before applying changes. Restore stays tied to the account that started it, and interrupted or partial restores are reported more clearly.
- Cloud backup work no longer blocks the settings screen while preparing or reading the backup. The client checks the selected account throughout an operation.
- Plugin and settings archives are checked before files are imported, and partial imports can be inspected before retrying.

**Settings and updates**
- Reordering the main menu keeps hidden entries in place. Resetting the menu order requires confirmation.
- Revision notes for 1.9.0 v7–v11 now have Russian and English text. New Beta release notes describe the changes since the previous published build instead of repeating its full history.

## 1.9.3-beta.5
- Changelog tabs now label beta builds as v3, v4, and so on. The version number and update channel remain unchanged.

## 1.9.3-beta.6
- Profile and channel photo, name, username, ID and badge menus now use grouped Material 3 Expressive actions with separate destructive rows.
- The country list scrolls behind the sign-in header while individual button and search surfaces remain visible.
- The cloud password screen uses Telegram’s original animation without the shield or colored tile.
- The gallery scroll handle follows the theme palette. Its menu button aligns with the back button.
- Pending sign-in warnings are recovered from device sessions when the original update was missed.
- Fixed a first-launch preview crash caused by a translucent color in contrast calculations.

## 1.9.2 v2
- Refined recovery sheets, story controls and settings links. Linked settings cards draw their highlight above the content.
- Preserved previous Beta changes while merging the interface fixes.

## 1.9.3 v1
- Combined first-launch, backup, plugin, chat and interface fixes.
- Beta includes previously published fixes. Branch history, APK identity and release assets are checked before publication.
- Fixed GitHub draft identity checks during Beta publication.

## 1.9.3 v3
- Redesigned profile and channel photo, name, username, ID and badge action menus.
- The country list scrolls behind the header buttons. The cloud password screen uses Telegram’s original animation.
- Fixed gallery scroll handle colors, menu button alignment and the first-launch preview crash.
- Pending sign-in warnings are recovered from device sessions.

## 1.9.3 v4
- Increased the Android build code to 1351 so Beta can update the previous build.

## 1.9.3 v5
- Fixed revision tab ordering and removed duplicate Beta entries when source revision history is available. Added Russian and English descriptions for previous revisions.
- Replaced triangular icon surfaces with a soft asymmetric shape. The top icons in Updates and About now morph smoothly.
- Checking for updates changes the shape during the check, then shows an available update or returns to the idle shape.
- Beta switch labels keep their position. Sign-in header buttons use the same spacing as Proxy Settings.
- Read notifications are cleared even when in-app notification banners are enabled.
- The media selection toolbar starts with an album download action, including files that are not cached yet.

## 1.9.3-beta.7
- Fixed revision tab ordering and removed duplicate Beta entries when source revision history is available. Added Russian and English descriptions for previous revisions.
- Replaced triangular icon surfaces with a soft asymmetric shape. The top icons in Updates and About now morph smoothly.
- Checking for updates changes the shape during the check, then shows an available update or returns to the idle shape.
- Beta switch labels keep their position. Sign-in header buttons use the same spacing as Proxy Settings.
- Read notifications are cleared even when in-app notification banners are enabled.
- The media selection toolbar starts with an album download action, including files that are not cached yet.

## 1.7.7 v4
**Build changes**
- Fixed zoom, camera switching and video-message sending.

## 1.7.7 v3
**Build changes**
- Updated the Material You profile, dock editor and chat actions.

## 1.7.7 v2
**Build changes**
- Fixed CameraX settings and Material You previews.

## 1.7.6 v12
**Build changes**
- Fixed Material profiles, chat input, forwarding, settings and the player.

## 1.7.6 v11
**Build changes**
- Restored APK publication for in-app updates.

## 1.6.9 v6
**Build changes**
- Updated google-services.json for notification checks.

## 1.6.9 v5
**Build changes**
- Updated MessagesController.java for notification checks.

## 1.6.9 v4
**Build changes**
- Updated PushListenerController.java for notification checks.

## 1.6.9 v3
**Build changes**
- Updated MessagesController.java for notification checks.

## 1.6.9 v2
**Build changes**
- Updated PushListenerController.java for notification checks.

## 1.6.9 v1
**Build changes**
- Updated build configuration for behavior checks.

## 1.6.8 v4
**Build changes**
- Updated MessagesController.java for behavior checks.

## 1.6.8 v3
**Build changes**
- Checked notifications.

## 1.6.8 v2
**Build changes**
- Checked notifications.

## 1.5.3 v3
**Build changes**
- Checked backdrop blur.

## 1.9.3 v6
- Redesigned channel creation and new contact forms with tonal fields, grouped first and last names, a separate photo card and the client’s standard sync switch.
- Fixed gallery menu positioning. The status inset is no longer counted twice, and alignment is preserved during keyboard movement.
- Added 15 missing shapes from the supplied SVG, including the arch, tilted pill, slant, sun, clovers, burst, flower, heart, gem, fan, bun and ghost. Original contours, rotation and rounded strokes are preserved. Removed the previous asymmetric shape.
- Restored the full smooth reveal of the reaction menu instead of opening it almost fully expanded. Interrupted animations and disabled motion are respected.

## 1.9.3-beta.8
- Redesigned channel creation and new contact forms with tonal fields, grouped first and last names, a separate photo card and the client’s standard sync switch.
- Fixed gallery menu positioning. The status inset is no longer counted twice, and alignment is preserved during keyboard movement.
- Added 15 missing shapes from the supplied SVG, including the arch, tilted pill, slant, sun, clovers, burst, flower, heart, gem, fan, bun and ghost. Original contours, rotation and rounded strokes are preserved. Removed the previous asymmetric shape.
- Restored the full smooth reveal of the reaction menu instead of opening it almost fully expanded. Interrupted animations and disabled motion are respected.


## 1.9.3 v7
- Reworked new-contact and channel-creation forms to match the references: separate outlined fields, a rounded contact sheet and a compact photo button. The channel header now follows the client’s shared header style.
- Restored the standard Telegram animation on email and account-recovery screens instead of the envelope badge.
- The update status card keeps the same height while checking, switching channels, showing errors or displaying an available release. Toggling beta updates no longer shifts the settings below it.
- Fixed missing gradient backgrounds behind long messages underneath the transparent header and input panel when opening the message action menu.

## 1.9.3-beta.9
- Reworked new-contact and channel-creation forms to match the references: separate outlined fields, a rounded contact sheet and a compact photo button. The channel header now follows the client’s shared header style.
- Restored the standard Telegram animation on email and account-recovery screens instead of the envelope badge.
- The update status card keeps the same height while checking, switching channels, showing errors or displaying an available release. Toggling beta updates no longer shifts the settings below it.
- Fixed missing gradient backgrounds behind long messages underneath the transparent header and input panel when opening the message action menu.


## 1.9.3 v8
- Equalized the new-contact card gaps to 10 dp, matching the first-name/last-name gap. An empty phone hint no longer reserves space; useful phone-status messages remain visible.
- Channel creation now has a separate confirmation-button surface and a header background matching the page. Removed input underlines and made the description the same height as the channel name.
- Chat-list titles center without reserving space for a hidden Premium star or an inactive ghost status.
- Removed the tilted oval and fan silhouettes and filled the clover’s central gap. Update badges switch faster between cookie and sun shapes, rotate while idle and use distinct outlines for version details. About uses a single rotating cookie outline.
- Added All to the changelog to show every update for the selected version. Horizontal swipes in both directions switch revisions without closing the screen; the header arrow and bottom button close it.

## 1.9.3-beta.10
- Equalized the new-contact card gaps to 10 dp, matching the first-name/last-name gap. An empty phone hint no longer reserves space; useful phone-status messages remain visible.
- Channel creation now has a separate confirmation-button surface and a header background matching the page. Removed input underlines and made the description the same height as the channel name.
- Chat-list titles center without reserving space for a hidden Premium star or an inactive ghost status.
- Removed the tilted oval and fan silhouettes and filled the clover’s central gap. Update badges switch faster between cookie and sun shapes, rotate while idle and use distinct outlines for version details. About uses a single rotating cookie outline.
- Added All to the changelog to show every update for the selected version. Horizontal swipes in both directions switch revisions without closing the screen; the header arrow and bottom button close it.

## 1.9.3 v9
- Long-press and drag your portrait in your own profile or the settings header to choose left, center, or right. The drop zones use theme colors, with haptic feedback and spring motion when enabled.
- Titles, status and controls adapt to the selected position. The preference is shared by profiles and the settings header, persists across launches, and can be restored with cloud settings.
- Appearance settings now offer a position picker with a live preview. Existing centered or side layouts are preserved on update.

## 1.9.3-beta.11
- Long-press and drag your portrait in your own profile or the settings header to choose left, center, or right. The drop zones use theme colors, with haptic feedback and spring motion when enabled.
- Titles, status and controls adapt to the selected position. The preference is shared by profiles and the settings header, persists across launches, and can be restored with cloud settings.
- Appearance settings now offer a position picker with a live preview. Existing centered or side layouts are preserved on update.

## 1.9.3 v10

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

## 1.9.3 v11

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

## 1.9.3 v12

**Profile Studio**
- Profile Studio is now a full-screen Material 3 Expressive editor with a live profile preview and four tabs: Avatar, Cover, Colors, and Layout.
- The Avatar tab combines all 40 shapes, single and double frames, custom outline color and thickness, and cropping for your own photo. Drag the avatar in the preview to change its placement.
- Other profiles can have individual avatar shapes and frames or inherit the shared appearance. Your own avatar appearance remains in sync with the Settings header.
- Browse presets and copy or import a short style code, including previously saved codes. Changes remain draft-only until Done; cancelling keeps the previous appearance.

**Settings**
- Removed the thin legacy dividers drawn over Material cards, retaining their spacing and corner shapes and the compact-list divider preferences.

**Build**
- Beta 14 includes the changes from Beta 13; Android build code 1359.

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

## 1.9.3 v13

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

## 1.9.3 v14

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

## 1.9.4 v2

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

## 1.9.4 v3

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
