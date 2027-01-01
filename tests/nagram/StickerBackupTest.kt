import com.google.gson.*
import java.io.*
import java.util.concurrent.FutureTask
import java.util.concurrent.LinkedBlockingQueue
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import kotlin.concurrent.thread
import kotlin.coroutines.CoroutineContext
import kotlin.coroutines.resume
import kotlinx.coroutines.*

open class TLObject
class TL_error(val code: Int = 400, val text: String = "offline")
class StickerSet(val id: Long, val title: String, val short_name: String)
class StickerSetCovered(val set: StickerSet)
class TL_messages_archivedStickers(val sets: List<StickerSetCovered>, val count: Int) : TLObject()
class TL_messages_getArchivedStickers : TLObject() {
    var offset_id = 0L
    var limit = 0
    var masks = false
    var emojis = false
}
class TL_inputStickerSetShortName { lateinit var short_name: String }
class TL_messages_installStickerSet : TLObject() {
    lateinit var stickerset: TL_inputStickerSetShortName
    var archived = false
}
class TL_messages_stickerSetInstallResultArchive(val sets: List<StickerSetCovered>) : TLObject()
class TL_messages_stickerSetInstallResultSuccess : TLObject()
class TL_messages_getAllStickers : TLObject()
class TL_messages_allStickers(val sets: List<StickerSet>) : TLObject()
object UserConfig {
    @Volatile var clientUserId = 42L
    fun getInstance(account: Int) = this.also { check(account == 2) }
}
object AndroidUtilities {
    lateinit var cache: File
    fun getCacheDir() = cache
}
object AppScope { val io = CoroutineScope(SupervisorJob() + kotlinx.coroutines.Dispatchers.IO) }
class Uri(val stream: InputStream?)
object ApplicationLoader {
    val applicationContext = this
    val contentResolver = this
    fun openInputStream(uri: Uri): InputStream? {
        check(Thread.currentThread() !== Dispatchers.Main.owner)
        return uri.stream
    }
}
object ShareUtil {
    var shared: File? = null
    var fail = false
    fun shareFile(ctx: Any?, file: File) {
        check(ctx != null && Thread.currentThread() === Dispatchers.Main.owner)
        if (fail) throw IOException("Share failed")
        shared = file
    }
}
object Dispatchers {
    object Main : CoroutineDispatcher() {
        val owner = Thread.currentThread()
        val immediate = kotlinx.coroutines.Dispatchers.Unconfined
        val tasks = LinkedBlockingQueue<Runnable>()
        override fun dispatch(context: CoroutineContext, block: Runnable) { tasks.add(block) }
        fun step() = checkNotNull(tasks.poll(2, TimeUnit.SECONDS)) { "No UI task" }.run()
    }
    // Deterministically exercise both legal completion orderings of withContext(IO):
    // the worker finishes before its caller suspends, or after it returns to Main.
    enum class DecodeOrder { NATURAL, EAGER, QUEUED }
    private var decodeOrder: DecodeOrder? = null
    private var ioDispatches = 0
    private val deferredIo = LinkedBlockingQueue<Runnable>()
    fun controlIo(order: DecodeOrder) { decodeOrder = order }
    private fun runWorker(block: Runnable) {
        FutureTask { block.run() }.also { task -> thread(isDaemon = true) { task.run() } }
            .get(2, TimeUnit.SECONDS)
    }
    fun releaseIo() = runWorker(checkNotNull(deferredIo.poll()) { "No held IO task" })
    private val controlledIO = object : CoroutineDispatcher() {
        override fun dispatch(context: CoroutineContext, block: Runnable) {
            when (++ioDispatches) {
                1 -> deferredIo.add(block) // pause read until the first Main dispatch returns
                2 -> when (checkNotNull(decodeOrder)) {
                    DecodeOrder.NATURAL -> kotlinx.coroutines.Dispatchers.IO.dispatch(context, block)
                    DecodeOrder.EAGER -> runWorker(block)
                    DecodeOrder.QUEUED -> deferredIo.add(block)
                }
                else -> error("Unexpected controlled IO dispatch")
            }
        }
    }
    val IO: CoroutineDispatcher get() = if (decodeOrder == null) kotlinx.coroutines.Dispatchers.IO else controlledIO
}
object R { object string {
    const val InstalledEmojiSet = 1
    const val FilterArchived = 2
    const val ErrorOccurred = 3
    const val ImportFileTooLarge = 4
    const val InvalidStickersFile = 5
    const val Loading = 6
    const val OK = 7
    const val Cancel = 8
} }
fun getString(id: Int) = "string-$id"
class AlertDialog {
    class Builder(ctx: Any?) {
        private val dialog = AlertDialog()
        fun setMessage(text: String) = apply { dialog.setMessage(text) }
        fun setNegativeButton(label: String, click: Any?) = this
        fun setPositiveButton(label: String, action: (AlertDialog, Int) -> Unit) = apply {
            dialog.positive = { action(dialog, 1) }
        }
        fun setOnPreDismissListener(action: (AlertDialog) -> Unit) = apply { dialog.dismissed = action }
        fun create() = dialog
    }
    var positive: (() -> Unit)? = null
    private var dismissed: ((AlertDialog) -> Unit)? = null
    var isDismissed = false
    val messages = mutableListOf<String>()
    private var listener: (() -> Unit)? = null
    fun setOnCancelListener(action: () -> Unit) { listener = action }
    fun cancel() { listener?.invoke(); dismiss() }
    fun dismiss() {
        if (isDismissed) return
        isDismissed = true
        dismissed?.invoke(this)
    }
    fun setMessage(message: CharSequence) { messages.add(message.toString()) }
}
class BaseFragment {
    var parentActivity: Any? = this
    var isPaused = false
    var rejectDialog = false
    val dialogs = mutableListOf<AlertDialog>()
    fun showDialog(dialog: AlertDialog): AlertDialog? {
        if (rejectDialog) return null
        dialogs.lastOrNull()?.dismiss()
        dialogs.add(dialog)
        return dialog
    }
    fun finishFragment() { isFinished = true }
    var currentAccount = 2
    var isFinished = false
    val classGuid = 11
    val mediaDataController = MediaDataController
    val connectionsManager = ConnectionsManager
    val notificationCenter = NotificationCenter
}
object NotificationCenter {
    const val needAddArchivedStickers = 1
    var archived = 0
    fun postNotificationName(id: Int, sets: List<StickerSetCovered>) { archived += sets.size }
}
object MediaDataController {
    const val TYPE_IMAGE = 0
    val installed = arrayListOf<StickerSetCovered>()
    var reloads = 0
    var loaded = true
    fun getInstance(account: Int) = this.also { check(account == 2) }
    fun getStickerSets(type: Int) = installed
    fun areStickersLoaded(type: Int) = loaded
    fun isLoadingStickers(type: Int) = false
    fun loadStickers(type: Int, cache: Boolean, force: Boolean, schedule: Boolean = false) { reloads++ }
    fun processStickerSetInstallResultArchive(f: BaseFragment?, settings: Boolean, type: Int,
                                              result: TL_messages_stickerSetInstallResultArchive) {
        NotificationCenter.archived += result.sets.size
    }
}
class Call(val id: Int, val request: TLObject, val callback: (TLObject?, TL_error?) -> Unit) {
    fun reply(result: TLObject) = callback(result, null)
    fun fail() = callback(null, TL_error())
    fun page(items: List<StickerSet> = emptyList(), count: Int = items.size) {
        check(request is TL_messages_getArchivedStickers && !request.masks && !request.emojis)
        reply(TL_messages_archivedStickers(items.map(::StickerSetCovered), count))
    }
    fun install(name: String, archived: Boolean = false) {
        check(request is TL_messages_installStickerSet) { "Expected installation of $name, got $request" }
        check(request.stickerset.short_name == name && request.archived == archived) {
            "Expected $name archived=$archived, got ${request.stickerset.short_name} archived=${request.archived}"
        }
    }
}
object ConnectionsManager {
    private var counter = 0
    val calls = LinkedBlockingQueue<Call>()
    val cancelled = mutableListOf<Int>()
    fun getInstance(account: Int) = this.also { check(account == 2) }
    fun sendRequest(req: TLObject, callback: (TLObject?, TL_error?) -> Unit): Int {
        val id = ++counter
        calls.add(Call(id, req, callback))
        return id
    }
    fun bindRequestToGuid(token: Int, guid: Int) { check(guid == 11) }
    fun cancelRequest(token: Int, notify: Boolean) { cancelled.add(token) }
}

// PRODUCTION

fun next() = checkNotNull(ConnectionsManager.calls.poll(2, TimeUnit.SECONDS)) { "Missing request" }
fun pack(id: Int, title: String = "Set $id") = StickerSet(id.toLong(), title, "pack$id")
fun json(text: String) = Gson().fromJson(text, JsonObject::class.java)
fun <T> worker(block: () -> T) = FutureTask { runCatching(block) }.also { thread(isDaemon = true) { it.run() } }
fun <T> FutureTask<Result<T>>.finish(): Result<T> {
    val result = get(2, TimeUnit.SECONDS)
    check(ConnectionsManager.calls.isEmpty()) { "Unexpected request ${ConnectionsManager.calls.peek().request}" }
    return result
}
fun JsonObject.names(key: String) = getAsJsonObject(key).entrySet().map { it.value.asString }

class TrackedInput(data: ByteArray, val fail: Boolean = false) : ByteArrayInputStream(data) {
    var closed = false
    val consumed get() = pos
    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (fail) throw IOException("Read failed")
        return super.read(buffer, offset, length)
    }
    override fun close() { closed = true; super.close() }
}

fun checkScreen(scenario: String, screen: BaseFragment) {
    val backup = StickerBackup(screen)
    val ui = Dispatchers.Main
    val root = java.nio.file.Files.createTempDirectory("sticker-backup").toFile()
    AndroidUtilities.cache = root
    val limit = 3 * 1024 * 1024
    val empty = """{"stickerSets":{}}"""
    val data = """{"stickerSets":{"cat":"pack1"}}""".toByteArray()
    fun drain() {
        while (ui.tasks.isNotEmpty()) ui.step()
        runBlocking { AppScope.io.coroutineContext.job.children.toList().joinAll() }
    }
    fun finish() {
        while (!screen.dialogs.first().isDismissed) ui.step()
        drain()
    }
    fun nextUiCall(label: String): Call {
        val deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(2)
        while (true) {
            // A fast IO result may already have reached the transport without dispatching to Main.
            ConnectionsManager.calls.poll()?.let { return it }
            val remaining = deadline - System.nanoTime()
            check(remaining > 0 && !screen.dialogs.first().isDismissed) { "Missing UI request: $label" }
            checkNotNull(ui.tasks.poll(remaining, TimeUnit.NANOSECONDS)) { "Missing UI task for request: $label" }.run()
        }
    }
    fun checkError(id: Int) {
        check(screen.dialogs.size == 2 && screen.dialogs.last().messages == listOf(getString(id)))
    }
    try {
        when (scenario) {
            "ui-limit", "ui-exact", "ui-io" -> {
                val size = if (scenario == "ui-limit") limit + 9000 else limit
                val input = TrackedInput(empty.padEnd(size).toByteArray(), scenario == "ui-io")
                backup.importUri(Uri(input))
                finish()
                check(input.closed)
                when (scenario) {
                    "ui-limit" -> { check(input.consumed == limit + 1); checkError(R.string.ImportFileTooLarge) }
                    "ui-io" -> checkError(R.string.ErrorOccurred)
                    else -> check(input.consumed == limit && screen.dialogs.size == 1)
                }
            }
            "ui-null" -> {
                backup.importUri(Uri(null))
                finish()
                checkError(R.string.ErrorOccurred)
            }
            "ui-invalid", "ui-file" -> {
                val original = File(root, "original.JSON")
                original.writeText(if (scenario == "ui-invalid") "{broken" else empty)
                backup.importFile(original, scenario == "ui-invalid")
                finish()
                check(original.isFile && original.delete())
                if (scenario == "ui-invalid") {
                    checkError(R.string.InvalidStickersFile)
                    screen.dialogs.last().positive!!.invoke()
                    check(screen.isFinished)
                } else check(screen.dialogs.size == 1)
            }
            "ui-open", "ui-open-eager-decode", "ui-open-queued-decode", "ui-closed" -> {
                val order = when (scenario) {
                    "ui-open-eager-decode" -> Dispatchers.DecodeOrder.EAGER
                    "ui-open-queued-decode" -> Dispatchers.DecodeOrder.QUEUED
                    else -> Dispatchers.DecodeOrder.NATURAL
                }
                Dispatchers.controlIo(order)
                val input = TrackedInput(data)
                backup.importUri(Uri(input))
                ui.step()
                Dispatchers.releaseIo()
                val afterRead = checkNotNull(ui.tasks.poll(2, TimeUnit.SECONDS))
                check(input.closed)
                if (scenario == "ui-closed") screen.dialogs.single().dismiss()
                afterRead.run()
                when (order) {
                    Dispatchers.DecodeOrder.EAGER -> {
                        check(ConnectionsManager.calls.peek()?.request is TL_messages_getArchivedStickers) {
                            "Eager decode must queue the archived request without another Main dispatch"
                        }
                    }
                    Dispatchers.DecodeOrder.QUEUED -> {
                        check(ConnectionsManager.calls.isEmpty())
                        Dispatchers.releaseIo()
                        check(ui.tasks.isNotEmpty())
                    }
                    else -> Unit
                }
                if (scenario != "ui-closed") {
                    nextUiCall("archive").page()
                    nextUiCall("install pack1").apply { install("pack1"); reply(TL_messages_stickerSetInstallResultSuccess()) }
                }
                finish()
                check(screen.dialogs.size == 1)
                check(MediaDataController.reloads == if (scenario != "ui-closed") 1 else 0)
            }
            "ui-cancel", "ui-replaced" -> {
                backup.export(false, true)
                ui.step()
                val page = next()
                if (scenario == "ui-cancel") screen.dialogs.single().cancel() else backup.export(false, true)
                page.page(listOf(pack(1)))
                if (scenario == "ui-replaced") {
                    while (ConnectionsManager.calls.isEmpty()) ui.step()
                    check(!screen.dialogs.last().isDismissed)
                    next().fail()
                }
                drain()
                check(ConnectionsManager.cancelled == listOf(page.id))
                check(ShareUtil.shared == null)
                if (scenario == "ui-replaced") check(screen.dialogs.size == 3 && screen.dialogs[1].isDismissed)
            }
            "ui-write", "ui-export", "ui-account", "ui-share-error" -> {
                ShareUtil.fail = scenario == "ui-share-error"
                if (scenario == "ui-write") AndroidUtilities.cache = File(root, "missing")
                backup.exportSelected(listOf(pack(1, "Кот"), pack(2, "Кот")))
                ui.step()
                val delivery = checkNotNull(ui.tasks.poll(2, TimeUnit.SECONDS))
                if (scenario == "ui-account") UserConfig.clientUserId++
                delivery.run()
                finish()
                if (scenario == "ui-export") {
                    val file = checkNotNull(ShareUtil.shared)
                    check(file.name.endsWith(".nekox-stickers.json"))
                    val result = json(file.readText())
                    check(result.names("stickerSets") == listOf("pack1", "pack2"))
                    check(result.getAsJsonObject("stickerSets").has("Кот"))
                    check(file.delete())
                } else {
                    check(ShareUtil.shared == null)
                    if (scenario == "ui-account") check(screen.dialogs.size == 1) else checkError(R.string.ErrorOccurred)
                }
            }
            "ui-reject" -> {
                screen.rejectDialog = true
                backup.importUri(Uri(TrackedInput(data)))
                check(ui.tasks.isEmpty() && screen.dialogs.isEmpty())
            }
            else -> error(scenario)
        }
        check(root.listFiles()!!.isEmpty() && ConnectionsManager.calls.isEmpty())
    } finally {
        root.deleteRecursively()
    }
}

fun main(args: Array<String>) {
    val scenario = args.single()
    val screen = BaseFragment()
    if (scenario.startsWith("ui-")) return checkScreen(scenario, screen)
    val progress = AlertDialog()
    val sameTitle = listOf(pack(1, "Cats"), pack(2, "Cats"), pack(3, "Cats (2)"))
    val expected = listOf("pack1", "pack2", "pack3")
    val success = TL_messages_stickerSetInstallResultSuccess()
    fun export() = worker { StickersUtil.exportStickers(2, false, true) }
    fun restore(text: String = """{"stickerSets":{"one":"pack1"}}""") = worker {
        StickersUtil.importStickers(json(text), screen, progress)
    }
    when (scenario) {
        "cold", "cold-error" -> {
            MediaDataController.loaded = false
            val task = restore()
            next().page()
            val request = next()
            check(request.request is TL_messages_getAllStickers)
            if (scenario == "cold") request.reply(TL_messages_allStickers(listOf(pack(1)))) else request.fail()
            check(task.finish().isSuccess == (scenario == "cold"))
        }
        "old-page" -> {
            val task = export()
            val first = next()
            first.page(listOf(pack(1)), 2)
            val second = next()
            first.fail()
            second.page(listOf(pack(2)), 2)
            check(task.finish().getOrThrow().names("archivedStickers") == listOf("pack1", "pack2"))
        }
        "selected" -> check(StickersUtil.exportStickers(sameTitle).names("stickerSets") == expected)
        "installed" -> {
            MediaDataController.installed.addAll(sameTitle.map(::StickerSetCovered))
            val obj = StickersUtil.exportStickers(2, true, false)
            check(obj.names("stickerSets") == expected && !obj.has("archivedStickers"))
        }
        "archive" -> {
            val task = export()
            next().page(sameTitle)
            check(task.finish().getOrThrow().names("archivedStickers") == expected)
        }
        "pages", "overlap", "stalled" -> {
            val task = export()
            val size = if (scenario == "pages") 1 else 100
            val first = (1..size).map { pack(it) }
            next().page(first, size + 1)
            val second = next()
            check((second.request as TL_messages_getArchivedStickers).offset_id == size.toLong())
            if (scenario == "stalled") {
                second.page(first, size + 1)
                check(task.finish().isFailure)
            } else {
                second.page(listOf(pack(size, "Renamed"), pack(size + 1)), size + 1)
                check(task.finish().getOrThrow().names("archivedStickers") == (1..size + 1).map { "pack$it" })
            }
        }
        "archive-error", "bad-response", "timeout" -> {
            val task = export()
            val page = next()
            if (scenario == "archive-error") page.fail()
            if (scenario == "bad-response") page.reply(success)
            check(task.finish().isFailure)
            if (scenario == "timeout") check(ConnectionsManager.cancelled == listOf(page.id))
            page.page((1..100).map { pack(it) }, 120)
            check(ConnectionsManager.calls.isEmpty())
        }
        "delayed", "import-error" -> {
            val task = restore()
            val page = next()
            check(ConnectionsManager.calls.poll(100, TimeUnit.MILLISECONDS) == null) { "Installed before archive" }
            if (scenario == "delayed") {
                page.page(listOf(pack(1)))
                task.finish().getOrThrow()
            } else {
                page.fail()
                check(task.finish().isFailure)
            }
        }
        "order", "duplicate" -> {
            val extra = if (scenario == "duplicate") """, "other":"PACK2"""" else ""
            val task = restore("""{"stickerSets":{"one":"pack1","two":"pack2"},"archivedStickers":{"three":"pack3"$extra}}""")
            next().page()
            for (i in listOf(2, 1, 3)) next().apply { install("pack$i", i == 3); reply(success) }
            task.finish().getOrThrow()
        }
        "malformed" -> {
            val task = restore("""{"stickerSets":{"one":"pack1"},"archivedStickers":{"two":null}}""")
            check(task.finish().isFailure)
        }
        "archived-flag", "refresh" -> {
            val task = restore("""{"archivedStickers":{"one":"pack1"}}""")
            next().page()
            next().apply { install("pack1", true); reply(success) }
            task.finish().getOrThrow()
            if (scenario == "refresh") check(MediaDataController.reloads > 0)
        }
        "cancel", "owner", "fragment" -> {
            val task = restore("""{"stickerSets":{"one":"pack1","two":"pack2"}}""")
            next().page()
            val call = next()
            call.install("pack2")
            when (scenario) {
                "cancel" -> progress.cancel()
                "owner" -> UserConfig.clientUserId++
                else -> screen.isFinished = true
            }
            call.reply(success)
            task.finish()
            check(progress.messages.isEmpty() && MediaDataController.reloads == 0)
            if (scenario == "cancel") check(ConnectionsManager.cancelled == listOf(call.id))
        }
        "partial" -> {
            val task = restore("""{"stickerSets":{"one":"pack1","two":"pack2"}}""")
            next().page()
            next().fail()
            next().apply { install("pack1"); reply(success) }
            check(task.finish().isFailure && MediaDataController.reloads > 0)
        }
        "archive-result" -> {
            val task = restore()
            next().page()
            next().reply(TL_messages_stickerSetInstallResultArchive(listOf(StickerSetCovered(pack(4)))))
            task.finish().getOrThrow()
            check(NotificationCenter.archived == 1 && MediaDataController.reloads > 0)
        }
        else -> error(scenario)
    }
}
