package app.exteraless.settingslist;

import static app.exteraless.appearance.FloatingDockConfig.tr;
import static org.telegram.messenger.AndroidUtilities.dp;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.LinearGradient;
import android.graphics.Shader;
import android.text.TextUtils;
import android.text.InputFilter;
import android.view.Gravity;
import android.view.View;
import android.widget.EditText;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.function.IntConsumer;
import java.util.function.IntUnaryOperator;

import app.exteraless.features.BuiltInFeatures;
import org.telegram.messenger.AndroidUtilities;
import org.telegram.messenger.ImageLocation;
import org.telegram.messenger.LocaleController;
import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.AlertDialog;
import org.telegram.ui.ActionBar.Theme;
import org.telegram.ui.Components.AvatarDrawable;

/** One draft, previews shared profile drawing, changes nothing before Apply. */
public final class ProfileStudioEditor {
    private final Context context;
    private final Theme.ResourcesProvider provider;
    private final ExpressiveStyle colors;
    private final boolean self;
    private final int inheritedPosition;
    private final Hero hero;
    private final LinearLayout content;
    private final ArrayList<Choice> choices = new ArrayList<>();
    private int draft;
    private final boolean compact;

    public static String title() { return tr("Студия профиля", "Profile studio"); }

    public static AlertDialog create(Context context, Theme.ResourcesProvider provider, int account, TLObject peer,
                                     boolean self, MessagesController.PeerColor nativeColor, int inheritedAccent, int current, IntConsumer apply) {
        return new ProfileStudioEditor(context, provider, account, peer, self, nativeColor, inheritedAccent, current).dialog(apply);
    }

    private ProfileStudioEditor(Context context, Theme.ResourcesProvider provider, int account, TLObject peer,
                                boolean self, MessagesController.PeerColor nativeColor, int inheritedAccent, int current) {
        this.context = context;
        this.provider = provider;
        this.self = self;
        colors = new ExpressiveStyle(provider);
        inheritedPosition = BuiltInFeatures.profileAvatarPosition();
        draft = ProfileStudioStyle.resolve(current);
        compact = context.getResources().getConfiguration().screenHeightDp < 480;
        hero = new Hero(context, account, peer, nativeColor, nativeColor != null ? 0 : inheritedAccent);
        content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        content.setPadding(dp(16), dp(6), dp(16), dp(12));
        content.setLayoutDirection(LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
        description(tr("Только на этом устройстве. Серверный профиль не меняется.",
                "On this device only. Your Telegram profile is not changed."));
        if (nativeColor != null) description(tr("Цвет и эмодзи профиля Telegram сохраняют приоритет; палитра студии применяется к карточкам.",
                "Telegram profile color and emoji keep priority; studio colors style the cards."));

        section(tr("Готовые стили", "Presets"));
        options(new String[]{tr("Оригинал", "Original"), tr("Минимализм", "Minimal"), tr("Bloom", "Bloom"),
                        tr("Орбиты", "Orbit"), tr("Тёплый свет", "Warm light")},
                value -> value, (value, index) -> ProfileStudioStyle.PRESETS[index], true, false);

        section(tr("Обложка", "Cover"));
        options(new String[]{tr("Material", "Material"), tr("Однотонная", "Solid"), tr("Аврора", "Aurora"), tr("Орбиты", "Orbit")},
                ProfileStudioStyle::cover, ProfileStudioStyle::withCover, false, false);

        section(tr("Палитра", "Palette"));
        options(new String[]{tr("Авто / тема", "Auto / theme"), tr("Лаванда", "Lavender"), tr("Лёд", "Ice"), tr("Мята", "Mint"),
                        tr("Роза", "Rose"), tr("Персик", "Peach"), tr("Лайм", "Lime")},
                ProfileStudioStyle::accent, ProfileStudioStyle::withAccent, false, true);

        section(tr("Расположение аватара", "Avatar placement"));
        if (self) description(tr("Положение своего аватара синхронизируется с общими настройками, как и перетаскивание.",
                "Your own avatar position stays synced with Settings and dragging."));
        options(new String[]{tr("Общее", "Default"), tr("Слева", "Left"), tr("В центре", "Center"), tr("Справа", "Right")},
                ProfileStudioStyle::position, ProfileStudioStyle::withPosition, false, false);
        section(tr("Карточки действий", "Action cards"));
        options(new String[]{tr("Адаптивная сетка", "Adaptive grid"), tr("Список", "List")},
                value -> ProfileStudioStyle.list(value) ? 1 : 0,
                (value, index) -> ProfileStudioStyle.withList(value, index == 1), false, false);

        section(tr("Перенос оформления", "Transfer style"));
        description(tr("Код содержит только оформление, без аватарок и данных аккаунта.",
                "The code contains appearance settings only, no photos or account data."));
        TextView copy = button(tr("Копировать код", "Copy style code"));
        copy.setOnClickListener(v -> {
            if (AndroidUtilities.addToClipboard(ProfileStudioStyle.exportCode(draft))) {
                Toast.makeText(context, tr("Код скопирован", "Style code copied"), Toast.LENGTH_SHORT).show();
            }
        });
        content.addView(copy, ExpressiveStyle.row(-1, -2, 0, 4));
        EditText code = new EditText(context);
        code.setSingleLine(true);
        code.setFilters(new InputFilter[]{new InputFilter.LengthFilter(32)});
        code.setTextColor(colors.text);
        code.setHintTextColor(colors.secondary);
        code.setTextSize(15);
        code.setHint("MLP1-…");
        code.setContentDescription(tr("Код оформления", "Style code"));
        content.addView(code, ExpressiveStyle.row(-1, -2, 0, 6));
        TextView importButton = button(tr("Применить код к предпросмотру", "Preview imported code"));
        importButton.setOnClickListener(v -> {
            int value = ProfileStudioStyle.importCode(code.getText().toString());
            if (value < 0) code.setError(tr("Неверный код оформления", "Invalid style code"));
            else { code.setError(null); setDraft(value); AndroidUtilities.hideKeyboard(code); }
        });
        content.addView(importButton, ExpressiveStyle.row(-1, -2, 0, 4));
        setDraft(draft);
    }

    private interface Change { int apply(int value, int index); }

    private class Choice {
        final TextView view;
        final IntUnaryOperator selection;
        final int index;
        final boolean preset;
        final ExpressiveStyle sample;
        Choice(TextView view, IntUnaryOperator selection, int index, boolean preset, boolean palette) {
            this.view = view; this.selection = selection; this.index = index; this.preset = preset;
            int seed = preset ? ProfileStudioStyle.accentSeed(ProfileStudioStyle.PRESETS[index])
                    : palette ? ProfileStudioStyle.accentSeed(ProfileStudioStyle.withAccent(0, index)) : 0;
            sample = seed == 0 ? colors : AvatarPalette.style(provider, seed);
        }
        void update() {
            boolean checked = selection.applyAsInt(draft) == (preset ? ProfileStudioStyle.PRESETS[index] : index);
            view.setSelected(checked);
            int bg = checked ? sample.hero : sample.surface;
            view.setBackground(ExpressiveStyle.button(bg, 19, checked ? sample.primary : sample.outline));
            view.setTextColor(checked ? ExpressiveStyle.ink(bg) : sample.text);
        }
    }

    private void options(String[] labels, IntUnaryOperator selection, Change change, boolean presets, boolean palette) {
        int columns = context.getResources().getConfiguration().fontScale > 1.3f ? 1 : 2;
        for (int i = 0; i < labels.length; ) {
            LinearLayout row = new LinearLayout(context);
            row.setBaselineAligned(false);
            content.addView(row, ExpressiveStyle.row(-1, -2, 0, 6));
            for (int c = 0; c < columns; c++) {
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1f);
                if (c != 0) lp.setMarginStart(dp(6));
                if (i >= labels.length) { row.addView(new View(context), lp); continue; }
                final int choiceIndex = i++;
                TextView text = button(labels[choiceIndex]);
                Choice choice = new Choice(text, selection, choiceIndex, presets, palette);
                choices.add(choice);
                text.setOnClickListener(v -> setDraft(change.apply(draft, choiceIndex)));
                row.addView(text, lp);
            }
        }
    }

    private TextView button(CharSequence label) {
        TextView text = ExpressiveStyle.label(context, label, 14, colors.text, true);
        text.setGravity(Gravity.CENTER);
        text.setMinHeight(dp(48));
        text.setPadding(dp(12), dp(10), dp(12), dp(10));
        text.setFocusable(true);
        text.setBackground(ExpressiveStyle.button(colors.surface, 19, colors.outline));
        return text;
    }

    private void section(String title) {
        TextView text = ExpressiveStyle.label(context, title, 15, colors.primary, true);
        content.addView(text, ExpressiveStyle.row(-1, -2, 0, 18));
    }

    private void description(String text) {
        TextView label = ExpressiveStyle.label(context, text, 13, colors.secondary, false);
        content.addView(label, ExpressiveStyle.row(-1, -2, 0, 7));
    }

    private void setDraft(int value) {
        draft = ProfileStudioStyle.resolve(value);
        for (Choice choice : choices) choice.update();
        hero.refresh();
    }

    private AlertDialog dialog(IntConsumer apply) {
        AlertDialog dialog = new AlertDialog.Builder(context, provider)
                .setTitle(title())
                .setTopView(hero)
                .setView(content)
                .setNegativeButton(LocaleController.getString(R.string.Cancel), null)
                .setPositiveButton(LocaleController.getString(R.string.ApplyTheme), (d, which) -> apply.accept(draft))
                .create();
        dialog.setTopHeight(compact ? 100 : 174);
        return dialog;
    }

    private final class Hero extends FrameLayout {
        final ExpressiveProfile renderer;
        final ProfileShapeAvatarView avatar;
        final TextView name, subtitle, action1, action2;
        final MessagesController.PeerColor nativeColor;
        final Paint nativePaint = new Paint(Paint.ANTI_ALIAS_FLAG);

        Hero(Context context, int account, TLObject peer, MessagesController.PeerColor nativeColor, int inheritedAccent) {
            super(context);
            this.nativeColor = nativeColor;
            setWillNotDraw(false);
            setImportantForAccessibility(IMPORTANT_FOR_ACCESSIBILITY_NO_HIDE_DESCENDANTS);
            renderer = new ExpressiveProfile(context, provider, peer instanceof TLRPC.Chat, (key, anchor) -> {});
            renderer.setAvatarPaletteSeed(inheritedAccent);
            avatar = new ProfileShapeAvatarView(context, BuiltInFeatures.profileAvatarShape(),
                    Theme.getColor(Theme.key_featuredStickers_addButton, provider));
            avatar.setCropEnabled(self);
            avatar.getImageReceiver().setCurrentAccount(account);
            AvatarDrawable placeholder = new AvatarDrawable();
            placeholder.setBackgroundClippedByParent(true);
            String display;
            if (peer instanceof TLRPC.User) {
                TLRPC.User user = (TLRPC.User) peer;
                placeholder.setInfo(account, user);
                display = UserObject.getUserName(user);
            } else if (peer instanceof TLRPC.Chat) {
                TLRPC.Chat chat = (TLRPC.Chat) peer;
                placeholder.setInfo(account, chat);
                display = chat.title;
            } else { display = title(); }
            avatar.setImage(ImageLocation.getForUserOrChat(account, peer, ImageLocation.TYPE_SMALL), "100_100", placeholder, peer);
            name = ExpressiveStyle.label(context, display, 17, colors.text, true);
            name.setSingleLine(true);
            name.setEllipsize(TextUtils.TruncateAt.END);
            subtitle = ExpressiveStyle.label(context, tr("Предпросмотр", "Live preview"), 12, colors.secondary, false);
            action1 = ExpressiveStyle.label(context, tr("Действия", "Actions"), 12, colors.text, true);
            action2 = ExpressiveStyle.label(context, tr("Медиа", "Media"), 12, colors.text, true);
            for (View child : new View[]{avatar, name, subtitle, action1, action2}) addView(child, new LayoutParams(-1, -1));
            action1.setGravity(Gravity.CENTER);
            action2.setGravity(Gravity.CENTER);
            if (nativeColor == null && BuiltInFeatures.profileAvatarPalette()) {
                AvatarPalette palette = new AvatarPalette(seed -> {
                    if (renderer.setAvatarPaletteSeed(seed)) refresh();
                });
                avatar.observeImage(receiver -> palette.update(receiver, true), palette::clear);
            }
        }
        void refresh() {
            renderer.setStudioStyle(draft);
            int ink = nativeColor == null ? Theme.getColor(Theme.key_profile_title, provider) : Color.WHITE;
            name.setTextColor(ink);
            subtitle.setTextColor(ink);
            int actionBg = renderer.colors.surface;
            for (TextView action : new TextView[]{action1, action2}) {
                action.setTextColor(renderer.colors.text);
                action.setBackground(ExpressiveStyle.shape(actionBg, 16, 16));
            }
            requestLayout();
            invalidate();
        }
        @Override protected void onDraw(Canvas canvas) {
            super.onDraw(canvas);
            if (nativeColor == null) {
                renderer.drawHeader(canvas, getWidth(), 0, getHeight() - dp(3));
            } else {
                int save = canvas.save();
                renderer.clipCard(canvas, getWidth(), 0, getHeight() - dp(3));
                boolean dark = Theme.isCurrentThemeDark();
                nativePaint.setShader(new LinearGradient(0, 0, getWidth(), getHeight(),
                        nativeColor.getBgColor1(dark), nativeColor.getBgColor2(dark), Shader.TileMode.CLAMP));
                canvas.drawRect(0, 0, getWidth(), getHeight(), nativePaint);
                renderer.drawWash(canvas, getWidth(), 0, getHeight(), true);
                canvas.restoreToCount(save);
            }
        }
        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            // Telegram's AlertDialog passes the window's height spec to a custom top view.
            // Measuring MATCH_PARENT children normally would crowd out the entire editor.
            int desiredHeight = dp(compact ? 100 : 174);
            int available = MeasureSpec.getSize(heightSpec);
            if (MeasureSpec.getMode(heightSpec) != MeasureSpec.UNSPECIFIED && available > 0) {
                desiredHeight = Math.min(desiredHeight, Math.min(available, Math.max(dp(72), available / 3)));
            }
            setMeasuredDimension(MeasureSpec.getSize(widthSpec), desiredHeight);
        }
        private void place(View view, int x, int y, int width, int height) {
            width = Math.max(0, width); height = Math.max(0, height);
            view.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
            view.layout(x, y, x + width, y + height);
        }
        @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
            int w = r - l, h = b - t;
            boolean small = h < dp(135);
            int position = ProfileStudioStyle.effectivePosition(draft, inheritedPosition);
            boolean center = position == BuiltInFeatures.AVATAR_CENTER;
            boolean tiny = h < dp(90);
            int size = dp(center ? small ? 32 : 58 : small ? 38 : 62);
            int inset = dp(31);
            int x = center ? (w - size) / 2 : position == BuiltInFeatures.AVATAR_RIGHT ? w - inset - size : inset;
            int textX = center ? dp(28) : position == BuiltInFeatures.AVATAR_RIGHT ? inset : x + size + dp(12);
            int textW = center ? w - dp(56) : w - dp(2 * 31 + 12) - size;
            int top = center ? dp(small ? 16 : 24) : small ? Math.max(dp(12), (h - size) / 2) : dp(36);
            place(avatar, x, top, size, size);
            name.setGravity(center ? Gravity.CENTER : Gravity.START | Gravity.CENTER_VERTICAL);
            subtitle.setGravity(center ? Gravity.CENTER : Gravity.START | Gravity.CENTER_VERTICAL);
            int nameY = center ? top + size + dp(3) : top;
            place(name, textX, nameY, textW, dp(small ? 20 : 24));
            subtitle.setVisibility(tiny ? View.GONE : View.VISIBLE);
            if (!tiny) place(subtitle, textX, nameY + dp(small ? 20 : 24), textW, dp(18));
            boolean list = ProfileStudioStyle.list(draft);
            int actionsY = h - dp(35);
            action1.setVisibility(small ? View.GONE : View.VISIBLE);
            action2.setVisibility(small || list ? View.GONE : View.VISIBLE);
            if (!small) {
                int gap = dp(6);
                int actionW = w - 2 * inset;
                place(action1, inset, actionsY, list ? actionW : (actionW - gap) / 2, dp(27));
                if (!list) place(action2, inset + (actionW + gap) / 2, actionsY, (actionW - gap) / 2, dp(27));
            }
        }
    }
}
