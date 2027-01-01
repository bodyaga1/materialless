package app.exteraless.updater;

import static app.exteraless.appearance.FloatingDockConfig.tr;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.view.View;
import android.widget.FrameLayout;

import org.telegram.messenger.R;
import org.telegram.ui.ActionBar.ActionBar;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.Theme;

import java.util.List;

import app.exteraless.features.BuiltInFeatures;

/** The regular settings stack owns the header, back gesture and system insets. */
final class ChangelogActivity extends BaseFragment {
    private final List<String> versions, bodies;
    private final int start;
    private ExpressiveChangelog document;
    private View headerBackdrop;

    ChangelogActivity(List<String> versions, List<String> bodies, int start) {
        this.versions = versions;
        this.bodies = bodies;
        this.start = start;
    }

    @Override public View createView(Context context) {
        actionBar.setTitle(tr("Лог изменений", "Changelog"));
        actionBar.setBackButtonImage(R.drawable.ic_ab_back);
        actionBar.setActionBarMenuOnItemClick(new ActionBar.ActionBarMenuOnItemClick() {
            @Override public void onItemClick(int id) { if (id == -1) finishFragment(); }
        });
        FrameLayout frame = new FrameLayout(context);
        frame.setBackgroundColor(getThemedColor(Theme.key_windowBackgroundGray));
        fragmentView = frame;
        document = new ExpressiveChangelog(context, getResourceProvider(), versions, bodies, start,
                this::finishFragment);
        frame.addView(document, -1, -1);
        var glass = getBaseSimpleGlass();
        headerBackdrop = null;
        if (BuiltInFeatures.expressiveSettings() && BuiltInFeatures.headerRedesignsEnabled()) {
            headerBackdrop = new View(context);
            headerBackdrop.setBackground(glass.createHeaderContinuation(headerBackdrop, dp(24)));
            frame.addView(headerBackdrop, -1, 0);
            glass.setViews(frame, actionBar, getResourceProvider());
            actionBar.setSymmetricTitlePill(true);
            glass.applyMaterialHeader(actionBar, getResourceProvider());
            actionBar.setTransparentHeaderSurface(true);
        } else {
            glass.setViews(frame, null, getResourceProvider());
        }
        glass.setCapture((canvas, position) -> document.captureDocument(canvas));
        document.setupFooter(glass.frostedFactory, glass.factory, glassEngine::invalidate);
        onInsets(mSystemInsets.left, mSystemInsets.top, mSystemInsets.right, mSystemInsets.bottom);
        return frame;
    }

    @Override public boolean isSwipeBackEnabled(android.view.MotionEvent event) { return false; }
    @Override public boolean canBeginSlide() { return false; }
    @Override public boolean onBackPressed(boolean invoked) { return false; }

    @Override public boolean isSupportEdgeToEdge() { return true; }

    @Override public void onInsets(int left, int top, int right, int bottom) {
        if (fragmentView != null) fragmentView.setPadding(left, 0, right, 0);
        if (document == null) return;
        document.setNavigationInset(bottom);
        if (headerBackdrop == null) return;
        final int headerHeight = (actionBar.getOccupyStatusBar() ? top : 0)
                + ActionBar.getCurrentActionBarHeight() + actionBar.getExtraHeight();
        document.setHeaderInset(headerHeight);
        final int backdropHeight = headerHeight + dp(24);
        final var params = headerBackdrop.getLayoutParams();
        if (params.height != backdropHeight) {
            params.height = backdropHeight;
            headerBackdrop.setLayoutParams(params);
        }
    }

}
