package app.exteraless.plugins.xposed;

import com.chaquo.python.PyObject;
import org.telegram.ui.ActionBar.ActionBar;

import java.util.Collections;
import java.util.List;

import de.robv.android.xposed.XC_MethodHook;

/**
 * before/after-хук: вызывает Python-методы {@code before_hooked_method(param)} и
 * {@code after_hooked_method(param)}. Отсутствующий метод и пустой метод, унаследованный
 * от MethodHook, не вызываются: это решается один раз при регистрации. MethodHookParam передаётся в Python как есть,
 * Chaquopy оборачивает его в прокси (param.thisObject, param.args, param.getResult(),
 * param.setResult(...) доступны из Python).
 *
 * Фильтры считаются на Java-стороне ДО входа в Python: "before"-фильтры гейтят
 * before_hooked_method, "after"-фильтры — after_hooked_method.
 */
public class PyMethodHook extends XC_MethodHook {

    private final String pluginId;
    private final ThreadLocal<java.util.IdentityHashMap<MethodHookParam, ActionBar.UnreadImageView>> badgeDraws = new ThreadLocal<>();
    private final ThreadLocal<java.util.IdentityHashMap<MethodHookParam, Long>> afterAdmissions = new ThreadLocal<>();
    private final PyObject handler;
    private final PyObject beforeCall;
    private final PyObject afterCall;
    private final HookStats beforeStats;
    private final HookStats afterStats;
    private final List<HookFilter> beforeFilters;
    private final List<HookFilter> afterFilters;

    public PyMethodHook(String pluginId, PyObject handler) {
        this(pluginId, handler, PRIORITY_DEFAULT, true, true);
    }

    public PyMethodHook(String pluginId, PyObject handler, int priority) {
        this(pluginId, handler, priority, true, true);
    }

    public PyMethodHook(String pluginId, PyObject handler, boolean before, boolean after) {
        this(pluginId, handler, PRIORITY_DEFAULT, before, after);
    }

    public PyMethodHook(String pluginId, PyObject handler, int priority,
                 boolean before, boolean after) {
        this(pluginId, handler, priority, before, after,
                Collections.emptyList(), Collections.emptyList());
    }

    public PyMethodHook(String pluginId, PyObject handler, int priority,
                 List<HookFilter> beforeFilters, List<HookFilter> afterFilters) {
        this(pluginId, handler, priority, true, true, beforeFilters, afterFilters);
    }

    private PyMethodHook(String pluginId, PyObject handler, int priority,
                 boolean before, boolean after,
                 List<HookFilter> beforeFilters, List<HookFilter> afterFilters) {
        super(priority);
        this.pluginId = pluginId;
        this.handler = handler;
        final int beforeId = HookStats.nextId();
        final int afterId = HookStats.nextId();
        this.beforeCall = before && handler != null
                ? XposedHooks.bindHook(handler, "before_hooked_method", beforeId) : null;
        this.afterCall = after && handler != null
                ? XposedHooks.bindHook(handler, "after_hooked_method", afterId) : null;
        this.beforeStats = beforeCall != null ? new HookStats(beforeId, pluginId, "before") : null;
        this.afterStats = afterCall != null ? new HookStats(afterId, pluginId, "after") : null;
        this.beforeFilters = beforeFilters;
        this.afterFilters = afterFilters;
    }

    private Long takeAfterAdmission(MethodHookParam param) {
        java.util.IdentityHashMap<MethodHookParam, Long> admissions = afterAdmissions.get();
        if (admissions == null) return null;
        Long epoch = admissions.remove(param);
        if (admissions.isEmpty()) afterAdmissions.remove();
        return epoch;
    }

    private void rememberAfterAdmission(MethodHookParam param, long epoch) {
        java.util.IdentityHashMap<MethodHookParam, Long> admissions = afterAdmissions.get();
        if (admissions == null) {
            admissions = new java.util.IdentityHashMap<>();
            afterAdmissions.set(admissions);
        }
        admissions.put(param, epoch);
    }

    @Override
    protected void beforeHookedMethod(MethodHookParam param) {
        final long epoch = XposedHooks.runtimeEpoch();
        // Xposed calls before even for after-only hooks. Pair by exact invocation
        // identity, not current mode at after time (an OFF->ON can retire this hook).
        if (afterCall != null) takeAfterAdmission(param);
        if (!XposedHooks.canDispatch(pluginId, epoch)) return;
        if (afterCall != null) rememberAfterAdmission(param, epoch);
        if (afterCall != null && param.thisObject instanceof ActionBar.UnreadImageView
                && param.method != null && "onDraw".equals(param.method.getName())
                && HookFilter.evaluateAll(pluginId, afterFilters, param, false)
                && XposedHooks.canDispatch(pluginId, epoch) && ownsUnreadBadge(param.thisObject)) {
            ActionBar.UnreadImageView view = (ActionBar.UnreadImageView) param.thisObject;
            java.util.IdentityHashMap<MethodHookParam, ActionBar.UnreadImageView> draws = badgeDraws.get();
            if (draws == null) {
                draws = new java.util.IdentityHashMap<>();
                badgeDraws.set(draws);
            }
            draws.put(param, view);
            view.beginPluginUnreadBadge();
        }
        if (beforeCall != null && HookFilter.evaluateAll(pluginId, beforeFilters, param, false)) {
            XposedHooks.PyResult result = XposedHooks.callPython(pluginId, beforeCall, param, beforeStats, epoch);
            // Coercion is cleanup for an entered hook that may already have
            // mutated the param, not work for a denied/no-op callback.
            if (result.invoked) HookNumbers.coerce(param);
        }
    }

    @Override
    protected void afterHookedMethod(MethodHookParam param) {
        try {
            final Long epoch = takeAfterAdmission(param);
            if (epoch != null && XposedHooks.canDispatch(pluginId, epoch) && afterCall != null && HookFilter.evaluateAll(pluginId, afterFilters, param, true)) {
                XposedHooks.PyResult result = XposedHooks.callPython(pluginId, afterCall, param, afterStats, epoch);
                if (result.invoked) HookNumbers.coerce(param);
            }
        } finally {
            java.util.IdentityHashMap<MethodHookParam, ActionBar.UnreadImageView> draws = badgeDraws.get();
            if (draws != null) {
                ActionBar.UnreadImageView view = draws.remove(param);
                if (view != null) {
                    view.endPluginUnreadBadge();
                }
                if (draws.isEmpty()) {
                    badgeDraws.remove();
                }
            }
        }
    }

    void addTarget(java.lang.reflect.Member member) {
        if (beforeStats != null) {
            beforeStats.addTarget(member);
        }
        if (afterStats != null) {
            afterStats.addTarget(member);
        }
    }

    private PyObject badgePlugin;
    private boolean badgePluginResolved;

    private boolean ownsUnreadBadge(Object view) {
        try {
            if (!badgePluginResolved) {
                badgePlugin = handler.get("plugin");
                badgePluginResolved = true;
            }
            PyObject plugin = badgePlugin;
            if (plugin == null) {
                return false;
            }
            PyObject target = plugin.get("current_back_button");
            PyObject count = plugin.get("unread_count");
            return target != null && target.toJava(Object.class) == view
                    && count != null && count.toInt() > 0;
        } catch (RuntimeException ignored) {
            return false;
        }
    }
}
