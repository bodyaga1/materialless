"""Verify the display text from the actual queue-row duration binding."""
from pathlib import Path
import shutil
import subprocess

import pytest

from java_source import java_block

JAVA = Path(__file__).resolve().parents[1] / 'TMessagesProj/src/main/java'


def test_queue_duration_uses_consistent_media_timestamp(tmp_path):
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    queue = (JAVA / 'app/exteraless/player/PlayerQueueSheet.java').read_text(encoding='utf-8')
    player = (JAVA / 'app/exteraless/player/PlayerSheet.java').read_text(encoding='utf-8')
    utilities = (JAVA / 'org/telegram/messenger/AndroidUtilities.java').read_text(encoding='utf-8')
    bind = java_block(queue, 'void bind(MessageObject mo)')
    format_time = java_block(player, 'private static String formatTime(int seconds)')
    common = '\n'.join(java_block(utilities, signature) for signature in (
        'public static String formatShortDuration(int duration)',
        'public static String formatDuration(int duration, boolean isLong)',
        'public static String formatDuration(int duration, boolean isLong, boolean noSecondsIfHours)',
    ))
    source = '''import java.util.Locale;
public class QueueDurationProbe {
    static final class Label {
        String text;
        void setText(String value) { text = value; }
    }
    static final class MessageObject {
        final double seconds;
        MessageObject(double seconds) { this.seconds = seconds; }
        double getDuration() { return seconds; }
        String getMusicTitle() { return "Long audio"; }
        String getMusicAuthor() { return "Artist"; }
    }
    static final class Cover {
        void setMessage(MessageObject message) {}
    }
    static final class Row {
        MessageObject message;
        final Cover cover = new Cover();
        final Label title = new Label(), artist = new Label(), duration = new Label();
        void updateState() {}
        BIND
    }
    static final class AndroidUtilities {
        COMMON
    }
    FORMAT_TIME
    public static void main(String[] args) {
        Locale original = Locale.getDefault();
        try {
            double[] seconds = {0, 0.49, 0.5, 59.49, 59.5, 3599.49, 3599.5, 3600, 3723, 86400};
            String[] expected = {"0:00", "0:00", "0:01", "0:59", "1:00", "59:59", "1:00:00", "1:00:00", "1:02:03", "24:00:00"};
            Row row = new Row();
            for (Locale locale : new Locale[]{Locale.US, Locale.forLanguageTag("ru-RU"), Locale.forLanguageTag("ar-EG")}) {
                Locale.setDefault(locale);
                for (int i = 0; i < seconds.length; i++) {
                    row.bind(new MessageObject(seconds[i]));
                    String text = row.duration.text;
                    if (!expected[i].equals(text)) {
                        throw new AssertionError(locale + " " + seconds[i] + "s: expected " + expected[i] + "; got " + text);
                    }
                    if (!formatTime((int) Math.round(seconds[i])).equals(text)) {
                        throw new AssertionError("Queue and main player disagree for " + seconds[i] + "s");
                    }
                    if (!"Long audio".equals(row.title.text) || !"Artist".equals(row.artist.text)) {
                        throw new AssertionError("Track title or artist changed while binding");
                    }
                }
            }
        } finally {
            Locale.setDefault(original);
        }
    }
}'''.replace('BIND', bind).replace('COMMON', common).replace('FORMAT_TIME', format_time)
    probe = tmp_path / 'QueueDurationProbe.java'
    probe.write_text(source, encoding='utf-8')
    subprocess.run(['javac', '-encoding', 'UTF-8', '-d', str(tmp_path), str(probe)], check=True, timeout=30)
    subprocess.run(['java', '-cp', str(tmp_path), 'QueueDurationProbe'], check=True, timeout=30)


def test_long_timestamp_reserves_title_width_without_changing_normal_rows(tmp_path):
    if not shutil.which('javac') or not shutil.which('java'):
        pytest.skip('JDK required')
    queue = (JAVA / 'app/exteraless/player/PlayerQueueSheet.java').read_text(encoding='utf-8')
    row = java_block(queue, 'private class Row extends FrameLayout')
    constructor = java_block(row, 'Row(Context context)')
    geometry = '\n'.join(line for line in constructor.splitlines()
                         if 'setPadding(' in line or 'addView(texts,' in line or 'addView(duration,' in line)
    measure = (java_block(row, 'protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec)')
               if 'protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec)' in row else '')
    source = '''public class QueueDurationWidthProbe {
    static int dp(int value) { return value; }
    static class Gravity {
        static final int LEFT=3, RIGHT=5, CENTER_VERTICAL=16;
    }
    static class View {
        static final int VISIBLE=0, GONE=8;
        int visibility=VISIBLE;
        FrameLayout.LayoutParams params;
        int left, right, measuredWidth;
        int getVisibility() { return visibility; }
        FrameLayout.LayoutParams getLayoutParams() { return params; }
    }
    static class LinearLayout extends View {}
    static class Paint {
        float width;
        float measureText(String value) { return width; }
    }
    static class TextView extends View {
        final Paint paint = new Paint();
        String text = "100:00:00";
        int paddingLeft, paddingRight;
        String getText() { return text; }
        Paint getPaint() { return paint; }
        int getCompoundPaddingLeft() { return paddingLeft; }
        int getCompoundPaddingRight() { return paddingRight; }
    }
    static class LayoutHelper {
        static final int MATCH_PARENT=-1, WRAP_CONTENT=-2;
        static FrameLayout.LayoutParams createFrame(int width, int height, int gravity, int l, int t, int r, int b) {
            FrameLayout.LayoutParams p = new FrameLayout.LayoutParams();
            p.width=width; p.gravity=gravity; p.leftMargin=l; p.rightMargin=r;
            return p;
        }
    }
    static class FrameLayout extends View {
        static class LayoutParams {
            int width, gravity, leftMargin, rightMargin;
        }
        View[] children = new View[2];
        int count, paddingLeft, paddingRight;
        void setPadding(int left, int top, int right, int bottom) {
            paddingLeft=left; paddingRight=right;
        }
        void addView(View view, LayoutParams params) { view.params=params; children[count++]=view; }
        // Model the relevant FrameLayout EXACTLY-width measuring rules and gravity placement:
        // MATCH_PARENT subtracts child margins and parent padding, WRAP_CONTENT is bounded by the same space.
        protected void onMeasure(int widthMeasureSpec, int heightMeasureSpec) {
            int contentWidth = Math.max(0, widthMeasureSpec-paddingLeft-paddingRight);
            for (View view : children) {
                if (view.visibility==GONE) continue;
                LayoutParams p=view.params;
                int available=Math.max(0, contentWidth-p.leftMargin-p.rightMargin);
                int desired = view instanceof TextView text
                    ? (int)Math.ceil(text.paint.width)+text.paddingLeft+text.paddingRight : available;
                view.measuredWidth = p.width==LayoutHelper.MATCH_PARENT ? available : Math.min(available, desired);
                view.left=(p.gravity & 7)==Gravity.RIGHT
                    ? widthMeasureSpec-paddingRight-p.rightMargin-view.measuredWidth : paddingLeft+p.leftMargin;
                view.right=view.left+view.measuredWidth;
            }
        }
    }
    static class Row extends FrameLayout {
        final LinearLayout texts = new LinearLayout();
        final TextView duration = new TextView();
        Row() { GEOMETRY }
        MEASURE
    }
    static void check(boolean value, String what) { if (!value) throw new AssertionError(what); }
    public static void main(String[] args) {
        Row row=new Row();
        row.duration.paint.width=42.83f; // 1:00:00, Roboto Regular measured at 13dp
        row.onMeasure(320,72);
        check(row.texts.params.rightMargin==88,"ordinary width changed");
        check(row.texts.right<=row.duration.left,"ordinary labels overlap");
        row.duration.paint.width=57.44f; // 100:00:00, same font and size
        row.onMeasure(320,72);
        check(row.texts.right<=row.duration.left,"long duration overlaps title");
        check(row.texts.measuredWidth>0,"long duration hid title");
        row.duration.paddingLeft=2; row.duration.paddingRight=3;
        row.onMeasure(320,72);
        check(row.texts.right<=row.duration.left,"compound padding overlaps title");
        row.duration.visibility=View.GONE;
        row.onMeasure(320,72);
        check(row.texts.params.rightMargin==88,"current row failed to restore title width");
        row.duration.visibility=View.VISIBLE; row.duration.paint.width=32.38f;
        row.onMeasure(320,72);
        check(row.texts.params.rightMargin==88,"rebound short row retained stale margin");
        row.duration.paint.width=80f;
        row.onMeasure(160,72);
        check(row.texts.measuredWidth>=0,"compact width became negative");
        check(row.texts.measuredWidth==0 || row.texts.right<=row.duration.left,"compact labels overlap");
    }
}'''.replace('GEOMETRY', geometry).replace('MEASURE', measure)
    probe=tmp_path/'QueueDurationWidthProbe.java'
    probe.write_text(source, encoding='utf-8')
    subprocess.run(['javac', '-encoding', 'UTF-8', '-d', str(tmp_path), str(probe)], check=True, timeout=30)
    subprocess.run(['java', '-cp', str(tmp_path), 'QueueDurationWidthProbe'], check=True, timeout=30)
