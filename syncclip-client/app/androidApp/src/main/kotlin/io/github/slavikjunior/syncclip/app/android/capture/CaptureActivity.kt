package io.github.slavikjunior.syncclip.app.android.capture

import android.content.Intent
import android.os.Bundle
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.lifecycle.lifecycleScope
import io.github.slavikjunior.syncclip.app.android.R
import io.github.slavikjunior.syncclip.core.platform.AppLog
import io.github.slavikjunior.syncclip.core.platform.FailureLog
import io.github.slavikjunior.syncclip.feature.sync.api.ClipboardCaptureStarter
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import org.koin.core.context.GlobalContext

/**
 * Прозрачная точка входа захвата вне основного UI (FR-3.2).
 *
 * - `ACTION_SEND` + `text/plain` — Share Sheet: текст передаётся явно, буфер не
 *   трогаем;
 * - [ACTION_CAPTURE_CLIPBOARD] — Quick Settings Tile: Activity получает фокус,
 *   поэтому системный буфер доступен (Android 10+ отдаёт его только приложению
 *   с фокусом), и читает его через `captureCurrent()`.
 *
 * Activity ничего не рисует и сразу закрывается: пользователь видит только
 * Toast о результате.
 */
class CaptureActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val starter = runCatching { GlobalContext.get().get<ClipboardCaptureStarter>() }
            .getOrElse { error ->
                // Composition root ещё не поднялся (например, процесс стартовал
                // ради Activity): показываем понятный отказ вместо падения.
                FailureLog.report("CaptureActivity.starter", error)
                finish()
                return
            }
        val sharedText = sharedText(intent)
        val isClipboardCapture = intent?.action == ACTION_CAPTURE_CLIPBOARD
        AppLog.i(
            "CaptureActivity",
            "onCreate",
            "action" to intent?.action,
            "sharedText" to AppLog.fingerprint(sharedText),
            "clipboardCapture" to isClipboardCapture,
        )
        if (sharedText == null && !isClipboardCapture) {
            AppLog.w("CaptureActivity", "ignored: nothing to capture")
            finish()
            return
        }

        lifecycleScope.launch {
            // Экран прозрачный: любое необработанное исключение оставило бы
            // пользователя в пустом окне поверх чужого приложения, поэтому
            // сбой ловим, показываем отказ и всё равно закрываемся.
            val outcome = try {
                if (sharedText != null) {
                    CaptureOutcome.of(starter.captureText(sharedText))
                } else {
                    CaptureOutcome.of(starter.captureCurrent())
                }
            } catch (cancellation: CancellationException) {
                throw cancellation
            } catch (error: Throwable) {
                FailureLog.report("CaptureActivity.capture", error)
                CaptureOutcome.Failed
            }
            AppLog.i("CaptureActivity", "capture outcome", "outcome" to outcome.name)
            Toast.makeText(applicationContext, outcome.messageRes, Toast.LENGTH_SHORT).show()
            finish()
        }
    }

    private enum class CaptureOutcome(val messageRes: Int) {
        Accepted(R.string.capture_done),
        Empty(R.string.capture_empty),
        Failed(R.string.capture_failed),
        ;

        companion object {
            fun of(accepted: Boolean): CaptureOutcome = if (accepted) Accepted else Empty
        }
    }

    private fun sharedText(intent: Intent?): String? {
        if (intent?.action != Intent.ACTION_SEND) return null
        return intent.getCharSequenceExtra(Intent.EXTRA_TEXT)
            ?.toString()
            ?.takeIf { it.isNotBlank() }
    }

    companion object {
        const val ACTION_CAPTURE_CLIPBOARD =
            "io.github.slavikjunior.syncclip.action.CAPTURE_CLIPBOARD"
    }
}
