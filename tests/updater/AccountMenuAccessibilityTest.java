class AccountMenuAccessibilityTest {
    static int dp(int value) { return value; }

    static class Configuration { float fontScale = 1f; }
    static class Resources {
        final Configuration configuration = new Configuration();
        Configuration getConfiguration() { return configuration; }
    }
    static class Context {
        final Resources resources = new Resources();
        Resources getResources() { return resources; }
    }
    static class View {
        static final int IMPORTANT_FOR_ACCESSIBILITY_YES = 1, IMPORTANT_FOR_ACCESSIBILITY_NO = 2;
        int minimumHeight, accessibility;
        boolean selected, focusable;
        CharSequence description;
        java.util.function.Consumer<View> click;
        void setImportantForAccessibility(int value) { accessibility = value; }
        void setSelected(boolean value) { selected = value; }
        void setFocusable(boolean value) { focusable = value; }
        void setMinimumHeight(int value) { minimumHeight = value; }
        void setContentDescription(CharSequence value) { description = value; }
        void setOnClickListener(java.util.function.Consumer<View> value) { click = value; }
    }
    static class ViewGroup extends View {
        static class LayoutParams {
            static final int MATCH_PARENT = -1, WRAP_CONTENT = -2;
            final int width, height;
            LayoutParams(int width, int height) { this.width = width; this.height = height; }
        }
    }
    static class LinearLayout extends ViewGroup {
        static final int HORIZONTAL = 0;
        static class LayoutParams extends ViewGroup.LayoutParams {
            int gravity;
            LayoutParams(int width, int height) { super(width, height); }
            LayoutParams(int width, int height, float weight) { super(width, height); }
            void setMarginStart(int margin) {}
        }
        final java.util.ArrayList<View> children = new java.util.ArrayList<>();
        LayoutParams params;
        LinearLayout(Context context) {}
        void setLayoutParams(LayoutParams value) { params = value; }
        void setPaddingRelative(int start, int top, int end, int bottom) {}
        void setOrientation(int value) {}
        void setGravity(int value) {}
        void addView(View child) { children.add(child); }
        void addView(View child, LayoutParams params) { addView(child); }
    }
    static class TextView extends View {
        CharSequence text;
        int textUnit, maxLines;
        boolean singleLine;
        TextView(Context context) {}
        void setText(CharSequence value) { text = value; }
        void setTextSize(int unit, int size) { textUnit = unit; }
        void setMaxLines(int value) { maxLines = value; }
        void setSingleLine(boolean value) { singleLine = value; }
        void setTypeface(Object value) {}
        void setIncludeFontPadding(boolean value) {}
        void setEllipsize(Object value) {}
        void setGravity(int value) {}
    }
    static class Gravity { static final int CENTER_VERTICAL = 16, START = 3; }
    static class TypedValue { static final int COMPLEX_UNIT_DIP = 1, COMPLEX_UNIT_SP = 2; }
    static class TextUtils { enum TruncateAt { END } }
    static class BuiltInFeatures { static boolean expressiveSettings() { return false; } }
    static class AndroidUtilities {
        static Object bold() { return null; }
        static Object regular() { return null; }
    }
    static class Theme {
        static final int key_listSelector = 1, key_featuredStickers_addButton = 2,
                key_actionBarDefaultSubmenuItem = 3;
        static Object createRadSelectorDrawable(int... args) { return null; }
        static int multAlpha(int color, float alpha) { return color; }
    }
    static class ThemeBind {
        static Object multAlpha(int color, float alpha) { return null; }
        static Object of(int key) { return null; }
        static void selectorBackground(View view, Object... args) {}
        static void textColor(View view, Object... args) {}
    }
    static class ItemOptions {
        boolean dismissed;
        void dismiss() { dismissed = true; }
    }
    static class LaunchActivity {
        static final LaunchActivity instance = new LaunchActivity();
        int switchedTo = -1;
        void switchToAccount(int account, boolean removeAll) { switchedTo = account; }
    }

    private final Context context = new Context();
    private final int currentAccount = 1;
    Context getContext() { return context; }
    int getThemedColor(int key) { return key; }
    Object getResourceProvider() { return null; }
    // ROW_METHODS

    LinearLayout accountView(int account, boolean selected) {
        LinearLayout row = createAccountMenuRow(selected);
        addAccountMenuLabel(row, "Account " + account);
        return row;
    }

    void addAccountRows(ItemOptions o, LinearLayout content) {
        int[] accountNumbers = {1, 2};
        // ACCOUNT_LOOP
    }

    public static void main(String[] args) {
        AccountMenuAccessibilityTest test = new AccountMenuAccessibilityTest();
        assert test.createAccountMenuTextView("Add account").maxLines == 1;
        test.context.resources.configuration.fontScale = 2f;
        ItemOptions popup = new ItemOptions();
        LinearLayout content = new LinearLayout(test.context);
        test.addAccountRows(popup, content);
        LinearLayout current = (LinearLayout) content.children.get(0);
        LinearLayout other = (LinearLayout) content.children.get(1);
        TextView label = (TextView) other.children.get(0);
        assert current.selected && current.click == null && !current.focusable;
        assert !other.selected && other.click != null && other.focusable;
        assert other.minimumHeight >= 48 && other.params.height == ViewGroup.LayoutParams.WRAP_CONTENT;
        assert other.accessibility == View.IMPORTANT_FOR_ACCESSIBILITY_YES;
        assert label.accessibility == View.IMPORTANT_FOR_ACCESSIBILITY_NO;
        assert other.description.equals(label.text) && label.text.equals("Account 2");
        assert label.textUnit == TypedValue.COMPLEX_UNIT_SP && label.maxLines == 2 && !label.singleLine;
        other.click.accept(other);
        assert popup.dismissed && LaunchActivity.instance.switchedTo == 2;
    }
}
