[en.md](https://github.com/user-attachments/files/36231772/en.md)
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
  
## 1.5.9
**Fixed**
- Over-the-air (OTA) updates: the app took the first release in the GitHub response, which is not always the newest, so a fresh version was not found and “up to date” was shown; now the newest release is chosen

## 1.5.0
**Changed**
- Round video recording: the buttons, their plates and the icons on them no longer have fixed colours — they follow the theme now (the light circles take the theme accent, the icons on them its dark tone)
- Round video recording: the flash settings popup is themed

**Fixed**
- Changelog: fresh sections were stuck in a stray copy of the folder and never got into the build, so the log only showed version 1.4.6
- Voice message preview: the paperclip no longer peeks out next to the trash button, and the send button is lifted above the input plate
- Channels: the silent-post bell now sits above the input plate with its own round background instead of peeking from behind the camera button

## 1.4.9
**Fixed**
- Input panel plate: the plate is now always opaque and follows the current theme colour, it no longer shows through while a round video is being recorded

**Changed**
- Round video recording: the once-view button is now the same size as the pause button, and both are light with dark icons
- Round video recording: flash and camera-switch buttons are light circles with dark icons on one shared dark plate
- Round video recording: the active zoom (1×) selector is light with a dark label, the zoom plate is dark
- Round video recording: the timer sits on a dark plate

## 1.4.8
**Changed**
- Round video recording: the pause button has the same size as the flash and camera-switch buttons and sits on their level
- Round video recording: the lock, pause, flash, camera-switch and zoom icons are light
- Round video recording: zoom 1×/2/5 sits on a dark plate with light labels
- Round video recording: once the recording is locked, the timer and “Cancel” each sit on their own small plate

## 1.4.7
**Fixed**
- Input panel plate: the send button now has a circle of the same size as the attach and voice buttons instead of the small native one
- Input panel plate: while recording a round video, the flash and camera-switch buttons sit above the plate instead of under it

**Changed**
- Input panel plate: the flash, camera-switch and pause buttons (lock, “once”) are on dark circles with icons in the panel theme colour, like the attach button

## 1.4.1
**Changed**
- The “materialless settings” icon is light, like exteraless and ayugram: a light cookie on a dark tile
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
