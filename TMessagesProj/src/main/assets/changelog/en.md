[en.md](https://github.com/user-attachments/files/36258876/en.md)
[en.md](https://github.com/user-attachments/files/36256154/en.md)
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
