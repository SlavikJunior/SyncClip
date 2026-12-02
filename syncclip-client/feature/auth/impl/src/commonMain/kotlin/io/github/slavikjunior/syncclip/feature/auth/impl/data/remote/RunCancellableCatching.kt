package io.github.slavikjunior.syncclip.feature.auth.impl.data.remote

import kotlinx.coroutines.CancellationException

/**
 * `runCatching` для suspend-вызовов, который не глотает отмену корутины.
 *
 * `kotlin.runCatching` ловит `Throwable`, включая `CancellationException`:
 * отменённый экран/сессия превращались бы в «сетевую ошибку» и Result.failure,
 * а корутина продолжала бы работу. Отмену пробрасываем, остальное — в Result.
 */
internal suspend inline fun <T> runCancellableCatching(
    crossinline block: suspend () -> T,
): Result<T> = try {
    Result.success(block())
} catch (cancel: CancellationException) {
    throw cancel
} catch (error: Exception) {
    Result.failure(error)
}
