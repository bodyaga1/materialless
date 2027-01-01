import java.util.concurrent.ConcurrentHashMap
import java.util.Arrays
import java.util.Locale
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.reflect.KProperty
import kotlinx.coroutines.*

object TextUtils { fun isEmpty(value: String?) = value.isNullOrEmpty() }
object FileLog { fun e(e: Exception) { throw e } }
object LocaleController {
    class LocaleInfo(val pluralLangCode: String)
    val languages = mutableListOf(LocaleInfo("de"), LocaleInfo("en"), LocaleInfo("fr"))
    var currentLocale = Locale.FRENCH
    fun getInstance() = this
}
object R { object string { const val Default = 1; const val More = 2 } }
fun getString(id: Int) = if (id == R.string.Default) "Default" else "More"
class View { val context = Context() }
class Context
object Theme { const val ACTION_BAR_WHITE_SELECTOR_COLOR = 0 }
open class ActionBarMenuItem(ctx: Context, parent: Any?, color: Int, text: Int) {
    companion object { lateinit var active: ActionBarMenuItem }
    var isShowOnTop = false
    var isVerticalScrollBarEnabled = false
    val items = mutableListOf<Pair<Int, CharSequence>>()
    private lateinit var click: (Int) -> Unit
    fun setAnchor(view: View) {}
    fun addSubItem(id: Int, name: CharSequence) { items.add(id to name) }
    fun removeAllSubItems() = items.clear()
    fun setDelegate(callback: (Int) -> Unit) { click = callback }
    fun toggleSubMenu() { active = this }
    fun select(position: Int) { click(items[position].first) }
}
// DELEGATE
// POPUP
// LOCALES
object TelegramAPITranslator {
    // CONVERSION
}
object NaConfig {
    val preferredTranslateTargetLangList = mutableListOf<String>()
    val translatorMode = this
    fun Int() = 0
}
object NekoConfig {
    val translationProvider = this
    val translateToLang = this
    var provider = 3
    fun Int() = provider
    fun String() = ""
}
object Translator {
    fun captureAccount(account: Int = 0): kotlin.coroutines.CoroutineContext = kotlin.coroutines.EmptyCoroutineContext
    // LANGUAGES
    // PICKER
    var fail = false
    var cancel = false
    val providers = mutableListOf<Int>()
    suspend fun translate(locale: Locale, text: String, provider: Int): String {
        providers.add(provider)
        if (cancel) AlertUtil.last.cancel()
        if (fail) error("offline")
        return "translated"
    }
}
object MessageHelper {
    fun shouldKeepOriginalForManualTranslation(mode: Int) = false
    fun buildTranslatedDisplayText(text: String, result: String, append: Boolean) = result
}
// Unconfined dispatch keeps the real Job and cancellation behaviour synchronous in the harness.
object Dispatchers {
    val Main = kotlinx.coroutines.Dispatchers.Unconfined
    val IO = Main
}
class Progress {
    var showing = false
    lateinit var cancelAction: () -> Unit
    fun show() { showing = true }
    fun setOnCancelListener(listener: () -> Unit) { cancelAction = listener }
    fun uDismiss() { showing = false }
    fun cancel() { showing = false; cancelAction() }
}
object AlertUtil {
    lateinit var last: Progress
    var error: String? = null
    var result: String? = null
    var retry: (() -> Unit)? = null
    fun showProgress(ctx: Context) = Progress().also { last = it }
    fun showCopyAlert(ctx: Context, value: String) { result = value }
    fun showTransFailedDialog(ctx: Context, unsupported: Boolean, message: String, action: () -> Unit) {
        error = message
        retry = action
    }
}
// DIALOG

fun main(args: Array<String>) {
    var picked: Locale? = null
    fun open(input: Boolean = false): ActionBarMenuItem {
        Translator.showTargetLangSelect(View(), input) { picked = it }
        return ActionBarMenuItem.active
    }
    when (args.single()) {
        "app-language" -> {
            check("".code2Locale == Locale.FRENCH)
            LocaleController.currentLocale = Locale.TAIWAN
            check("".code2Locale == Locale.TAIWAN) { "Previous locale retained" }
            check("".code2Locale.locale2code == "zh-TW")
        }
        "region" -> {
            check("pt_br".code2Locale.locale2code == "pt-BR")
            check("zh-TW".code2Locale != "zh-CN".code2Locale)
        }
        "favorites" -> {
            NaConfig.preferredTranslateTargetLangList.addAll(listOf("fr", "pt_br", "pt-BR", "", "de"))
            val menu = open()
            menu.select(0)
            check(picked == Locale.FRENCH) { "Default selected $picked" }
            menu.select(1)
            check(picked?.locale2code == "pt-BR")
            menu.select(2)
            check(picked == Locale.GERMAN)
            check(menu.items.count { it.second.startsWith("⭐") } == 2)
        }
        "only-default" -> {
            LocaleController.languages.clear()
            NaConfig.preferredTranslateTargetLangList.add("fr")
            open().select(0)
            check(picked == Locale.FRENCH)
        }
        "settings-default" -> {
            var stored = "de"
            Translator.showTargetLanguageSetting(View()) { stored = it }
            val menu = ActionBarMenuItem.active
            menu.select(0)
            check(stored.isEmpty())
            LocaleController.currentLocale = Locale.GERMAN
            check(stored.code2Locale == Locale.GERMAN)
            menu.select(menu.items.indexOfFirst { it.second == Locale.FRENCH.getDisplayName(Locale.FRENCH) })
            check(stored == "fr")
        }
        "input" -> {
            NaConfig.preferredTranslateTargetLangList.addAll(listOf("en", "ja"))
            open(true).select(0)
            check(picked == Locale.ENGLISH)
        }
        "more" -> {
            val short = open()
            short.select(short.items.lastIndex)
            val full = ActionBarMenuItem.active
            check(full !== short && full.items.none { it.second.isBlank() })
            full.select(0)
            check(picked == Locale.FRENCH)
        }
        "same-label" -> {
            var selected = -1
            val menu = PopupBuilder(View())
            val items = arrayOf<CharSequence?>("same", null, "same")
            menu.setItems(items) { i, _ -> selected = i }
            menu.select(1)
            check(selected == 2)
            selected = -1
            menu.setItems(items.toList()) { i, _ -> selected = i }
            menu.select(1)
            check(selected == 2)
        }
        "turkish" -> {
            Locale.setDefault(Locale("tr"))
            check(TelegramAPITranslator.convertLanguageCode("IT", "it") == "it")
        }
        "dialog-error", "provider-change" -> {
            Translator.fail = true
            startTrans(Context(), "original")
            check(!AlertUtil.last.showing && AlertUtil.error == "offline") { "No error UI or progress left open" }
            Translator.fail = false
            if (args.single() == "provider-change") NekoConfig.provider = 5
            AlertUtil.retry!!()
            check(Translator.providers == listOf(3, NekoConfig.provider))
            check(!AlertUtil.last.showing && AlertUtil.result == "translated")
        }
        "dialog-cancel" -> {
            Translator.cancel = true
            Translator.fail = true
            startTrans(Context(), "original")
            check(!AlertUtil.last.showing && AlertUtil.error == null && AlertUtil.result == null)
        }
        "dialog-success" -> {
            startTrans(Context(), "original")
            check(!AlertUtil.last.showing && AlertUtil.result == "translated" && AlertUtil.error == null)
        }
        else -> error("Unknown scenario")
    }
}
