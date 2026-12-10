package app.exteraless.appearance;

import android.animation.Animator;
import android.animation.AnimatorListenerAdapter;
import android.animation.ValueAnimator;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.PorterDuff;
import android.graphics.PorterDuffXfermode;
import android.graphics.RadialGradient;
import android.graphics.Shader;
import android.view.View;
import android.widget.FrameLayout;

import org.telegram.ui.Components.CubicBezierInterpolator;
import org.telegram.ui.Components.SpinningLogoView;

/**
 * Заставка запуска. Сверху лежит фон, по центру крутится логотип.
 * В конце печенька и самолётик плавно становятся прозрачными, а затем из центра
 * расходится мягкая дыра в фоне, пока он не исчезнет и не откроется список чатов.
 */
public class SplashRevealView extends FrameLayout {

    /** Доля радиуса градиента, внутри которой фон стёрт полностью. */
    private static final float SOLID = 0.55f;
    /** Логотип гаснет на отрезке [0, FADE_END] времени выхода, дыра растёт на [HOLE_START, 1]. */
    private static final float FADE_END = 0.38f;
    private static final float HOLE_START = 0.28f;

    private final int background;
    private final SpinningLogoView logo;
    private final Paint bgPaint = new Paint();
    private final Paint holePaint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RadialGradient gradient;
    private final Matrix matrix = new Matrix();
    private float hole;
    private ValueAnimator exitAnimator;
    private boolean finishing;

    public SplashRevealView(Context context, SpinningLogoView logo, int background) {
        super(context);
        this.logo = logo;
        this.background = background;
        setWillNotDraw(false);
        // дыра стирает только фон этого вью, а не то, что под ним
        setLayerType(LAYER_TYPE_HARDWARE, null);
        setClickable(true);
        bgPaint.setColor(background);
        gradient = new RadialGradient(0, 0, 1,
                new int[]{0xFF000000, 0xFF000000, 0x00000000},
                new float[]{0f, SOLID, 1f}, Shader.TileMode.CLAMP);
        holePaint.setShader(gradient);
        holePaint.setXfermode(new PorterDuffXfermode(PorterDuff.Mode.DST_OUT));
    }

    @Override
    protected void onDraw(Canvas canvas) {
        final int w = getWidth(), h = getHeight();
        canvas.drawRect(0, 0, w, h, bgPaint);
        if (hole > 0f) {
            final float cx = w / 2f, cy = h / 2f;
            // при hole = 1 край сплошной зоны уже за самым дальним углом
            final float maxRadius = (float) Math.hypot(cx, cy) / SOLID;
            final float r = Math.max(1f, hole * maxRadius);
            matrix.setScale(r, r);
            matrix.postTranslate(cx, cy);
            gradient.setLocalMatrix(matrix);
            canvas.drawRect(0, 0, w, h, holePaint);
        }
    }

    /** Запускает выход заставки; onEnd вызывается, когда фон полностью исчез. */
    public void playExit(Runnable onEnd) {
        if (exitAnimator != null) {
            return;
        }
        final CubicBezierInterpolator holeEase = CubicBezierInterpolator.EASE_OUT_QUINT;
        exitAnimator = ValueAnimator.ofFloat(0f, 1f);
        exitAnimator.setDuration(app.exteraless.features.BuiltInFeatures.splashExitMs());
        exitAnimator.addUpdateListener(a -> {
            final float t = (float) a.getAnimatedValue();
            final float fade = Math.min(1f, t / FADE_END);
            logo.setLogoAlpha(1f - fade);
            if (fade >= 1f && logo.getVisibility() == VISIBLE) {
                // логотип погас: убираем совсем (и вращение останавливается), чтобы от самолётика ничего не осталось
                logo.setVisibility(INVISIBLE);
            }
            final float holeT = Math.max(0f, (t - HOLE_START) / (1f - HOLE_START));
            hole = holeEase.getInterpolation(holeT);
            invalidate();
            // когда центр уже открыт, заставка больше не перехватывает нажатия:
            // «хвост» анимации почти не виден, а пальцем уже можно пользоваться
            if (hole > 0.5f && isClickable()) {
                setClickable(false);
            }
            // дыра дошла до углов: дальше фон и так прозрачен, завершаем сразу
            if (hole >= 0.995f && !finishing) {
                finishing = true;
                a.end();
            }
        });
        exitAnimator.addListener(new AnimatorListenerAdapter() {
            @Override
            public void onAnimationEnd(Animator animation) {
                setClickable(false);
                hole = 1f;
                logo.setLogoAlpha(0f);
                logo.setVisibility(GONE);
                removeAllViews();
                setLayerType(LAYER_TYPE_NONE, null);
                invalidate();
                if (onEnd != null) {
                    onEnd.run();
                }
            }
        });
        exitAnimator.start();
    }

    @Override
    protected void onDetachedFromWindow() {
        if (exitAnimator != null) {
            exitAnimator.removeAllListeners();
            exitAnimator.cancel();
            exitAnimator = null;
        }
        super.onDetachedFromWindow();
    }
}
