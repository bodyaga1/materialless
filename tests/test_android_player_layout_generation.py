"""The native player fixture must preserve geometry and not run real playback."""


def test_native_player_fixture_generation(tmp_path, monkeypatch):
    monkeypatch.setenv('ANDROID_HOME', str(tmp_path / 'unused-sdk'))
    from java_source import java_block
    from run_android_formatting import source
    from run_android_player_layout import generate

    generate(tmp_path)
    screen = source('app/exteraless/player/PlayerSheet.java')
    player = java_block(screen, 'private class PlayerLayout extends ViewGroup')
    fixture = (tmp_path / 'PlayerLayoutTest.java').read_text(encoding='utf-8')
    for signature in ('private int gapBefore(', 'private int heightOf(', 'private boolean visible(',
                      'private int lowerHeight(', 'private void placeLower(', 'private void computeColumns(',
                      'private void measureViewport(', 'private void measureRows(', 'private int computeCompact(',
                      'private void computeLandscape(', 'private void compute(', 'protected void onMeasure(',
                      'protected void onLayout('):
        expected = java_block(player, signature)
        expected = expected.replace('PlayerSheet.super.getLeftInset()', 'getLeftInset()')
        expected = expected.replace('PlayerSheet.super.getRightInset()', 'getRightInset()')
        assert expected in fixture, signature
    assert 'titleRow.addView(likeButton, LayoutHelper.createLinear(48, 48, Gravity.CENTER_VERTICAL, 12, 0, 0, 0));' in fixture
    assert 'timeNow.setTextSize(TypedValue.COMPLEX_UNIT_DIP, 13);' in fixture
    assert 'controls = new ControlsRow(context);' in fixture
    assert 'seekBar = new WavySeekBar(context);' in fixture
    for name in ('ControlsRow', 'MorphButton', 'WavySeekBar', 'PlayerIcon', 'Spring'):
        original = source('app/exteraless/player/' + name + '.java')
        generated = (tmp_path / (name + '.java')).read_text(encoding='utf-8')
        # Package/import relocation only: actual production class bodies remain,
        # except the in-memory reduced-motion adapter and annotation removal.
        suffix = original[original.index('public class ' + name):] if 'public class ' + name in original else original[original.index('class ' + name):]
        suffix = suffix.replace('app.exteraless.appearance.MaterialMotion.', 'MaterialMotion.')
        suffix = suffix.replace('@NonNull ', '').replace('@Nullable ', '')
        assert suffix in generated, name
    assert (tmp_path / 'assets/fonts/rmedium.ttf').stat().st_size > 10000
    generated = '\n'.join(path.read_text(encoding='utf-8') for path in tmp_path.glob('*.java'))
    for forbidden in ('MediaController', 'FileLoader', 'UserConfig', 'GitHubUpdater', 'MessagesController',
                      'fetchLyrics(', 'PlayerSheet.super.'):
        assert forbidden not in generated, forbidden
    assert java_block(screen, 'private class PlayerViewport extends ViewGroup').replace('@NonNull ', '') in fixture
    assert fixture.count('setOnClickListener(') == 3
    assert 'p.controls.play.setOnClickListener(v -> attachedClicks[0]++)' in fixture
    assert 'COMPACT REACHABILITY PROTOTYPE' in fixture
    assert 'scroll.scrollTo(0,y)' in fixture
    assert 'canvas.clipRect(0, scrollTop, getWidth(), scrollBottom)' in fixture
    assert 'Android player viewport reachability prototype checks passed' in fixture
    assert 'before.sameAs(after)' in fixture
    assert java_block(screen, 'private boolean onCoverTouch(') in fixture
    assert java_block(screen, 'private void setCoverDrag(') in fixture
    assert fixture.count('setOnTouchListener(') == 1
