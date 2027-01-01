from java_source import java_block
from run_android_crop_area_locked_corners import ROOT, JAVA, generate

def test_native_crop_fixture_source(tmp_path):
    generate(tmp_path)
    source=(JAVA/'org/telegram/ui/Components/Crop/CropAreaView.java').read_text(encoding='utf-8')
    crop=(tmp_path/'CropAreaView.java').read_text(encoding='utf-8')
    assert source[source.index('public class CropAreaView'):]==crop[crop.index('public class CropAreaView'):]
    for signature in ('public boolean onTouchEvent(', 'public void setActualRect(RectF rect)', 'public void updateTouchAreas()', 'public void setIsVideo(', 'public void setGridType('):
        assert java_block(source,signature) in crop
    assert 'import org.telegram' not in crop and 'import androidx.annotation' not in crop
    fixture=(tmp_path/'CropAreaLockedCornersNativeTest.java').read_text(encoding='utf-8')
    dp=java_block((JAVA/'org/telegram/messenger/AndroidUtilities.java').read_text(encoding='utf-8'),'public static int dp(float value)')
    assert dp in fixture and '// EXTRACT_' not in fixture
    for token in ('root.dispatchTouchEvent(event)','MotionEvent.obtain(','MotionEvent.PointerProperties','configuration.densityDpi=dpi','area.setIsVideo(video)','area.setListener(','cases==982','quantized==160','repeat==80','start();'):
        assert token in fixture
    for token in ('startActivitySync','getSharedPreferences','setBitmap(','ContentResolver','http://','https://'):
        assert token not in fixture
    assert {p.name for p in tmp_path.glob('*.java')}=={'CropAreaView.java','CropAreaLockedCornersNativeTest.java'}
