package io.github.chandrilan.syncline.selftest

import io.github.chandrilan.syncline.engine.SelfTest.Verdict
import kotlinx.serialization.Serializable

/**
 * The latest self-test, while it runs and afterwards. Stored as a file, so it is still there after Android ended the app.
 *
 * @property storage name of the storage in rclone.conf
 * @property share the share or bucket that is used, or empty
 * @property key see `Scratch`
 * @property volumes the storages of the phone, the built-in one first
 * @property done when the part ended that runs while one watches
 * @property stopped the user ended it
 */
@Serializable
data class SelfTestReport(
    val startedAt: Long,
    val storage: String,
    val share: String,
    val key: String,
    val volumes: List<Volume>,
    val results: List<Result> = emptyList(),
    val done: Long? = null,
    val stopped: Boolean = false,
    val background: Background? = null,
) {
    /** @property isCard whether it can be taken out */
    @Serializable
    data class Volume(val path: String, val isCard: Boolean)

    /** @property check name of a `SelfTest.Check` */
    @Serializable
    data class Result(val volume: Int, val check: String, val verdict: Verdict, val detail: String? = null)

    /** The part that Android has to start by itself while the app is closed. */
    @Serializable
    data class Background(val plannedAt: Long, val startedAt: Long? = null, val verdict: Verdict? = null, val detail: String? = null)

    enum class State { Running, WaitsForBackground, Passed, Failed, Incomplete, Stopped }

    val state: State
        get() = when {
            stopped -> State.Stopped
            done == null -> State.Running
            results.any { it.verdict == Verdict.Failed } -> State.Failed
            background != null && background.verdict == null -> State.WaitsForBackground
            background?.verdict == Verdict.Failed -> State.Failed
            background == null || background.verdict == Verdict.Skipped || results.any { it.verdict == Verdict.Skipped } -> State.Incomplete
            else -> State.Passed
        }

    /** For the error report, in English. The second part may hold names. */
    fun lines(): List<Pair<String, String>> = buildList {
        add("$state, ${volumes.size} volumes, share ${share.isNotEmpty()}" to "")
        for (result in results) add("${result.check} on volume ${result.volume + 1}${if (volumes[result.volume].isCard) " (card)" else ""}: ${result.verdict}" to result.detail.orEmpty())
        background?.let { add("In the background: ${it.verdict ?: "waiting"}, after ${it.startedAt?.let { at -> "${(at - it.plannedAt) / 60_000} minutes" } ?: "?"}" to it.detail.orEmpty()) }
    }
}
