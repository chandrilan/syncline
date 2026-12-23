package io.github.chandrilan.syncline.engine.storage

import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.channels.Channel
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import java.io.IOException
import kotlin.time.Duration

/**
 * Asks something of the network up to three times and takes the first answer. A single question may hang for long, for
 * example when the way over IPv6 is broken or the phone just changed its network, while the next one gets through at once.
 *
 * @param patience how long to wait before asking once more
 * @param ask gets the number of the attempt, from 0 on. It may block, but has to end by itself, as nobody stops it.
 */
public suspend fun <T> insist(patience: Duration, ask: (attempt: Int) -> T): T {
    val answers = Channel<Result<T>>(Channel.UNLIMITED)
    // Not a part of the caller, which would wait for all of them.
    val attempts = CoroutineScope(Dispatchers.IO)
    var failure = IOException("no answer")
    var open = 0
    fun Result<T>.orNote(): Result<T>? = if (exceptionOrNull() is IOException) null.also { failure = exceptionOrNull() as IOException } else this
    repeat(3) { attempt ->
        attempts.launch { answers.send(runCatching { ask(attempt) }) }
        open++
        val answer = withTimeoutOrNull(patience) { answers.receive() } ?: return@repeat
        open--
        answer.orNote()?.let { return it.getOrThrow() }
    }
    repeat(open) { answers.receive().orNote()?.let { return it.getOrThrow() } }
    throw failure
}
