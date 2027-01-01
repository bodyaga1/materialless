import java.util.Locale
import java.util.concurrent.atomic.AtomicInteger
import kotlin.coroutines.*
import kotlinx.coroutines.*

class Queue : CoroutineDispatcher() {
    val work = ArrayDeque<Runnable>()
    val immediate get() = this
    override fun dispatch(context: CoroutineContext, block: Runnable) { work.add(block) }
    fun step() { work.removeFirst().run() }
}
object Dispatchers { val IO = Queue(); val Main = Queue() }
object AppScope { val io = CoroutineScope(SupervisorJob() + Dispatchers.IO) }
object AndroidUtilities { fun runOnUIThread(task: Runnable) { Dispatchers.Main.work.add(task) } }
fun pump() {
    while (Dispatchers.IO.work.isNotEmpty() || Dispatchers.Main.work.isNotEmpty()) {
        while (Dispatchers.Main.work.isNotEmpty()) Dispatchers.Main.step()
        while (Dispatchers.IO.work.isNotEmpty()) Dispatchers.IO.step()
    }
}
object UserConfig {
    var clientUserId = 200L
    fun getInstance(account: Int) = this
}
class Setting(var value: Int) {
    fun Int() = value
    fun Bool() = value != 0
    fun String() = if (value == 1) "fr" else "pt-BR"
}
object NekoConfig { val translateToLang = Setting(1); val translationProvider = Setting(1) }
object NaConfig { val enableSeparateArticleTranslator = Setting(0); val articleTranslationProvider = Setting(5) }
object LocaleController { fun getInstance() = this; val currentLocale = Locale.ENGLISH }
val String.code2Locale: Locale get() = Locale.forLanguageTag(this)
object TLRPC { class TL_textWithEntities(val text: String) }
object TL_iv {
    open class RichText
    class textPlain(val text: String): RichText()
    class textConcat(vararg val texts: RichText): RichText()
    class textBold(val text: RichText): RichText()
    class textItalic(val text: RichText): RichText()
    class textUnderline(val text: RichText): RichText()
    class textStrike(val text: RichText): RichText()
    class textFixed(val text: RichText): RichText()
    class textUrl(val text: RichText): RichText()
    class textEmail(val text: RichText): RichText()
    class textPhone(val text: RichText): RichText()
    class textMarked(val text: RichText): RichText()
    class textSubscript(val text: RichText): RichText()
    class textSuperscript(val text: RichText): RichText()
    class textAnchor(val text: RichText): RichText()
    class textSpoiler(val text: RichText): RichText()
}
object Translator {
    fun captureAccount(account: Int = 0): kotlin.coroutines.CoroutineContext = kotlin.coroutines.EmptyCoroutineContext
    const val providerDeepL = 7
    const val providerGoogle = 1
    val pending = ArrayDeque<Continuation<TLRPC.TL_textWithEntities>>()
    val requests = mutableListOf<String>()
    private suspend fun translateBase(to: Locale, query: String, entities: ArrayList<Any>, provider: Int): TLRPC.TL_textWithEntities {
        requests.add("${to.toLanguageTag()}:$provider:$query")
        return suspendCoroutine { pending.add(it) }
    }
    // TRANSLATOR
    fun reply(value: String? = "ok") {
        val response = pending.removeFirst()
        if (value != null) response.resume(TLRPC.TL_textWithEntities(value))
        else response.resumeWithException(IllegalStateException("offline"))
    }
}
class AlertDialog {
    var isShowing = false
    val messages = mutableListOf<String>()
    private var cancelAction: (() -> Unit)? = null
    fun show() { isShowing = true }
    fun setOnCancelListener(action: () -> Unit) { cancelAction = action }
    fun setMessage(value: String) { messages.add(value) }
    fun uUpdate(value: String) { AndroidUtilities.runOnUIThread { setMessage(value) } }
    fun dismiss() { isShowing = false }
    fun cancel() { cancelAction?.invoke(); dismiss() }
}
object AlertUtil {
    lateinit var last: AlertDialog
    var retry: (() -> Unit)? = null
    fun showProgress(ctx: Any?) = AlertDialog().also { last = it }
    fun showTransFailedDialog(ctx: Any?, unsupported: Boolean, message: String, action: () -> Unit) { retry = action }
}
class ArticleViewer {
    class WebpageAdapter {
        var trans = true
        val articleTranslation = ArticleTranslation()
        val translatedTextCache = hashMapOf<String, String>()
        val textBlocks = arrayListOf<Any>("hello")
    }
    class Page { val adapter = WebpageAdapter() }
    val pages = arrayOf(Page())
    var parentActivity: Any? = this
    var currentAccount = 1
    var paints = 0
    fun updatePaintSize() { paints++ }
    fun updateTranslateButton(trans: Boolean) { pages[0].adapter.trans = trans }
    fun showDialog(dialog: AlertDialog) { dialog.show() }
}

// PRODUCTION

fun main(args: Array<String>) {
    val scenario = args.single()
    val viewer = ArticleViewer()
    val adapter = viewer.pages[0].adapter
    val cache = adapter.translatedTextCache
    val texts = adapter.textBlocks
    fun start() { viewer.doTransLATE(); pump() }
    fun done(text: String? = "ok") { Translator.reply(text); pump() }
    when (scenario) {
        "success", "progress" -> {
            texts.add(TL_iv.textConcat(TL_iv.textPlain("hello"), TL_iv.textBold(TL_iv.textPlain("world"))))
            texts.add("  ")
            start()
            check(Translator.pending.size == 2)
            done(); done()
            check(cache.keys == setOf("hello", "world") && !AlertUtil.last.isShowing)
            if (scenario == "progress") check(AlertUtil.last.messages.last() == "2 / 2") { AlertUtil.last.messages }
        }
        "spoiler" -> {
            texts[0] = TL_iv.textSpoiler(TL_iv.textPlain("nested"))
            start()
            check(Translator.requests.single().endsWith(":nested"))
            done()
        }
        "reuse", "language", "provider", "separate" -> {
            start(); done("old")
            if (scenario == "language") NekoConfig.translateToLang.value = 2
            if (scenario == "provider") NekoConfig.translationProvider.value = 3
            if (scenario == "separate") NaConfig.enableSeparateArticleTranslator.value = 1
            start()
            if (scenario == "reuse") check(Translator.requests.size == 1 && cache["hello"] == "old")
            else {
                check(cache.isEmpty() && Translator.pending.size == 1)
                val target = when (scenario) { "language" -> "pt-BR:1"; "provider" -> "fr:3"; else -> "fr:5" }
                check(Translator.requests.last() == "$target:hello")
                done("new")
                check(cache["hello"] == "new")
            }
        }
        "same-page" -> {
            start(); start()
            val latest = AlertUtil.last
            done("old")
            check(cache.isEmpty() && latest.isShowing)
            done("new")
            check(cache["hello"] == "new" && !latest.isShowing)
        }
        "switch", "owner" -> {
            start()
            if (scenario == "owner") UserConfig.clientUserId++ else viewer.pages[0] = ArticleViewer.Page()
            done()
            check(cache.isEmpty() && viewer.pages[0].adapter.translatedTextCache.isEmpty())
            check(viewer.paints == 0 && !AlertUtil.last.isShowing)
        }
        "dismiss", "closed-same-adapter" -> {
            start()
            if (scenario == "dismiss") AlertUtil.last.dismiss() else adapter.articleTranslation.cancel()
            done("late")
            check(cache.isEmpty() && !AlertUtil.last.isShowing && viewer.paints == 0)
        }
        "retry-page", "retry-replaced" -> {
            start(); done(null)
            val retry = checkNotNull(AlertUtil.retry)
            if (scenario == "retry-page") viewer.pages[0] = ArticleViewer.Page() else start()
            val size = Translator.requests.size
            retry(); pump()
            check(Translator.requests.size == size)
        }
        "cancel", "cancel-delivery" -> {
            start()
            if (scenario == "cancel-delivery") {
                Translator.reply()
                while (Dispatchers.IO.work.isNotEmpty()) Dispatchers.IO.step()
            }
            AlertUtil.last.cancel()
            if (scenario == "cancel") Translator.reply()
            pump()
            check(!adapter.trans && cache.isEmpty() && AlertUtil.retry == null)
        }
        "small-error", "retry" -> {
            if (scenario == "retry") texts.addAll(listOf("b", "c", "d"))
            start()
            while (Translator.pending.isNotEmpty()) done(null)
            check(!adapter.trans && !AlertUtil.last.isShowing && AlertUtil.retry != null)
            AlertUtil.retry!!.invoke(); pump()
            while (Translator.pending.isNotEmpty()) done()
            check(adapter.trans && cache.size == texts.size)
        }
        "partial" -> {
            texts.add("bye")
            start(); done(null); done()
            check(cache.size == 1 && adapter.trans && !AlertUtil.last.isShowing)
        }
        "parallelism", "pinned" -> {
            texts.addAll((1..12).map { "part$it" })
            start()
            if (scenario == "parallelism") check(Translator.pending.size == 5) { Translator.pending.size }
            NekoConfig.translateToLang.value = 2
            NekoConfig.translationProvider.value = 3
            while (Translator.pending.isNotEmpty()) done()
            check(Translator.requests.size == 13 && Translator.requests.all { it.startsWith("fr:1:") })
        }
        else -> error(scenario)
    }
}
