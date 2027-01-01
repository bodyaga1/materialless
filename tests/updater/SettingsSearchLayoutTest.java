class SearchLayoutBase {
    static final int VISIBLE = 0, GONE = 8;
    static class TypedValue {static final int COMPLEX_UNIT_DIP=1, COMPLEX_UNIT_SP=2;}
    static class Config {float fontScale=1f; int densityDpi=160;}
    static class Resources {final Config config=new Config();Config getConfiguration(){return config;}}
    final Resources resources=new Resources();
    Resources getResources(){return resources;}
    static class MeasureSpec {
        static final int EXACTLY = 1, AT_MOST = 2, UNSPECIFIED = 0;
        static int makeMeasureSpec(int size, int mode) { return size * 4 + mode; }
        static int getSize(int spec) { return spec / 4; }
    }
    static class LayoutParams {
        int leftMargin, rightMargin, topMargin;
    }
    static class TextUtils { enum TruncateAt { END } }
    static class AndroidUtilities { static int dp(int value) { return value; } }
    static class LocaleController { static boolean isRTL; }
    static class RecyclerListView {
        static boolean material = true;
        static boolean isMaterialSettingsRow(Object row) { return material; }
        static int settingsRowHeight(Object row, int height) { return 72; }
    }
    class Label {
        final LayoutParams lp = new LayoutParams();
        int visibility = VISIBLE, height, maxLines = 1, length, lineHeight = 20;
        int textUnit=TypedValue.COMPLEX_UNIT_DIP, sizeCalls;
        float textSizePx;
        boolean useTextMetrics;
        TextUtils.TruncateAt ellipsize;
        void setTextSize(int unit,float size){
            textUnit=unit; sizeCalls++;
            textSizePx=size*resources.config.densityDpi/160f*(unit==TypedValue.COMPLEX_UNIT_SP?resources.config.fontScale:1f);
        }
        void setSingleLine(boolean value) { maxLines = value ? 1 : Integer.MAX_VALUE; }
        void setMaxLines(int value) { maxLines = value; }
        void setEllipsize(TextUtils.TruncateAt value) {ellipsize=value;}
        LayoutParams getLayoutParams() { return lp; }
        int getVisibility() { return visibility; }
        int getMeasuredHeight() { return height; }
        void measure(int width, int heightSpec) {
            int charWidth=useTextMetrics?Math.max(1,Math.round(textSizePx*.5f)):8;
            int line=useTextMetrics?Math.max(1,Math.round(textSizePx*1.2f)):lineHeight;
            int chars = Math.max(1, MeasureSpec.getSize(width) / charWidth);
            height = line * Math.max(1, Math.min(maxLines, (length + chars - 1) / chars));
        }
    }
    final Label textView = new Label(), valueTextView = new Label(), imageView = new Label();
    boolean needDivider, materialMultiline, localSetting, materialLocalText;
    float materialFontScale=1f;
    int materialDensityDpi;
    int left = 69, height, layoutRequests;
    void requestLayout() { layoutRequests++; }
    int getPaddingLeft() { return 0; }
    int getPaddingRight() { return 0; }
    protected void onMeasure(int width, int height) { this.height = MeasureSpec.getSize(height); }
}

public class SettingsSearchLayoutTest extends SearchLayoutBase {
    // PRODUCTION_MEASURE
    // PRODUCTION_BINDING_POLICY

    void measureRow() {
        onMeasure(MeasureSpec.makeMeasureSpec(300, MeasureSpec.EXACTLY), 0);
    }
    static void expect(boolean condition, String reason) {
        if (!condition) throw new AssertionError(reason);
    }
    public static void main(String[] args) {
        var row = new SettingsSearchLayoutTest();
        row.textView.length = 90;
        row.valueTextView.length = 120;
        row.measureRow();
        expect(row.height == 104, "Both text blocks must fit without overlapping");
        expect(row.textView.lp.topMargin == 10 && row.valueTextView.lp.topMargin == 54, "Vertical spacing");
        expect(row.textView.lp.leftMargin == 66 && row.textView.lp.rightMargin == 16, "Icon clearance");

        row.textView.lineHeight = row.valueTextView.lineHeight = 30;
        row.measureRow();
        expect(row.height == 144 && row.valueTextView.lp.topMargin == 74, "Large font fits both blocks");
        row.textView.lineHeight = row.valueTextView.lineHeight = 20;

        LocaleController.isRTL = true;
        row.measureRow();
        expect(row.textView.lp.leftMargin == 16 && row.textView.lp.rightMargin == 66, "RTL icon clearance");
        row.imageView.visibility = GONE;
        row.valueTextView.visibility = GONE;
        row.textView.length = 8;
        row.measureRow();
        expect(row.height == 72 && row.textView.lp.topMargin == 26, "Center a short title");
        expect(row.textView.lp.leftMargin == 16 && row.textView.lp.rightMargin == 16, "No phantom icon gap");

        row.setLocalSetting(true);
        expect(row.layoutRequests==1,"Binding change must invalidate cached measure");
        row.setLocalSetting(true);
        expect(row.layoutRequests==1,"Repeated same binding must not invalidate measure");
        row.resources.config.fontScale=2f;
        row.measureRow();
        expect(row.textView.textUnit==TypedValue.COMPLEX_UNIT_SP&&row.valueTextView.textUnit==TypedValue.COMPLEX_UNIT_SP,
                "Enlarged Material local search must use platform SP");
        expect(row.textView.maxLines==Integer.MAX_VALUE&&row.valueTextView.maxLines==Integer.MAX_VALUE
                &&row.textView.ellipsize==null&&row.valueTextView.ellipsize==null,"Enlarged local result must wrap fully");
        int calls=row.textView.sizeCalls;
        row.measureRow();
        expect(row.textView.sizeCalls==calls,"Same mode and metrics must not repeat text setters");
        row.resources.config.densityDpi=320;
        row.measureRow();
        expect(row.textView.sizeCalls==calls+1 && row.textView.textSizePx==64f,"Density change must reapply SP");
        row.resources.config.densityDpi=160;
        row.setLocalSetting(false);
        row.measureRow();
        expect(row.textView.textUnit==TypedValue.COMPLEX_UNIT_DIP&&row.valueTextView.textUnit==TypedValue.COMPLEX_UNIT_DIP
                &&row.textView.maxLines==2&&row.valueTextView.maxLines==2,"Recycled FAQ restores capped Material layout");
        row.setLocalSetting(true);
        row.resources.config.fontScale=1f;
        row.measureRow();
        expect(row.textView.textUnit==TypedValue.COMPLEX_UNIT_SP&&row.textView.maxLines==2
                &&row.valueTextView.maxLines==2,"Normal local Material layout keeps previous cap");
        row.textView.useTextMetrics=row.valueTextView.useTextMetrics=true;
        row.textView.length=68; row.valueTextView.length=45;
        row.valueTextView.visibility=VISIBLE;
        for (int w:new int[]{280,320,360}) for (boolean rtl:new boolean[]{false,true})
            for (float scale:new float[]{1f,1.3f,2f}) {
                LocaleController.isRTL=rtl;
                row.imageView.visibility=VISIBLE;
                row.resources.config.fontScale=scale;
                row.onMeasure(MeasureSpec.makeMeasureSpec(w,MeasureSpec.EXACTLY),0);
                expect(row.textView.textSizePx==16*scale && row.valueTextView.textSizePx==13*scale,"Local SP scale");
                expect(row.textView.maxLines==(scale>1?Integer.MAX_VALUE:2),"Scale-dependent local cap");
                expect(row.valueTextView.lp.topMargin==row.textView.lp.topMargin+row.textView.height+4,"No title/breadcrumb overlap");
                expect(row.height>=row.valueTextView.lp.topMargin+row.valueTextView.height+10,"Intrinsic height includes both labels");
            }
        row.textView.useTextMetrics=row.valueTextView.useTextMetrics=false;
        row.imageView.visibility=GONE;
        row.valueTextView.visibility=GONE;
        row.textView.length=8;
        RecyclerListView.material = false;
        row.measureRow();
        expect(row.textView.textUnit==TypedValue.COMPLEX_UNIT_DIP&&row.valueTextView.textUnit==TypedValue.COMPLEX_UNIT_DIP,
                "Recycled stock mode restores DIP typography");
        expect(row.height == 64 && row.textView.maxLines == 1, "Restore stock measurement");
        expect(row.textView.lp.topMargin == 21, "Restore stock margins");
    }
}
