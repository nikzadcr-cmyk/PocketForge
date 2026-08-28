package com.pocketforge.app.terminal

import android.os.Build
import com.pocketforge.app.domain.model.TerminalLine
import kotlinx.coroutines.CoroutineDispatcher
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.BufferedReader
import java.io.File
import java.io.IOException
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit
import java.util.concurrent.atomic.AtomicBoolean
import javax.inject.Inject
import javax.inject.Singleton

/**
 * REAL shell session on top of Android's /system/bin/sh (toybox/mksh).
 * A persistent OS process is spawned; stdin/stdout/stderr are piped; environment
 * and working directory persist across commands because the shell stays alive.
 *
 * A PTY layer (JNI/NDK) can replace ProcessBuilder later — [TerminalEngine]
 * is the architectural seam (spec §15).
 */
interface TerminalEngine {
    fun write(command: String)
    fun resize(cols: Int, rows: Int)
    fun kill()
    fun isAlive(): Boolean
    /** Sends SIGINT to the foreground children of the shell (Ctrl+C). */
    fun sendInterrupt() {}
    /** Sends EOF semantics (Ctrl+D): writes exit to interactive shell. */
    fun sendEof() {}
    /** Returns the OS pid of the shell process (for /proc-based child control). */
    fun shellPid(): Int = -1
}

class ShellSession private constructor(
    private val workingDir: File,
    private val scope: CoroutineScope,
    private val io: CoroutineDispatcher,
    private val sink: (TerminalLine) -> Unit,
    private val onExit: () -> Unit,
    private val onReady: ((Boolean) -> Unit)?,
) : TerminalEngine {

    private var process: Process? = null
    private var stdin: OutputStreamWriter? = null
    private val alive = AtomicBoolean(false)
    @Volatile private var capturedPid: Int = -1

    companion object {
        val SHELL_CANDIDATES = listOf("/system/bin/sh", "/system/xbin/sh", "/bin/sh")
        val SHELL_PROC_NAMES = setOf("sh", "mksh", "toybox", "ash")
        val DEFAULT_PATH = buildString {
            append("/product/bin:/overlay/bin:/system/bin:/system/xbin")
            append(":/odm/bin:/vendor/bin:/system/vendor/bin")
            if (Build.VERSION.SDK_INT >= 29) append(":/apex/com.android.runtime/bin")
        }

        fun banner(cwd: String): TerminalLine = TerminalLine(
            "PocketForge shell — Android ${Build.VERSION.RELEASE} (API ${Build.VERSION.SDK_INT}) — cwd: $cwd",
            TerminalLine.Stream.SYSTEM
        )

        /** Creates and starts a session. [onReady] reports whether the OS shell spawned. */
        fun start(
            workingDir: File,
            scope: CoroutineScope,
            io: CoroutineDispatcher,
            sink: (TerminalLine) -> Unit,
            onExit: () -> Unit = {},
            onReady: ((Boolean) -> Unit)? = null,
        ): ShellSession {
            val s = ShellSession(workingDir, scope, io, sink, onExit, onReady)
            s.launchShell()
            return s
        }
    }

    private fun launchShell() {
        scope.launch(io) {
            try {
                val pb = ProcessBuilder(shellCommand())
                    .directory(workingDir)
                    .redirectErrorStream(false)
                val env = pb.environment()
                env["PATH"] = DEFAULT_PATH
                env["HOME"] = workingDir.absolutePath
                env["TERM"] = "xterm-256color"
                env["LANG"] = "en_US.UTF-8"
                env["POCKETFORGE"] = "1"

                val proc = pb.start()
                process = proc
                captureShellPid()
                alive.set(true)
                stdin = OutputStreamWriter(proc.outputStream, Charsets.UTF_8)
                onReady?.invoke(true)

                push(banner(workingDir.absolutePath))
                push(TerminalLine("${workingDir.absolutePath} $ ", TerminalLine.Stream.SYSTEM))

                scope.launch(io) { pump(proc, stderr = false) }
                scope.launch(io) { pump(proc, stderr = true) }

                scope.launch(io) {
                    val code = proc.waitFor()
                    alive.set(false)
                    push(TerminalLine("— process exited ($code) —", TerminalLine.Stream.SYSTEM))
                    onExit()
                }
            } catch (e: IOException) {
                alive.set(false)
                onReady?.invoke(false)
                push(TerminalLine("shell failed: ${e.message}", TerminalLine.Stream.SYSTEM))
            } catch (e: Throwable) {
                // Some OEM builds throw unexpected exceptions from ProcessBuilder;
                // never let them kill the app — report and fall back.
                alive.set(false)
                onReady?.invoke(false)
                push(TerminalLine("shell failed: ${e.javaClass.simpleName}: ${e.message}", TerminalLine.Stream.SYSTEM))
            }
        }
    }

    private fun shellCommand(): List<String> {
        val sh = SHELL_CANDIDATES.firstOrNull { File(it).canExecute() } ?: "/system/bin/sh"
        return listOf(sh)
    }

    private suspend fun pump(proc: Process, stderr: Boolean) {
        val stream = if (stderr) proc.errorStream else proc.inputStream
        val reader = BufferedReader(InputStreamReader(stream, Charsets.UTF_8))
        val sb = StringBuilder()
        try {
            while (true) {
                val c = reader.read()
                if (c < 0) break
                if (c == '\n'.code) {
                    flushLine(stderr, sb)
                } else if (c != '\r'.code) {
                    sb.append(c.toChar())
                }
            }
            flushLine(stderr, sb)
        } catch (_: IOException) {
        }
    }

    private fun flushLine(stderr: Boolean, sb: StringBuilder) {
        val text = sb.toString()
            .replace(Regex("\u001B\\[[0-9;]*[A-Za-z]"), "") // strip ANSI CSI
            .replace(Regex("[\u0000-\u0008\u000B\u000C\u000E-\u001F]"), "")
            .trimEnd('\r')
        sb.setLength(0)
        if (text.isNotEmpty()) {
            push(TerminalLine(text, if (stderr) TerminalLine.Stream.STDERR else TerminalLine.Stream.STDOUT))
        }
    }

    override fun write(command: String) {
        scope.launch(io) {
            val w = stdin
            if (w == null || !isAlive()) {
                push(TerminalLine("— session closed —", TerminalLine.Stream.SYSTEM))
                onExit()
                return@launch
            }
            try {
                w.write(command)
                w.write("\n")
                w.flush()
            } catch (_: IOException) {
                push(TerminalLine("write failed — session closed", TerminalLine.Stream.SYSTEM))
                alive.set(false)
                onExit()
            }
        }
    }

    /**
     * Captures the shell's OS pid right after spawn: the newest child of this app
     * whose executable is a shell (deterministic at spawn time, no pid() API needed).
     */
    private fun captureShellPid() {
        runCatching {
            val myPid = android.os.Process.myPid()
            capturedPid = ProcessKiller.list()
                .filter { it.ppid == myPid && it.comm in SHELL_PROC_NAMES }
                .maxByOrNull { it.pid }?.pid ?: -1
        }
    }

    /** Ctrl+C: SIGKILL the whole child tree of the shell (real interrupt for piped shells). */
    override fun sendInterrupt() {
        val pid = capturedPid
        if (pid <= 0) return
        scope.launch(io) {
            val n = ProcessKiller.killTree(pid)
            push(
                if (n > 0) TerminalLine("^C — stopped $n running process(es)", TerminalLine.Stream.SYSTEM)
                else TerminalLine("^C — no running foreground process", TerminalLine.Stream.SYSTEM)
            )
        }
    }

    /** Ctrl+D on a persistent shell closes it gracefully. */
    override fun sendEof() {
        scope.launch(io) {
            push(TerminalLine("exit", TerminalLine.Stream.STDIN))
            val w = stdin
            try {
                w?.write("exit\n")
                w?.flush()
            } catch (_: IOException) {
                kill()
            }
        }
    }

    override fun shellPid(): Int = capturedPid

    override fun resize(cols: Int, rows: Int) { /* PTY-only feature */ }

    override fun kill() {
        runCatching { process?.destroy() }
        scope.launch(io) {
            kotlinx.coroutines.delay(400)
            runCatching { process?.destroyForcibly() }
        }
        alive.set(false)
    }

    override fun isAlive(): Boolean =
        alive.get() && runCatching { process?.isAlive == true }.getOrDefault(false)

    private fun push(line: TerminalLine) {
        sink(line)
    }
}

/** One-shot command execution used by the Agent's run_command tool + build system. */
@Singleton
class CommandRunner @Inject constructor(
    @com.pocketforge.app.core.common.IoDispatcher private val io: CoroutineDispatcher,
) {
    data class RunResult(val exitCode: Int, val stdout: String, val stderr: String)

    @Volatile private var activeProcess: Process? = null

    /** Kills the currently running one-shot command (terminal Ctrl+C in per-command mode). */
    fun killActive() {
        runCatching { activeProcess?.destroyForcibly() }
    }

    suspend fun run(cwd: File, command: String, timeoutMs: Long = 30_000): RunResult = withContext(io) {
        val sh = ShellSession.SHELL_CANDIDATES.firstOrNull { File(it).canExecute() } ?: "/system/bin/sh"
        val pb = ProcessBuilder(sh, "-c", command).directory(cwd)
        pb.environment()["PATH"] = ShellSession.DEFAULT_PATH
        pb.environment()["HOME"] = cwd.absolutePath
        val proc = pb.start()
        activeProcess = proc
        val out = StringBuilder()
        val err = StringBuilder()
        val tOut = Thread { runCatching { proc.inputStream.bufferedReader().forEachLine { out.appendLine(it) } } }
        val tErr = Thread { runCatching { proc.errorStream.bufferedReader().forEachLine { err.appendLine(it) } } }
        tOut.start(); tErr.start()
        val done = CountDownLatch(1)
        Thread { runCatching { proc.waitFor() }; done.countDown() }.start()
        val finished = done.await(timeoutMs, TimeUnit.MILLISECONDS)
        activeProcess = null
        if (!finished) {
            proc.destroyForcibly()
            RunResult(-1, out.toString(), (if (err.isNotEmpty()) err.toString() + "\n" else "") + "timeout after ${timeoutMs}ms")
        } else {
            tOut.join(1500); tErr.join(1500)
            RunResult(proc.exitValue(), out.toString(), err.toString())
        }
    }

    /** True when the command matches dangerous patterns (spec §27). */
    fun isDangerous(command: String): Boolean {
        val normalized = command.trim().lowercase()
        val patterns = listOf(
            Regex("""\brm\s+(-[a-z]*[rf][a-z]*\s+|--recursive)"""),
            Regex("""\bmkfs\b"""),
            Regex("""\bdd\s+if="""),
            Regex("""\breboot\b"""),
            Regex("""^\s*su\b"""),
            Regex("""\bchmod\s+777\b"""),
            Regex("""\bchown\b"""),
            Regex("""\bmount\b"""),
            Regex("""\bpm\s+(install|uninstall)\b"""),
            Regex(""">\s*/dev/"""),
            Regex("""\bshutdown\b"""),
        )
        return patterns.any { it.containsMatchIn(normalized) }
    }
}
