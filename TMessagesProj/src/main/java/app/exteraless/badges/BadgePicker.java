package app.exteraless.badges;

import static org.telegram.messenger.AndroidUtilities.dp;
import static org.telegram.messenger.LocaleController.getString;

import android.content.Context;
import android.graphics.drawable.BitmapDrawable;
import android.graphics.drawable.Drawable;
import android.text.InputType;
import android.text.TextUtils;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.TextView;

import app.exteraless.appearance.FloatingDockConfig;
import app.exteraless.settingslist.ExpressiveStyle;

import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.R;
import org.telegram.tgnet.TLRPC;
import org.telegram.tgnet.tl.TL_stars;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AnimatedEmojiDrawable;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.SelectAnimatedEmojiDialog;

import java.util.function.IntConsumer;

public final class BadgePicker extends BottomSheet {

    public interface OnApply {
        void run(long documentId, String text);
    }

    private long selectedDocument;

    public static void show(BaseFragment fragment, CharSequence recipient, long documentId, String text, OnApply apply) {
        Context context = fragment.getParentActivity();
        if (context == null || fragment.isFinished || fragment.isRemovingFromStack()) return;
        fragment.showDialog(new BadgePicker(fragment, context, recipient, documentId, text, apply));
    }

    public static CharSequence entryLabel(BadgesRepository.Badge badge, int index) {
        SupporterBadge seal = SupporterBadge.parse(badge.documentId, badge.text);
        if (seal != null) return SupporterSheet.kindName(seal.kind) + " " + seal.label() + "\n" + seal.since;
        return FloatingDockConfig.tr("Бейдж ", "Badge ") + (index + 1) + ": " + (badge.text.isEmpty() ? "—" : badge.text);
    }

    public static void showBadgeListActions(BaseFragment fragment, CharSequence title, CharSequence[] actions,
                                           boolean canAdd, BadgesRepository.Entry entry, SupporterBadge campaign,
                                           IntConsumer onSelect) {
        Context context = fragment.getParentActivity();
        if (context == null || fragment.isFinished || fragment.isRemovingFromStack()) return;
        app.exteraless.settingslist.ExpressiveActionSheet sheet =
                new app.exteraless.settingslist.ExpressiveActionSheet(context, fragment.getResourceProvider(), title);
        // This is a long inventory, not a dismiss-on-drag menu. Keep the parent
        // stationary even when a fast fling reaches the start of the list.
        sheet.setCanDismissWithSwipe(false);
        sheet.setAllowNestedScroll(false);
        int index = 0;
        if (canAdd) {
            final int row = index++;
            sheet.addAction(actions[row], R.drawable.msg_add, false, () -> onSelect.accept(row));
        }
        for (BadgesRepository.Badge badge : entry.badges) {
            if (!BadgesRepository.isAvailableBadge(badge)) continue;
            final int row = index++;
            SupporterBadge seal = SupporterBadge.parse(badge.documentId, badge.text);
            if (seal != null) sheet.addPreviewAction(actions[row], sealPreview(context, seal.kind), () -> onSelect.accept(row));
            else sheet.addAction(actions[row], R.drawable.baseline_code_24, false, () -> onSelect.accept(row));
        }
        if (campaign != null) {
            final int row = index++;
            sheet.addPreviewAction(actions[row], sealPreview(context, campaign.kind), () -> onSelect.accept(row));
        }
        // Only actual collectible rows receive collectible artwork. The bulk
        // actions form a separate destructive Material group below them.
        while (index < actions.length) {
            final int row = index++;
            sheet.addAction(actions[row], R.drawable.msg_delete, true, () -> onSelect.accept(row));
        }
        sheet.addCenteredChoice(FloatingDockConfig.tr("Закрыть", "Close"), false, true, null);
        fragment.showDialog(sheet);
    }

    private static Drawable sealPreview(Context context, SupporterBadge.Kind kind) {
        BitmapDrawable preview = new BitmapDrawable(context.getResources(), SupporterSealDrawable.thumbnail(context, kind));
        preview.setFilterBitmap(true);
        return preview;
    }

    public static void showActions(BaseFragment fragment, CharSequence title, CharSequence[] actions, IntConsumer onSelect) {
        showActions(fragment, title, actions, null, null, onSelect);
    }

    private static void showActions(BaseFragment fragment, CharSequence title, CharSequence[] actions,
                                    int[] icons, SupporterBadge.Kind[] art, IntConsumer onSelect) {
        Context context = fragment.getParentActivity();
        if (context == null || fragment.isFinished || fragment.isRemovingFromStack()) return;
        app.exteraless.settingslist.ExpressiveActionSheet sheet =
                new app.exteraless.settingslist.ExpressiveActionSheet(context, fragment.getResourceProvider(), title);
        for (int i = 0; i < actions.length; i++) {
            final int index = i;
            boolean destructive = i == actions.length - 1;
            int icon = icons != null ? icons[i] : destructive ? R.drawable.msg_delete : R.drawable.msg_edit;
            if (art != null && art[i] != null) {
                sheet.addPreviewAction(actions[i], sealPreview(context, art[i]), () -> onSelect.accept(index));
            } else {
                sheet.addAction(actions[i], icon, destructive, () -> onSelect.accept(index));
            }
        }
        fragment.showDialog(sheet);
    }

    private BadgePicker(BaseFragment fragment, Context context, CharSequence recipient, long documentId, String text, OnApply apply) {
        super(context, true, fragment.getResourceProvider());
        selectedDocument = documentId;
        setBackgroundColorKey(Theme.key_dialogBackground);
        setCanDismissWithSwipe(false);

        LinearLayout content = new LinearLayout(context) {
            @Override
            protected void onMeasure(int widthSpec, int heightSpec) {
                int maxHeight = MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED
                        ? dp(550) : MeasureSpec.getSize(heightSpec);
                super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(Math.min(dp(550), maxHeight), MeasureSpec.EXACTLY));
            }
        };
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(12), dp(16), dp(8));
        content.setFocusableInTouchMode(true);

        int surface = ExpressiveStyle.mix(getThemedColor(Theme.key_dialogBackground),
                getThemedColor(Theme.key_dialogTextBlack), .07f);
        int accent = getThemedColor(Theme.key_featuredStickers_addButton) | 0xff000000;
        int heroColor = ExpressiveStyle.mix(surface, accent, .19f);
        LinearLayout previewRow = new LinearLayout(context);
        previewRow.setGravity(Gravity.CENTER_VERTICAL);
        previewRow.setBackground(Theme.createRoundRectDrawable(dp(26), heroColor));
        previewRow.setPaddingRelative(dp(14), dp(10), dp(14), dp(10));
        content.addView(previewRow, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 86, 0, 0, 0, 10));

        FrameLayout previewTile = new FrameLayout(context);
        previewTile.setBackground(Theme.createRoundRectDrawable(dp(20), ExpressiveStyle.mix(heroColor, accent, .26f)));
        previewRow.addView(previewTile, LayoutHelper.createLinear(62, 62));

        ImageView previewView = new ImageView(context);
        AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable preview =
                new AnimatedEmojiDrawable.SwapAnimatedEmojiDrawable(previewView, dp(43));
        final int account = fragment.getCurrentAccount();
        preview.setCurrentAccount(account);
        previewView.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        previewView.setImageDrawable(preview);
        previewTile.addView(previewView, LayoutHelper.createFrame(46, 46, Gravity.CENTER));

        ImageView placeholder = new ImageView(context);
        placeholder.setImageResource(R.drawable.msg_emoji_smiles);
        placeholder.setScaleType(ImageView.ScaleType.CENTER_INSIDE);
        placeholder.setColorFilter(getThemedColor(Theme.key_dialogTextGray2));
        previewTile.addView(placeholder, LayoutHelper.createFrame(32, 32, Gravity.CENTER));

        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setPaddingRelative(dp(14), 0, 0, 0);
        previewRow.addView(labels, new LinearLayout.LayoutParams(0, LayoutHelper.WRAP_CONTENT, 1f));
        int heroInk = ExpressiveStyle.ink(heroColor);
        TextView title = ExpressiveStyle.label(context, documentId == 0 ? FloatingDockConfig.tr("Выдать бейдж", "Give a badge")
                : FloatingDockConfig.tr("Изменить бейдж", "Edit badge"), 20, heroInk, true);
        labels.addView(title, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT));
        TextView name = ExpressiveStyle.label(context, recipient, 14, Theme.multAlpha(heroInk, .72f), false);
        name.setSingleLine(true);
        name.setEllipsize(TextUtils.TruncateAt.END);
        labels.addView(name, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, LayoutHelper.WRAP_CONTENT, 0, 3, 0, 0));

        EditText caption = new EditText(context);
        caption.setSingleLine(true);
        caption.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_FLAG_CAP_SENTENCES);
        caption.setBackground(Theme.createRoundRectDrawable(dp(17), surface));
        caption.setPaddingRelative(dp(15), 0, dp(15), 0);
        caption.setTextSize(15);
        caption.setTextColor(getThemedColor(Theme.key_dialogTextBlack));
        caption.setHintTextColor(getThemedColor(Theme.key_dialogTextGray2));
        caption.setHint(FloatingDockConfig.tr("Подпись (необязательно)", "Caption (optional)"));
        caption.setText(text);
        content.addView(caption, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 48, 0, 0, 0, 6));

        TextView confirm = new TextView(context);
        confirm.setText(documentId == 0 ? FloatingDockConfig.tr("Выдать бейдж", "Give badge") : getString(R.string.Save));
        confirm.setTextSize(16);
        confirm.setTypeface(AndroidUtilities.bold());
        confirm.setGravity(Gravity.CENTER);
        confirm.setTextColor(ExpressiveStyle.ink(accent));
        confirm.setBackground(Theme.createSimpleSelectorRoundRectDrawable(dp(25), accent,
                ExpressiveStyle.mix(accent, getThemedColor(Theme.key_dialogTextBlack), .12f)));

        SelectAnimatedEmojiDialog picker = new SelectAnimatedEmojiDialog(fragment, context, false, null,
                SelectAnimatedEmojiDialog.TYPE_BADGE, false, fragment.getResourceProvider(), 0) {
            @Override
            protected void onEmojiSelected(View emojiView, Long id, TLRPC.Document document, TL_stars.TL_starGiftUnique gift, Integer until) {
                if (id == null || id == 0 || gift != null) return;
                selectedDocument = id;
                if (document != null) {
                    AnimatedEmojiDrawable.getDocumentFetcher(account).putDocument(document);
                    preview.set(document, true);
                } else {
                    preview.set(id, true);
                }
                setSelected(id);
                placeholder.setVisibility(View.GONE);
                confirm.setEnabled(true);
                confirm.setAlpha(1f);
            }
        };
        picker.setDrawBackground(false);
        picker.setLongPressEnabled(false);
        setOnShowListener(dialog -> picker.onShow(this::dismiss));
        content.addView(picker, new LinearLayout.LayoutParams(LayoutHelper.MATCH_PARENT, 0, 1f));
        content.addView(confirm, LayoutHelper.createLinear(LayoutHelper.MATCH_PARENT, 50, 0, 8, 0, 0));

        if (documentId != 0) {
            picker.setSelected(documentId);
            preview.set(documentId, false);
            placeholder.setVisibility(View.GONE);
        }
        confirm.setEnabled(documentId != 0);
        confirm.setAlpha(documentId != 0 ? 1f : .45f);
        confirm.setOnClickListener(v -> {
            if (selectedDocument == 0 || fragment.isFinished || fragment.isRemovingFromStack()) return;
            AndroidUtilities.hideKeyboard(caption);
            dismiss();
            apply.run(selectedDocument, caption.getText().toString());
        });
        previewView.addOnAttachStateChangeListener(new View.OnAttachStateChangeListener() {
            @Override
            public void onViewAttachedToWindow(View v) {
                preview.attach();
            }

            @Override
            public void onViewDetachedFromWindow(View v) {
                preview.detach();
            }
        });

        setCustomView(content);
        content.requestFocus();
    }
}
