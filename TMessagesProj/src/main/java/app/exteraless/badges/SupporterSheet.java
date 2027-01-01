package app.exteraless.badges;

import static org.telegram.messenger.AndroidUtilities.dp;
import static app.exteraless.appearance.FloatingDockConfig.tr;

import android.content.Context;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.ImageView;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import app.exteraless.settingslist.ExpressiveStyle;
import app.exteraless.settingslist.ExpressiveActionSheet;

import org.telegram.messenger.MessagesController;
import org.telegram.messenger.R;
import org.telegram.messenger.UserConfig;
import org.telegram.messenger.UserObject;
import org.telegram.tgnet.TLRPC;
import org.telegram.ui.ActionBar.BaseFragment;
import org.telegram.ui.ActionBar.BottomSheet;
import org.telegram.ui.Components.LayoutHelper;
import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Stars.StarsIntroActivity;

import java.time.format.DateTimeFormatter;
import java.time.format.FormatStyle;
import java.util.Objects;

/** Full-bleed Materialless supporter detail, with a pinned action and scrollable details. */
public final class SupporterSheet extends BottomSheet {
    private final LinearLayout root;
    private final ExpressiveStyle style;
    private int blankSwipePointer = -1;
    private float blankDownX, blankDownY;
    private boolean blankDragging, blankSwipeOwned;

    public static void showSelf(BaseFragment fragment) {
        showCatalogue(fragment, true);
    }

    public static void showOwned(BaseFragment fragment, long displayId) {
        if (fragment == null || fragment.isFinished || fragment.isRemovingFromStack()) return;
        TLRPC.User self = UserConfig.getInstance(fragment.getCurrentAccount()).getCurrentUser();
        if (self == null || self.scam || self.fake || self.verified) return;
        SupporterBadge badge = BadgesRepository.INSTANCE.collectibleOf(self.id, displayId);
        if (badge != null) show(fragment, self, badge);
    }

    public static String kindName(SupporterBadge.Kind kind) {
        return switch (kind) {
            case TREE -> tr("Новогоднее печенье 2027", "New Year Cookie 2027");
            case ORBIT -> tr("Орбита", "Orbit");
            case GUITAR_YUI -> tr("Гитара Юи", "Yui's guitar");
            case GUITAR_MIO -> tr("Бас Мио", "Mio's bass");
            case GUITAR_AZUSA -> tr("Гитара Адзусы", "Azusa's guitar");
            case PIONEER -> tr("Первопроходец", "Pioneer");
            case CLAUDE_ORANGE -> tr("Claude Orange", "Claude Orange");
            case END_CRYSTAL -> tr("Кристалл Энда", "End Crystal");
            case TOTEM -> tr("Тотем бессмертия", "Totem of Undying");
            case SKIPPY -> tr("Скиппи", "Skippy");
            case GOLDEN_APPLE -> tr("Золотое яблоко", "Golden Apple");

            case SUPPORTER_SILVER -> tr("Серебряная печать поддержки", "Silver supporter seal");
            case SUPPORTER_GOLD -> tr("Золотая печать поддержки", "Gold supporter seal");
            case SUPPORTER_DIAMOND -> tr("Алмазная печать поддержки", "Diamond supporter seal");
            default -> tr("Печать materialless", "materialless seal");
        };
    }

    /** Preview the collection without falsely claiming ownership. */
    public static void showCollection(BaseFragment fragment) {
        showCatalogue(fragment, false);
    }

    private static void showCatalogue(BaseFragment fragment, boolean supportOnly) {
        if (fragment == null || fragment.isFinished || fragment.isRemovingFromStack()
                || fragment.getParentActivity() == null) return;
        ExpressiveActionSheet sheet = new ExpressiveActionSheet(fragment.getParentActivity(),
                fragment.getResourceProvider(), supportOnly ? tr("Поддержать проект", "Support the project")
                : tr("Коллекционные печати", "Collectible seals"));
        sheet.prioritizeContentScrolling();
        sheet.addSubtitle(supportOnly
                ? tr("Выбери фирменную печать за звёзды. Отправь подарок владельцу в Telegram, а команда выдаст печать вручную после проверки.",
                    "Choose a signature seal for Stars. Send the owner a Telegram gift; the team issues the seal manually after verifying it.")
                : tr("Фирменные коллекционные печати materialless", "Signature materialless collectible seals"));
        Context context = fragment.getParentActivity();
        ExpressiveStyle colors = new ExpressiveStyle(fragment.getResourceProvider());
        final int account = fragment.getCurrentAccount();
        final long sender = UserConfig.getInstance(account).getClientUserId();
        TLRPC.User self = UserConfig.getInstance(account).getCurrentUser();
        boolean own = self != null && !self.scam && !self.fake && !self.verified;
        Iterable<SupporterBadge.Kind> kinds = supportOnly ? SupporterOffers.KINDS
                : java.util.Arrays.asList(SupporterBadge.Kind.availableKinds());
        for (SupporterBadge.Kind kind : kinds) {
            LinearLayout row = new LinearLayout(context);
            row.setOrientation(LinearLayout.HORIZONTAL);
            row.setGravity(Gravity.CENTER_VERTICAL | Gravity.START);
            row.setLayoutDirection(org.telegram.messenger.LocaleController.isRTL ? View.LAYOUT_DIRECTION_RTL : View.LAYOUT_DIRECTION_LTR);
            row.setPaddingRelative(dp(12), dp(10), dp(12), dp(10));
            row.setBackground(app.exteraless.appearance.PressMorph.Surface.flat(row,
                    ExpressiveStyle.mix(colors.surface, colors.primary, .09f), colors.text, 13, 24));
            ImageView image = new ImageView(context);
            image.setImageBitmap(SupporterSealDrawable.thumbnail(context, kind));
            image.setScaleType(ImageView.ScaleType.FIT_CENTER);
            image.setImportantForAccessibility(View.IMPORTANT_FOR_ACCESSIBILITY_NO);
            row.addView(image, LayoutHelper.createLinear(66, 66));
            LinearLayout labels = new LinearLayout(context);
            labels.setOrientation(LinearLayout.VERTICAL);
            labels.setPaddingRelative(dp(14), 0, 0, 0);
            labels.addView(ExpressiveStyle.label(context, kindName(kind), 17, colors.text, true));
            final int price = SupporterOffers.price(kind);
            if (price > 0) {
                TextView priceLabel = ExpressiveStyle.label(context, StarsIntroActivity.replaceStarsWithPlain(price + " ⭐", .8f), 16,
                        ExpressiveStyle.ink(colors.primary), true);
                priceLabel.setPaddingRelative(dp(12), dp(5), dp(12), dp(5));
                priceLabel.setBackground(ExpressiveStyle.shape(colors.primary, 20, 20));
                labels.addView(priceLabel, LayoutHelper.createLinear(-2, -2, Gravity.START, 0, 5, 0, 0));
                if (own && BadgesRepository.INSTANCE.collectibleOf(sender, kind.displayId) != null) {
                    labels.addView(ExpressiveStyle.label(context, tr("Уже в твоей коллекции", "Already in your collection"),
                            13, colors.secondary, false), LayoutHelper.createLinear(-1, -2, 0, 4, 0, 0));
                }
            } else {
                labels.addView(ExpressiveStyle.label(context, kind == SupporterBadge.Kind.TREE
                        ? tr("Новогодняя серия", "New Year collection")
                        : kind == SupporterBadge.Kind.PIONEER ? tr("За раннее участие", "Early participation")
                        : kind.isGuitar() ? tr("Коллекция K-ON!", "K-ON! collection")
                        : kind.isModelCollectible() || kind == SupporterBadge.Kind.CLAUDE_ORANGE ? tr("Коллекционная печать", "Collectible seal")
                        : tr("Печать сообщества", "Community collectible"), 14, colors.secondary, false));
            }
            row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
            row.setOnClickListener(v -> {
                if (sheet.isDismissed() || !sameAccount(fragment, account, sender)) return;
                sheet.dismiss();
                showKind(fragment, kind);
            });
            sheet.addContentView(row);
        }
        fragment.showDialog(sheet);
    }

    private static boolean sameAccount(BaseFragment fragment, int account, long sender) {
        return fragment != null && !fragment.isFinished && !fragment.isRemovingFromStack()
                && fragment.getParentActivity() != null && fragment.getCurrentAccount() == account
                && UserConfig.selectedAccount == account
                && UserConfig.getInstance(account).getClientUserId() == sender;
    }

    private static boolean isOwnerProfile(TLRPC.User user) {
        return user != null && user.id == SupporterOffers.OWNER_ID && !user.min && !user.bot
                && !user.scam && !user.fake && !UserObject.isDeleted(user);
    }

    /** A public username can change. Fetch it through Telegram, but navigate only to the pinned ID. */
    private static void openSupportOwner(BaseFragment fragment, int account, long sender) {
        if (!sameAccount(fragment, account, sender) || sender == 0) return;
        MessagesController controller = MessagesController.getInstance(account);
        TLRPC.User user = sender == SupporterOffers.OWNER_ID
                ? UserConfig.getInstance(account).getCurrentUser() : controller.getUser(SupporterOffers.OWNER_ID);
        if (isOwnerProfile(user)) {
            controller.openChatOrProfileWith(user, null, fragment, 0, false);
            return;
        }
        controller.getUserNameResolver().resolve(SupporterOffers.OWNER_USERNAME, null, true, peerId -> {
            if (!sameAccount(fragment, account, sender) || fragment.isPaused()) return;
            TLRPC.User resolved = peerId != null && peerId == SupporterOffers.OWNER_ID
                    ? controller.getUser(peerId) : null;
            if (isOwnerProfile(resolved)) {
                controller.openChatOrProfileWith(resolved, null, fragment, 0, false);
            } else {
                ExpressiveActionSheet sheet = ExpressiveActionSheet.createIconConfirmation(
                        fragment.getParentActivity(), fragment.getResourceProvider(),
                        tr("Профиль владельца не подтверждён", "Owner profile not verified"), R.drawable.msg_info,
                        tr("Открой официальный канал @oppochatt и уточни контакт владельца (Telegram ID " + SupporterOffers.OWNER_ID
                                + "). Не отправляй подарок на другой аккаунт.",
                            "Open the official @oppochatt channel and check the owner's contact (Telegram ID " + SupporterOffers.OWNER_ID
                                + "). Do not send a gift to another account."),
                        tr("Отмена", "Cancel"), tr("Открыть канал", "Open channel"),
                        () -> {
                            if (sameAccount(fragment, account, sender)) controller.openByUserName("oppochatt", fragment, 1);
                        });
                fragment.showDialog(sheet);
            }
        });
    }

    private static String[] supportInstructions(SupporterBadge.Kind kind) {
        int price = SupporterOffers.price(kind);
        String owner = "@" + SupporterOffers.OWNER_USERNAME;
        String name = kindName(kind);
        return new String[] {
                tr("Отправь " + owner + " обычный подарок Telegram за " + price
                        + " ⭐. Если такой стоимости нет, сначала уточни у владельца.",
                        "Send " + owner + " a regular Telegram gift worth " + price
                        + " ⭐. If that price is unavailable, contact the owner first."),
                tr("В сообщении к подарку укажи «" + name + "». Не скрывай отправителя.",
                        "Write “" + name + "” in the gift message. Don't hide the sender."),
                tr("После проверки подарка команда вручную выдаст номерную печать в твою коллекцию.",
                        "After verifying the gift, the team will manually grant your numbered seal.")
        };
    }

    private static void showKind(BaseFragment fragment, SupporterBadge.Kind kind) {
        if (fragment.isFinished || fragment.isRemovingFromStack() || fragment.getParentActivity() == null) return;
        TLRPC.User self = UserConfig.getInstance(fragment.getCurrentAccount()).getCurrentUser();
        SupporterBadge badge = self == null || self.scam || self.fake || self.verified ? null
                : BadgesRepository.INSTANCE.collectibleOf(self.id, kind.displayId);
        show(fragment, self, badge, kind);
    }

    public static void show(BaseFragment fragment, TLRPC.User user, SupporterBadge badge) {
        show(fragment, user, badge, badge == null ? SupporterBadge.Kind.SUPPORTER : badge.kind);
    }

    private static void show(BaseFragment fragment, TLRPC.User user, SupporterBadge badge, SupporterBadge.Kind kind) {
        if (fragment == null || fragment.isFinished || fragment.isRemovingFromStack()
                || fragment.getParentActivity() == null) return;
        if (!kind.isAvailable()) return;
        if (badge != null && (user == null || user.scam || user.fake || user.verified
                || !badge.equals(BadgesRepository.INSTANCE.collectibleOf(user.id, kind.displayId)))) return;
        fragment.showDialog(new SupporterSheet(fragment, user, badge, kind, false));
    }

    static void showClaimed(BaseFragment fragment, TLRPC.User user, SupporterBadge badge) {
        if (fragment == null || fragment.isFinished || fragment.isRemovingFromStack() || fragment.getParentActivity() == null
                || user == null || user.scam || user.fake || user.verified || badge == null
                || UserConfig.getInstance(fragment.getCurrentAccount()).getClientUserId() != user.id
                || badge.kind != SupporterBadge.Kind.TREE
                || !badge.equals(BadgesRepository.INSTANCE.collectibleOf(user.id, badge.kind.displayId))) return;
        fragment.showDialog(new SupporterSheet(fragment, user, badge, badge.kind, true));
    }

    private SupporterSheet(BaseFragment fragment, TLRPC.User user, SupporterBadge badge, SupporterBadge.Kind kind, boolean claimed) {
        super(fragment.getParentActivity(), false, fragment.getResourceProvider());
        Context context = getContext();
        style = new ExpressiveStyle(fragment.getResourceProvider());
        setApplyTopPadding(false);
        setApplyBottomPadding(false);
        setCanDismissWithSwipe(false);
        fullWidth = true;
        occupyNavigationBar = true;
        drawNavigationBar = false;
        backgroundPaddingLeft = backgroundPaddingTop = 0;
        setDimBehindAlpha(0x99);
        setBackgroundColor(style.surface);
        setOverlayNavBarColor(style.surface);
        containerView = new FrameLayout(context);
        containerView.setBackground(ExpressiveStyle.shape(style.surface, 32, 0));
        setAllowNestedScroll(false); // content scrolling must never drag the parent sheet

        root = new LinearLayout(context) {
            private final BadgesRepository.Listener listener = () -> {
                if (badge != null && user != null && !Objects.equals(badge, BadgesRepository.INSTANCE.collectibleOf(user.id, kind.displayId))) dismiss();
            };
            @Override protected void onAttachedToWindow() {
                super.onAttachedToWindow();
                if (badge != null) BadgesRepository.INSTANCE.addListener(listener);
            }
            @Override protected void onDetachedFromWindow() {
                BadgesRepository.INSTANCE.removeListener(listener);
                super.onDetachedFromWindow();
            }
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                int limit = MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED ? dp(690) : MeasureSpec.getSize(heightSpec);
                int height = Math.min(dp(690), Math.round(limit * .89f));
                super.onMeasure(widthSpec, MeasureSpec.makeMeasureSpec(height, MeasureSpec.EXACTLY));
            }
        };
        root.setOrientation(LinearLayout.VERTICAL);
        root.setPadding(dp(16), dp(12), dp(16), dp(12));

        FrameLayout gripArea = new FrameLayout(context);
        View grip = new View(context);
        grip.setBackground(ExpressiveStyle.shape(style.outline, 4, 4));
        gripArea.addView(grip, LayoutHelper.createFrame(32, 4, Gravity.CENTER_HORIZONTAL | Gravity.TOP));
        root.addView(gripArea, LayoutHelper.createLinear(-1, 24));

        ScrollView scroll = new ScrollView(context);
        scroll.setVerticalScrollBarEnabled(false);
        scroll.setClipToPadding(false);
        root.addView(scroll, new LinearLayout.LayoutParams(-1, 0, 1));
        LinearLayout content = new LinearLayout(context);
        content.setOrientation(LinearLayout.VERTICAL);
        scroll.addView(content, new ScrollView.LayoutParams(-1, -2));

        SupporterSealView seal = new SupporterSealView(context, badge, kind, fragment.getResourceProvider());
        if (claimed) seal.setCelebration();
        seal.setDetailPreview();
        int height = Math.min(kind.isModelCollectible() ? 272 : 244, Math.max(164, (int) (org.telegram.messenger.AndroidUtilities.displaySize.y /
                org.telegram.messenger.AndroidUtilities.density * (kind.isModelCollectible() ? .32f : .29f))));
        content.addView(seal, LayoutHelper.createLinear(-1, height));
        TextView hint = centered(context, tr("Проведи пальцем, чтобы вращать", "Drag to rotate"), 12, style.secondary, false);
        content.addView(hint, LayoutHelper.createLinear(-1, -2, 0, 0, 0, 12));

        final int supportPrice = SupporterOffers.price(kind);
        boolean supporter = supportPrice > 0;
        TextView serial = centered(context, badge == null ? kindName(kind)
                : (kind == SupporterBadge.Kind.SUPPORTER ? tr("Печать ", "Seal ") : kindName(kind) + " ") + badge.label(),
                16, ExpressiveStyle.ink(style.primary), true);
        serial.setBackground(ExpressiveStyle.shape(style.primary, 40, 40));
        serial.setPadding(dp(18), dp(8), dp(18), dp(8));
        LinearLayout.LayoutParams pill = LayoutHelper.createLinear(-2, -2, Gravity.CENTER_HORIZONTAL, 0, 0, 0, 14);
        content.addView(serial, pill);

        String title = claimed ? tr("С Новым годом! Ёлочка твоя", "Happy New Year! The tree is yours")
                : supporter
                ? (badge == null ? tr("Поддержи materialless", "Support materialless")
                : tr(UserObject.getUserName(user) + " поддерживает materialless", UserObject.getUserName(user) + " supports materialless"))
                : badge == null ? tr("Предпросмотр коллекции", "Collection preview")
                : tr("В коллекции у " + UserObject.getUserName(user), UserObject.getUserName(user) + " owns this seal");
        TextView heading = centered(context, title, 26, style.text, true);
        content.addView(heading, LayoutHelper.createLinear(-1, -2, 4, 0, 4, 8));

        if (badge != null) {
            String date = badge.since.format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM));
            content.addView(centered(context, (supporter ? tr("Поддерживает с ", "Supporting since ") :
                    tr("Получена ", "Received ")) + date, 14, style.secondary, false),
                    LayoutHelper.createLinear(-1, -2, 0, 0, 0, 14));
        }
        TextView subtitle = centered(context, supporter ? StarsIntroActivity.replaceStarsWithPlain(supportPrice + " ⭐ · " + tr("Значок поддержки проекта", "A badge of support"), .85f) :
                kind == SupporterBadge.Kind.TREE ? tr("Новогодняя серия 2027", "New Year 2027 collection") :
                        kind == SupporterBadge.Kind.PIONEER ? tr("За раннее участие", "Early participation") :
                        kind.isGuitar() ? tr("Коллекция K-ON!", "K-ON! collection") : kind.isModelCollectible() || kind == SupporterBadge.Kind.CLAUDE_ORANGE ? tr("Коллекционная печать", "Collectible seal") : tr("Печать сообщества", "Community collectible"), 17, style.text, true);
        content.addView(subtitle, LayoutHelper.createLinear(-1, -2, 0, 4, 0, 12));
        perk(content, R.drawable.msg_emoji_gem, tr("Номерная печать", "Numbered seal"),
                tr("Персональный значок рядом с именем, видимый в materialless.", "A personal badge beside your name, visible in materialless."), true, false);
        perk(content, R.drawable.msg_palette, tr("Объёмный дизайн", "Three-dimensional design"),
                tr("Вращай фирменную печать и рассматривай её с любой стороны.", "Rotate the signature seal to see it from every side."), false, supporter);
        if (supporter) {
            content.addView(centered(context, tr("Как получить", "How to get it"), 20, style.text, true),
                    LayoutHelper.createLinear(-1, -2, 0, 20, 0, 12));
            String[] instructions = supportInstructions(kind);
            perk(content, R.drawable.msg_gift_premium, tr("Сделать пожертвование", "Make a donation"),
                    StarsIntroActivity.replaceStarsWithPlain(instructions[0], .7f), true, false);
            perk(content, R.drawable.msg_send, tr("Указать печать", "Specify the seal"),
                    instructions[1], false, false);
            perk(content, R.drawable.msg_emoji_gem, tr("Получить печать", "Receive your seal"),
                    instructions[2], false, true);
        } else {
            perk(content, R.drawable.msg_info, tr("Коллекционная серия", "Collectible series"),
                    kind == SupporterBadge.Kind.TREE
                            ? (NewYearClaims.configured()
                                ? tr("Бесплатная памятная печать. Выдача с 31 декабря по 14 января (UTC), владение навсегда.",
                                    "A free commemorative seal. Claim from December 31 to January 14 (UTC), keep it forever.")
                                : tr("Памятная печать к Новому году. Выдаётся командой проекта.", "A New Year commemorative seal, issued by the project team."))
                            : kind == SupporterBadge.Kind.PIONEER
                                ? tr("Персональная непередаваемая печать. Команда выдаёт её вручную после проверки датированного доказательства участия именно этого аккаунта в ранних версиях materialless по условиям проекта. Анонимная статистика и самоотчёт не подтверждают право на печать.", "A personal nontransferable seal. The team grants it manually after reviewing dated evidence of this account's participation in early materialless versions under the project's eligibility rules. Anonymous statistics and self-reports do not establish eligibility.")
                            : kind.isGuitar()
                                ? tr("Музыкальная коллекция, вдохновлённая K-ON! Выдаётся командой проекта.", "A musical collection inspired by K-ON!, issued by the project team.")
                                : kind.isModelCollectible() ? tr("Новая коллекционная печать. Для выдачи требуется подписанный каталог команды проекта.", "New collectible seal. Issuance requires the project team’s signed catalogue.")
                                : kind == SupporterBadge.Kind.CLAUDE_ORANGE ? tr("Коллекционная печать Claude Orange. Выдаётся командой проекта.", "Claude Orange collectible, issued by the project team.")
                                : tr("Печать для тестировщиков и участников сообщества, выдаётся командой проекта.", "A seal for testers and community contributors, issued by the project team."), false, true);
        }

        final int account = fragment.getCurrentAccount();
        final long sender = UserConfig.getInstance(account).getClientUserId();
        boolean canSupport = supporter && sender != 0;
        TextView action = centered(context, canSupport ? tr("Пожертвовать", "Donate")
                : tr("Закрыть", "Close"), 16, ExpressiveStyle.ink(style.primary), true);
        action.setMinimumHeight(dp(54));
        action.setPadding(dp(12), dp(12), dp(12), dp(12));
        action.setBackground(app.exteraless.appearance.PressMorph.Surface.flat(action, style.primary, ExpressiveStyle.ink(style.primary), 13, 40));
        action.setOnClickListener(v -> {
            if (isDismissed() || !sameAccount(fragment, account, sender)) return;
            dismiss();
            if (canSupport) openSupportOwner(fragment, account, sender);
        });
        root.addView(action, LayoutHelper.createLinear(-1, -2, 0, 12, 0, 0));
        // Only the handle and empty margins may own a sheet-closing gesture.
        // ScrollView and the 3D model retain their entire touch rectangles.
        root.setOnTouchListener((v, event) -> handleBlankSwipe(event, scroll, action));
        setCustomView(root);
    }

    private static boolean containsTouch(View view, float x, float y) {
        return x >= view.getLeft() && x < view.getRight() && y >= view.getTop() && y < view.getBottom();
    }

    private boolean handleBlankSwipe(MotionEvent event, View scroll, View action) {
        if (isDismissed()) return false;
        int type = event.getActionMasked();
        if (type == MotionEvent.ACTION_DOWN) {
            blankSwipePointer = -1;
            blankDragging = false;
            blankSwipeOwned = false;
            if (event.getPointerCount() != 1 || containsTouch(scroll, event.getX(), event.getY())
                    || containsTouch(action, event.getX(), event.getY())
                    || containerView.getTranslationY() > dp(2)) return false;
            containerView.animate().cancel();
            blankSwipeOwned = true;
            blankSwipePointer = event.getPointerId(0);
            blankDownX = event.getRawX();
            blankDownY = event.getRawY();
            return true;
        }
        if (!blankSwipeOwned) return false;
        // A rejected gesture still belongs to the blank area until the finger lifts.
        if (blankSwipePointer < 0) {
            if (type == MotionEvent.ACTION_UP || type == MotionEvent.ACTION_CANCEL) blankSwipeOwned = false;
            return true;
        }
        if (type == MotionEvent.ACTION_CANCEL || event.getPointerCount() != 1
                || event.getPointerId(0) != blankSwipePointer) {
            finishBlankSwipe(false);
            if (type == MotionEvent.ACTION_CANCEL) blankSwipeOwned = false;
            return true;
        }
        float dx = event.getRawX() - blankDownX;
        float dy = event.getRawY() - blankDownY;
        int slop = ViewConfiguration.get(getContext()).getScaledTouchSlop();
        if (type == MotionEvent.ACTION_MOVE) {
            if (!blankDragging && Math.max(Math.abs(dx), Math.abs(dy)) > slop) {
                if (dy <= slop || dy < Math.abs(dx) * 1.5f) {
                    finishBlankSwipe(false);
                    return true;
                }
                blankDragging = true;
            }
            if (blankDragging) {
                containerView.setTranslationY(Math.max(0, Math.min(containerView.getHeight(), dy - slop)));
                onContainerViewTranslation();
                getContainer().invalidate();
            }
            return true;
        }
        if (type == MotionEvent.ACTION_UP) {
            blankSwipeOwned = false;
            finishBlankSwipe(blankDragging && dy >= dp(72) && dy > Math.abs(dx) * 1.5f);
            return true;
        }
        return true;
    }

    private void finishBlankSwipe(boolean close) {
        blankSwipePointer = -1;
        blankDragging = false;
        if (close) {
            dismiss();
        } else if (containerView.getTranslationY() > 0) {
            containerView.animate().translationY(0).setDuration(180)
                    .setInterpolator(CubicBezierInterpolator.EASE_OUT_QUINT)
                    .setUpdateListener(a -> {
                        onContainerViewTranslation();
                        getContainer().invalidate();
                    }).start();
        }
    }

    @Override public void dismiss() {
        if (containerView != null) containerView.animate().cancel();
        super.dismiss();
    }

    @Override public int getLeftInset() { return 0; }
    @Override public int getRightInset() { return 0; }
    @Override protected void onInsetsChanged() {
        super.onInsetsChanged();
        if (root != null) root.setPadding(dp(16) + super.getLeftInset(), dp(12),
                dp(16) + super.getRightInset(), dp(12) + getSystemBottomInset());
    }

    private static TextView centered(Context context, CharSequence text, int sp, int color, boolean bold) {
        TextView label = ExpressiveStyle.label(context, text, sp, color, bold);
        label.setGravity(Gravity.CENTER);
        return label;
    }

    private void perk(LinearLayout content, int res, String title, CharSequence subtitle, boolean first, boolean last) {
        Context context = content.getContext();
        LinearLayout row = new LinearLayout(context);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setPaddingRelative(dp(14), dp(14), dp(14), dp(14));
        row.setBackground(ExpressiveStyle.shape(ExpressiveStyle.mix(style.surface, style.primary, .09f),
                first ? 24 : 5, last ? 24 : 5));
        ImageView icon = new ImageView(context);
        icon.setImageResource(res);
        int fill = style.pastel(0);
        icon.setColorFilter(ExpressiveStyle.ink(fill));
        icon.setBackground(ExpressiveStyle.shape(fill, 22, 22));
        icon.setPadding(dp(10), dp(10), dp(10), dp(10));
        row.addView(icon, LayoutHelper.createLinear(44, 44));
        LinearLayout labels = new LinearLayout(context);
        labels.setOrientation(LinearLayout.VERTICAL);
        labels.setPaddingRelative(dp(12), 0, 0, 0);
        labels.addView(ExpressiveStyle.label(context, title, 16, style.text, true));
        labels.addView(ExpressiveStyle.label(context, subtitle, 14, style.secondary, false),
                LayoutHelper.createLinear(-1, -2, 0, 4, 0, 0));
        row.addView(labels, new LinearLayout.LayoutParams(0, -2, 1));
        content.addView(row, LayoutHelper.createLinear(-1, -2, 0, first ? 0 : 3, 0, last ? 4 : 0));
    }
}
