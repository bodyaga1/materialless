package app.exteraless.plugins.xposed;

import com.chaquo.python.PyObject;

import org.telegram.messenger.FileLog;

import java.lang.reflect.Method;
import java.util.Collections;
import java.util.List;

import de.robv.android.xposed.XC_MethodHook;

/**
 * Замена метода: Python-метод {@code replace_hooked_method(param)} вызывается ВМЕСТО
 * оригинала, его возвращаемое значение становится результатом (None -> null для
 * ссылочных типов). Гейтится только "before"-фильтрами.
 *
 * Наследуемся от XC_MethodHook, а не от XC_MethodReplacement, намеренно: у
 * XC_MethodReplacement.beforeHookedMethod (final) любой вылет из replaceHookedMethod
 * превращается в param.setThrowable — исключение улетит в вызывающий код приложения.
 * Нам это нельзя: при ошибке Python param не трогаем, и выполняется оригинальный метод.
 */
public class PyMethodReplacement extends XC_MethodHook {

    private final String pluginId;
    private final PyObject replaceCall;
    private final HookStats stats;
    private final List<HookFilter> beforeFilters;

    public PyMethodReplacement(String pluginId, PyObject handler) {
        this(pluginId, handler, PRIORITY_DEFAULT);
    }

    public PyMethodReplacement(String pluginId, PyObject handler, int priority) {
        this(pluginId, handler, priority, Collections.emptyList());
    }

    public PyMethodReplacement(String pluginId, PyObject handler, int priority,
                        List<HookFilter> beforeFilters) {
        super(priority);
        this.pluginId = pluginId;
        final int statId = HookStats.nextId();
        this.replaceCall = handler != null
                ? XposedHooks.bindHook(handler, "replace_hooked_method", statId) : null;
        this.stats = replaceCall != null ? new HookStats(statId, pluginId, "replace") : null;
        this.beforeFilters = beforeFilters;
    }

    void addTarget(java.lang.reflect.Member member) {
        if (stats != null) {
            stats.addTarget(member);
        }
    }

    @Override
    protected void beforeHookedMethod(MethodHookParam param) {
        final long epoch = XposedHooks.runtimeEpoch();
        if (!XposedHooks.canDispatch(pluginId, epoch) || replaceCall == null || !HookFilter.evaluateAll(pluginId, beforeFilters, param, false)) {
            return;
        }
        XposedHooks.PyResult result =
                XposedHooks.callPython(pluginId, replaceCall, param, stats, epoch);
        if (!result.ok || !XposedHooks.canDispatch(pluginId, epoch)) {
            return; // ошибка уже ушла в watchdog; param не тронут — выполнится оригинал
        }
        try {
            applyResult(param, result.value, epoch);
        } catch (Throwable t) {
            // Результат не сконвертировался в returnType — param не трогаем.
            if (XposedHooks.canDispatch(pluginId, epoch)) XposedHooks.reportError(pluginId, t);
            else FileLog.e("XposedHooks: stale replacement conversion failed for " + pluginId, t);
        }
    }

    /**
     * Поставить результат замены в param. Конвертация — через Chaquopy toJava под
     * точный returnType метода (Python int -> правильный примитив и т.п.).
     */
    private void applyResult(MethodHookParam param, PyObject pyResult, long epoch) {
        if (!(param.method instanceof Method)) {
            // Конструктор: объект уже аллоцирован, setResult бессмысленен — Xposed
            // не умеет подменять результат конструктора.
            return;
        }
        Class<?> returnType = ((Method) param.method).getReturnType();
        if (returnType == void.class || returnType == Void.class) {
            if (XposedHooks.canDispatch(pluginId, epoch)) param.setResult(null); // просто подавляем вызов оригинала
            return;
        }
        if (pyResult == null) { // Chaquopy может вернуть Java null для Python None
            setNullResult(param, returnType, epoch);
            return;
        }
        if (returnType.isPrimitive()) {
            if (!XposedHooks.canDispatch(pluginId, epoch)) return;
            if (pyResult.toJava(Object.class) == null) { // Python вернул None
                setNullResult(param, returnType, epoch);
                return;
            }
            // toJava(primitive.class) возвращает точный boxed-тип для unbox в бридже.
            if (!XposedHooks.canDispatch(pluginId, epoch)) return;
            Object converted = pyResult.toJava(returnType);
            if (XposedHooks.canDispatch(pluginId, epoch)) param.setResult(converted);
            return;
        }
        // Conversion may call Python or allow a concurrent permission edit.
        if (!XposedHooks.canDispatch(pluginId, epoch)) return;
        Object converted = pyResult.toJava(returnType); // None -> null для ссылочных типов
        if (XposedHooks.canDispatch(pluginId, epoch)) param.setResult(converted);
    }

    private void setNullResult(MethodHookParam param, Class<?> returnType, long epoch) {
        if (!XposedHooks.canDispatch(pluginId, epoch)) return;
        if (returnType.isPrimitive()) {
            // null в примитив не распакуется (NPE в бридже) — оставляем оригинал.
            FileLog.e("XposedHooks: replacement for " + param.method
                    + " returned None for primitive " + returnType + ", running original");
            return;
        }
        param.setResult(null);
    }
}
