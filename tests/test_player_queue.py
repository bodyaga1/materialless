"""Run the Android player's queue methods against controllable page deliveries."""
import shutil
import subprocess
from pathlib import Path

import pytest

from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'


@pytest.mark.skipif(not shutil.which('javac'), reason='JDK required')
def test_player_queue_pages(tmp_path):
    source = (JAVA / 'org/telegram/messenger/MediaController.java').read_text(encoding='utf-8')
    search = (JAVA / 'org/telegram/ui/FilteredSearchView.java').read_text(encoding='utf-8')
    sheet = (JAVA / 'app/exteraless/player/PlayerQueueSheet.java').read_text(encoding='utf-8')
    harness = (Path(__file__).parent / 'updater/PlayerPagesTest.java').read_text(encoding='utf-8')
    events = source[source.index('if (id == NotificationCenter.musicDidLoad)'):source.index('} else if (id == NotificationCenter.didReceiveNewMessages)')]
    fields = source[source.index('public MessagesController.SavedMusicList currentSavedMusicList;'):source.index('private Runnable setLoadingRunnable')]
    methods = source[source.index('    private void buildShuffledPlayList('):source.index('    public boolean hasNoNextVoiceOrRoundVideoMessage(')]
    for signature in ('private void clearPlaylist(', 'public static class PlaylistGlobalSearchParams',
                      'private static class SavedMusicPlaylistState', 'private boolean saveMusicPlaylistStateIfNeeded(',
                      'private boolean restoreMusicPlaylistState(', 'private boolean traversePlaylist(',
                      'public void playMessageAtIndex(', 'private boolean isSamePlayingMessage('):
        methods += '\n' + java_block(source, signature)
    start = search.index('MediaController.PlaylistGlobalSearchParams params =')
    params = search[start:search.index('return MediaController.getInstance().setPlaylist(', start)]
    scroll = java_block(sheet, 'public void onScrolled(')
    production = harness.replace('// FIELDS', fields).replace('// METHODS', methods).replace('// EVENTS', events + '}')
    production = production.replace('// PARAMS', params).replace('// SCROLL', scroll.replace('@NonNull ', ''))
    file = tmp_path / 'PlayerPagesTest.java'
    file.write_text(production, encoding='utf-8')
    subprocess.run(['javac', '-encoding', 'UTF-8', '-d', str(tmp_path), str(file)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), 'PlayerPagesTest'], check=True)


@pytest.mark.skipif(not shutil.which('javac'), reason='JDK required')
def test_player_lyrics_follow(tmp_path):
    source = (JAVA / 'app/exteraless/player/LyricsView.java').read_text(encoding='utf-8')
    lyrics = (JAVA / 'app/exteraless/player/Lyrics.java').read_text(encoding='utf-8')
    harness = (Path(__file__).parent / 'updater/LyricsFollowTest.java').read_text(encoding='utf-8')
    fields = source[source.index('    private Lyrics lyrics;'):source.index('    public LyricsView(Context')]
    methods = '\n'.join(java_block(source, signature) for signature in (
        'void stopFollowing(', 'protected void onDetachedFromWindow(', 'public void setLyrics(',
        'public void setPosition(', 'private boolean isPlaying(', 'private void scrollToActive(', 'public void onScrollStateChanged('))
    methods = methods.replace('@NonNull ', '').replace('app.exteraless.appearance.MaterialMotion.', 'MaterialMotion.')
    production = harness.replace('// METHODS', fields + methods).replace('// LYRICS',
        java_block(lyrics, 'public final class Lyrics').replace('public final class Lyrics', 'static final class Lyrics'))
    file = tmp_path / 'LyricsFollowTest.java'
    file.write_text(production, encoding='utf-8')
    subprocess.run(['javac', '-encoding', 'UTF-8', '-d', str(tmp_path), str(file)], check=True)
    subprocess.run(['java', '-cp', str(tmp_path), 'LyricsFollowTest'], check=True)
