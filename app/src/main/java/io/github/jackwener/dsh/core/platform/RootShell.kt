package io.github.jackwener.dsh.core.platform

import dagger.hilt.EntryPoint
import dagger.hilt.InstallIn
import dagger.hilt.components.SingletonComponent
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import javax.inject.Inject
import javax.inject.Singleton

/** Where root (Magisk / 面具) access stands. */
enum class RootState { Unchecked, Unavailable, Denied, Ready }

/**
 * Root commands through the device's `su` — Magisk (面具) authorizes DSH on the first `su` call.
 *
 * Opt-in: the user taps 授权 root in 设置 → 手机权限 ([authorize], which runs `su -c id` and lets Magisk
 * show its grant prompt); once [state] is [RootState.Ready], [DeviceShell] prefers this channel and every
 * shell command runs as uid 0. Only command lines go through here; Shizuku's binder user services
 * (agent screen, ShellFiles for Android/data) stay on [ShizukuShell].
 */
@Singleton
class RootShell @Inject constructor() {
    private val _state = MutableStateFlow(RootState.Unchecked)
    val state: StateFlow<RootState> = _state.asStateFlow()

    fun ready(): Boolean = _state.value == RootState.Ready

    /** Runs `su -c id` (Magisk prompts the first time) and records the outcome. */
    suspend fun authorize(): RootState = withContext(Dispatchers.IO) {
        val st = runCatching {
            val p = ProcessBuilder("su", "-c", "id").redirectErrorStream(true).start()
            val out = p.inputStream.bufferedReader().use { it.readText() }
            val finished = p.waitFor(12, TimeUnit.SECONDS)
            when {
                !finished -> RootState.Denied
                out.contains("uid=0") -> RootState.Ready
                else -> RootState.Denied
            }
        }.getOrElse { RootState.Unavailable }
        _state.value = st
        st
    }

    /** Forgets the cached grant so the next [authorize] re-probes (e.g. after revoking in Magisk). */
    fun reset() { _state.value = RootState.Unchecked }

    suspend fun exec(cmd: String, timeoutMs: Long = 30_000): ShellResult = withContext(Dispatchers.IO) {
        val p = runCatching { ProcessBuilder("su", "-c", cmd).redirectErrorStream(true).start() }
            .getOrElse { return@withContext ShellResult(-1, "su failed: ${it.message}", via = "Root") }
        val sb = StringBuilder()
        val reader = Thread {
            runCatching { p.inputStream.bufferedReader().use { r -> sb.append(r.readText()) } }
        }.also { it.start() }
        val finished = p.waitFor(timeoutMs, TimeUnit.MILLISECONDS)
        if (!finished) {
            p.destroyForcibly(); reader.join(500)
            return@withContext ShellResult(-1, sb.toString() + "\n[timed out after ${timeoutMs}ms]", via = "Root")
        }
        reader.join(800)
        ShellResult(p.exitValue(), sb.toString(), via = "Root")
    }
}

@EntryPoint
@InstallIn(SingletonComponent::class)
interface RootEntryPoint { fun rootShell(): RootShell }
