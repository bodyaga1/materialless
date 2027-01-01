package tw.nekomimi.nekogram.parts

import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.telegram.messenger.UserConfig
import org.telegram.tgnet.tl.TL_iv
import org.telegram.ui.ActionBar.AlertDialog
import org.telegram.ui.ArticleViewer
import tw.nekomimi.nekogram.NekoConfig
import tw.nekomimi.nekogram.translate.Translator
import tw.nekomimi.nekogram.translate.code2Locale
import tw.nekomimi.nekogram.utils.AlertUtil
import tw.nekomimi.nekogram.utils.AppScope
import java.util.Locale

private fun extractTextPlainLeaves(
    richText: TL_iv.RichText?, leaves: MutableSet<String>
) {
    when (richText) {
        is TL_iv.textPlain -> {
            if (!richText.text.isNullOrBlank()) {
                leaves.add(richText.text)
            }
        }

        is TL_iv.textConcat -> richText.texts.forEach { extractTextPlainLeaves(it, leaves) }
        is TL_iv.textBold -> extractTextPlainLeaves(richText.text, leaves)
        is TL_iv.textItalic -> extractTextPlainLeaves(richText.text, leaves)
        is TL_iv.textUnderline -> extractTextPlainLeaves(richText.text, leaves)
        is TL_iv.textStrike -> extractTextPlainLeaves(richText.text, leaves)
        is TL_iv.textFixed -> extractTextPlainLeaves(richText.text, leaves)
        is TL_iv.textUrl -> extractTextPlainLeaves(richText.text, leaves)
        is TL_iv.textEmail -> extractTextPlainLeaves(richText.text, leaves)
        is TL_iv.textPhone -> extractTextPlainLeaves(richText.text, leaves)
        is TL_iv.textMarked -> extractTextPlainLeaves(richText.text, leaves)
        is TL_iv.textSubscript -> extractTextPlainLeaves(richText.text, leaves)
        is TL_iv.textSuperscript -> extractTextPlainLeaves(richText.text, leaves)
        is TL_iv.textAnchor -> extractTextPlainLeaves(richText.text, leaves)
        is TL_iv.textSpoiler -> extractTextPlainLeaves(richText.text, leaves)
    }
}

class ArticleTranslation {
    internal data class Target(val account: Int, val owner: Long, val locale: Locale, val provider: Int)

    internal var target: Target? = null
    internal var generation = 0L
    internal var job: Job? = null
    internal var progress: AlertDialog? = null

    fun cancel() {
        generation++
        job?.cancel()
        job = null
        progress?.dismiss()
        progress = null
    }
}

fun ArticleViewer.doTransLATE() {
    val activity = parentActivity ?: return
    val adapter = pages?.firstOrNull()?.adapter ?: return
    val state = adapter.articleTranslation
    val cache = adapter.translatedTextCache
    val account = currentAccount
    val owner = UserConfig.getInstance(account).clientUserId
    val locale = NekoConfig.translateToLang.String().orEmpty().code2Locale
    val provider = Translator.articleProvider()
    val target = ArticleTranslation.Target(account, owner, locale, provider)
    state.cancel()
    val generation = state.generation
    fun current() = state.generation == generation && parentActivity === activity &&
        pages?.firstOrNull()?.adapter === adapter && currentAccount == account &&
        UserConfig.getInstance(account).clientUserId == owner

    if (target != state.target) {
        synchronized(cache) { cache.clear() }
        state.target = target
    }
    updateTranslateButton(true)
    val texts = linkedSetOf<String>()
    for (item in adapter.textBlocks) {
        when (item) {
            is TL_iv.RichText -> extractTextPlainLeaves(item, texts)
            is String -> if (item.isNotBlank()) texts.add(item)
        }
    }
    val total = texts.size
    synchronized(cache) { texts.removeAll(cache.keys) }
    if (texts.isEmpty()) {
        updatePaintSize()
        return
    }
    var done = total - texts.size
    val status = AlertUtil.showProgress(activity)
    state.progress = status
    status.setMessage("$done / $total")
    status.setOnCancelListener {
        if (current() && state.progress === status) {
            state.cancel()
            synchronized(cache) { cache.clear() }
            updateTranslateButton(false)
            updatePaintSize()
        }
    }
    showDialog(status)
    if (!status.isShowing) {
        state.cancel()
        updateTranslateButton(false)
        return
    }
    state.job = AppScope.io.launch(Dispatchers.Main + Translator.captureAccount(currentAccount)) {
        val pending = texts.iterator()
        var failures = 0
        try {
            // Only the provider runs on IO. Each worker waits for its response before taking another block.
            coroutineScope {
                repeat(minOf(5, texts.size)) {
                    launch {
                        while (isActive && current() && status.isShowing && pending.hasNext()) {
                            val text = pending.next()
                            val translated = try {
                                withContext(Dispatchers.IO) { Translator.translateArticle(locale, text, provider) }
                            } catch (e: CancellationException) {
                                throw e
                            } catch (e: Exception) {
                                if (++failures > 3 || failures == total) throw e
                                null
                            }
                            if (!current() || !status.isShowing) break
                            if (translated != null) synchronized(cache) { cache[text] = translated }
                            done++
                            status.setMessage("$done / $total")
                            if (done % 10 == 0 && done < total) updatePaintSize()
                        }
                    }
                }
            }
            if (current() && status.isShowing) updatePaintSize()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            if (current() && status.isShowing) {
                synchronized(cache) { cache.clear() }
                updateTranslateButton(false)
                updatePaintSize()
                AlertUtil.showTransFailedDialog(activity, e is UnsupportedOperationException, e.message ?: e.javaClass.simpleName) {
                    if (current()) doTransLATE()
                }
            }
        } finally {
            if (state.progress === status) {
                state.job = null
                state.progress = null
                status.dismiss()
            }
        }
    }
}
