package com.plentychess.android.engine

import android.content.Context
import java.io.BufferedReader
import java.io.File
import java.io.InputStreamReader
import java.io.OutputStreamWriter
import java.util.concurrent.ConcurrentLinkedQueue
import java.util.concurrent.CountDownLatch
import java.util.concurrent.TimeUnit

/** One line of "info ..." output from the engine, partially parsed. */
data class EngineInfo(
    val depth: Int? = null,
    val multiPv: Int = 1,
    val scoreCp: Int? = null,
    val scoreMate: Int? = null,
    val nodes: Long? = null,
    val nps: Long? = null,
    val pv: List<String> = emptyList()
)

class EngineNotFoundException(message: String) : Exception(message)

/**
 * Thin process wrapper around the PlentyChess UCI binary. The engine binary
 * is expected to live at applicationInfo.nativeLibraryDir/libplentychess.so
 * (packaged there by Gradle from scripts/build_engine.sh / CI — see
 * app/build.gradle.kts: copyEngineBinaries).
 *
 * PlentyChess does not implement UCI_LimitStrength / UCI_Elo (it is a
 * free-strength engine with no built-in weakening), so "difficulty" here is
 * emulated at this layer: lower ranks ask for a short fixed movetime / depth
 * and then pick randomly (weighted towards the best line) among several
 * MultiPV candidates instead of always playing the top engine move.
 */
class UciEngine(context: Context) {

    private val binaryPath: String = File(context.applicationInfo.nativeLibraryDir, "libplentychess.so").absolutePath
    private var process: Process? = null
    private var writer: OutputStreamWriter? = null
    private var readerThread: Thread? = null

    @Volatile var isReady = false
        private set

    private val pendingInfos = ConcurrentLinkedQueue<EngineInfo>()
    @Volatile private var bestMoveLatch: CountDownLatch? = null
    @Volatile private var lastBestMove: String? = null
    @Volatile private var lastPonder: String? = null

    var onInfo: ((EngineInfo) -> Unit)? = null

    fun start() {
        val bin = File(binaryPath)
        if (!bin.exists()) {
            throw EngineNotFoundException(
                "PlentyChess engine binary not found at $binaryPath. " +
                    "Build it with scripts/build_engine.sh (see README.md) before running the app."
            )
        }
        val pb = ProcessBuilder(bin.absolutePath)
        pb.redirectErrorStream(true)
        process = pb.start()
        writer = OutputStreamWriter(process!!.outputStream)

        readerThread = Thread {
            val reader = BufferedReader(InputStreamReader(process!!.inputStream))
            reader.forEachLine { line -> handleLine(line) }
        }.apply { isDaemon = true; start() }

        send("uci")
        send("isready")
        waitUntilReady(5000)
    }

    private fun waitUntilReady(timeoutMs: Long) {
        val deadline = System.currentTimeMillis() + timeoutMs
        while (!isReady && System.currentTimeMillis() < deadline) {
            Thread.sleep(10)
        }
    }

    private fun handleLine(line: String) {
        when {
            line.startsWith("readyok") -> isReady = true
            line.startsWith("info") -> parseInfo(line)?.let { info ->
                pendingInfos.add(info)
                onInfo?.invoke(info)
            }
            line.startsWith("bestmove") -> {
                val tokens = line.trim().split(" ")
                lastBestMove = tokens.getOrNull(1)
                val ponderIdx = tokens.indexOf("ponder")
                lastPonder = if (ponderIdx >= 0) tokens.getOrNull(ponderIdx + 1) else null
                bestMoveLatch?.countDown()
            }
        }
    }

    private fun parseInfo(line: String): EngineInfo? {
        val tokens = line.trim().split(" ")
        var depth: Int? = null
        var multiPv = 1
        var scoreCp: Int? = null
        var scoreMate: Int? = null
        var nodes: Long? = null
        var nps: Long? = null
        var pv: List<String> = emptyList()

        var i = 0
        while (i < tokens.size) {
            when (tokens[i]) {
                "depth" -> depth = tokens.getOrNull(i + 1)?.toIntOrNull()
                "multipv" -> multiPv = tokens.getOrNull(i + 1)?.toIntOrNull() ?: 1
                "nodes" -> nodes = tokens.getOrNull(i + 1)?.toLongOrNull()
                "nps" -> nps = tokens.getOrNull(i + 1)?.toLongOrNull()
                "score" -> {
                    when (tokens.getOrNull(i + 1)) {
                        "cp" -> scoreCp = tokens.getOrNull(i + 2)?.toIntOrNull()
                        "mate" -> scoreMate = tokens.getOrNull(i + 2)?.toIntOrNull()
                    }
                }
                "pv" -> {
                    pv = tokens.subList(i + 1, tokens.size)
                    i = tokens.size
                }
            }
            i++
        }
        if (depth == null && scoreCp == null && scoreMate == null) return null
        return EngineInfo(depth, multiPv, scoreCp, scoreMate, nodes, nps, pv)
    }

    fun send(command: String) {
        writer?.let {
            it.write(command + "\n")
            it.flush()
        }
    }

    fun setOption(name: String, value: String) = send("setoption name $name value $value")

    fun newGame() = send("ucinewgame")

    fun setPosition(fen: String, moves: List<String> = emptyList()) {
        val movesPart = if (moves.isEmpty()) "" else " moves " + moves.joinToString(" ")
        send("position fen $fen$movesPart")
    }

    /**
     * Starts a search and blocks (on a background thread) until "bestmove" is
     * received or [timeoutMs] elapses. [multiPv] controls how many candidate
     * lines are requested; [movetimeMs] / [depth] bound the search — this is
     * the knob used to emulate the six difficulty ranks.
     */
    fun searchBlocking(multiPv: Int, movetimeMs: Int?, depth: Int?, timeoutMs: Long): SearchResult {
        pendingInfos.clear()
        setOption("MultiPV", multiPv.toString())
        bestMoveLatch = CountDownLatch(1)
        val goCmd = buildString {
            append("go")
            if (movetimeMs != null) append(" movetime $movetimeMs")
            if (depth != null) append(" depth $depth")
        }
        send(goCmd)
        bestMoveLatch?.await(timeoutMs, TimeUnit.MILLISECONDS)
        val infosByLine = pendingInfos.groupBy { it.multiPv }
            .mapValues { (_, v) -> v.maxByOrNull { it.depth ?: 0 } }
            .values.filterNotNull()
            .sortedBy { it.multiPv }
        return SearchResult(lastBestMove, lastPonder, infosByLine)
    }

    fun stop() {
        send("stop")
    }

    fun quit() {
        try {
            send("quit")
            process?.waitFor(500, TimeUnit.MILLISECONDS)
        } catch (_: Exception) {
        } finally {
            process?.destroy()
            readerThread?.interrupt()
        }
    }

    data class SearchResult(
        val bestMove: String?,
        val ponderMove: String?,
        val lines: List<EngineInfo>
    )
}
