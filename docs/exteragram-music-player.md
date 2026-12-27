# Optional exteraGram-style music player

The player presentation under `com.exteragram.messenger.player` is adapted from
[exteraGram](https://github.com/exteraSquad/exteraGram), commit
`b4d852f48f2734a0bee1a74a0939be621612262a`. Copyright and GPLv3-or-later
notices are retained; see `ADDITIONAL_TERMS.exteragram.md`.
Materialless is a separate project, not endorsed by exteraGram.

The original layout, cover paging, transport buttons, seek wave, queue and
lyrics views use Materialless's existing MediaController, account checks,
saved music/forwarding flows and theme. Existing materialless and classic
players remain selectable. The optional local rhythm background uses a
pass-through PCM tap only for music players created in the exteraGram style;
it does not record, transmit or change the music. Existing artwork and
opt-in lyrics services are reused. Spotify/Yandex canvas, external motion
cover fetching and authentication are deliberately not imported.
