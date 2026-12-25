package com.plentychess.android.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.plentychess.android.chess.ChessBoard
import com.plentychess.android.chess.Color
import com.plentychess.android.chess.Move
import com.plentychess.android.chess.MoveFlag
import com.plentychess.android.chess.PieceType
import com.plentychess.android.chess.Square
import com.plentychess.android.chess.squareFromName
import com.plentychess.android.chess.squareName
import com.plentychess.android.engine.EngineDifficulty
import com.plentychess.android.engine.EngineInfo
import com.plentychess.android.engine.EngineNotFoundException
import com.plentychess.android.engine.UciEngine
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.random.Random

data class AnalysisLine(val rank: Int, val scoreText: String, val depth: Int, val sanMoves: List<String>)

data class GameUiState(
    val fen: String = ChessBoard.START_FEN,
    val boardChars: List<String?> = List(64) { null },
    val sideToMove: Color = Color.WHITE,
    val selectedSquare: Square? = null,
    val legalTargets: Set<Square> = emptySet(),
    val lastMove: Pair<Square, Square>? = null,
    val bestMoveArrow: Pair<Square, Square>? = null,
    val threatArrow: Pair<Square, Square>? = null,
    val inCheckSquare: Square? = null,
    val sanHistory: List<String> = emptyList(),
    val historyCursor: Int = 0,
    val isGameOver: Boolean = false,
    val gameOverText: String = "",
    val isEngineThinking: Boolean = false,
    val boardFlipped: Boolean = false,
    val playerIsWhite: Boolean = true,
    val freeAnalysisMode: Boolean = false,
    val difficulty: EngineDifficulty = EngineDifficulty.INTERMEDIATE,
    val evalCp: Int? = null,
    val evalMate: Int? = null,
    val engineDepth: Int = 0,
    val engineNps: Long = 0,
    val multiPvLines: List<AnalysisLine> = emptyList(),
    val engineError: String? = null
)

class GameViewModel(application: Application) : AndroidViewModel(application) {

    private val board = ChessBoard()
    private var engine: UciEngine? = null

    private val _ui = MutableStateFlow(GameUiState())
    val ui: StateFlow<GameUiState> = _ui.asStateFlow()

    init {
        try {
            engine = UciEngine(application).also { eng ->
                eng.onInfo = { info -> viewModelScope.launch(Dispatchers.Main) { applyInfo(info) } }
                eng.start()
                eng.newGame()
            }
        } catch (e: EngineNotFoundException) {
            _ui.update { it.copy(engineError = e.message) }
        }
        syncBoardToUi()
    }

    private fun applyInfo(info: EngineInfo) {
        if (info.multiPv == 1) {
            _ui.update { it.copy(evalCp = info.scoreCp, evalMate = info.scoreMate, engineDepth = info.depth ?: it.engineDepth, engineNps = info.nps ?: it.engineNps) }
        }
    }

    fun newGame(playerIsWhite: Boolean = true, difficulty: EngineDifficulty = _ui.value.difficulty) {
        board.resetToStartPosition()
        engine?.newGame()
        _ui.update {
            GameUiState(
                playerIsWhite = playerIsWhite,
                boardFlipped = !playerIsWhite,
                difficulty = difficulty,
                engineError = it.engineError
            )
        }
        syncBoardToUi()
        if (!playerIsWhite) requestEngineMove()
    }

    fun setDifficulty(d: EngineDifficulty) = _ui.update { it.copy(difficulty = d) }
    fun flipBoard() = _ui.update { it.copy(boardFlipped = !it.boardFlipped) }
    fun toggleFreeAnalysis() = _ui.update { it.copy(freeAnalysisMode = !it.freeAnalysisMode) }

    fun loadFen(fen: String): Boolean = try {
        board.loadFen(fen)
        _ui.update { it.copy(selectedSquare = null, legalTargets = emptySet(), lastMove = null) }
        syncBoardToUi()
        true
    } catch (e: Exception) {
        false
    }

    fun exportFen(): String = board.toFen()
    fun exportPgn(): String = _ui.value.sanHistory.mapIndexed { i, san ->
        if (i % 2 == 0) "${i / 2 + 1}. $san" else san
    }.joinToString(" ")

    fun onSquareTapped(sq: Square) {
        val state = _ui.value
        if (state.isGameOver || state.isEngineThinking) return
        if (!state.freeAnalysisMode && board.sideToMove != (if (state.playerIsWhite) Color.WHITE else Color.BLACK)) return

        val selected = state.selectedSquare
        if (selected == null) {
            val piece = board.pieceAt(sq) ?: return
            if (!state.freeAnalysisMode && piece.color != board.sideToMove) return
            val targets = board.legalMoves(sq).map { it.to }.toSet()
            _ui.update { it.copy(selectedSquare = sq, legalTargets = targets) }
        } else {
            if (sq == selected) {
                _ui.update { it.copy(selectedSquare = null, legalTargets = emptySet()) }
                return
            }
            val movingPiece = board.pieceAt(selected)
            val isPromotion = movingPiece?.type == PieceType.PAWN && (sq / 8 == 0 || sq / 8 == 7)
            val move = Move(selected, sq, if (isPromotion) MoveFlag.PROMOTION else MoveFlag.NORMAL, if (isPromotion) PieceType.QUEEN else null)
            val applied = board.playIfLegal(move)
            if (applied) {
                _ui.update { it.copy(selectedSquare = null, legalTargets = emptySet(), lastMove = selected to sq) }
                syncBoardToUi()
                checkGameEnd()
                if (!_ui.value.isGameOver && !_ui.value.freeAnalysisMode) requestEngineMove()
            } else {
                val piece = board.pieceAt(sq)
                if (piece != null && (state.freeAnalysisMode || piece.color == board.sideToMove)) {
                    val targets = board.legalMoves(sq).map { it.to }.toSet()
                    _ui.update { it.copy(selectedSquare = sq, legalTargets = targets) }
                } else {
                    _ui.update { it.copy(selectedSquare = null, legalTargets = emptySet()) }
                }
            }
        }
    }

    fun undo() {
        if (board.moveHistory.isEmpty()) return
        board.undoMove()
        if (!_ui.value.freeAnalysisMode && board.moveHistory.isNotEmpty()) board.undoMove() // undo engine reply too
        _ui.update { it.copy(selectedSquare = null, legalTargets = emptySet(), lastMove = null, isGameOver = false, gameOverText = "") }
        syncBoardToUi()
    }

    fun requestHint() {
        viewModelScope.launch(Dispatchers.Default) {
            val eng = engine ?: return@launch
            eng.setPosition(board.toFen())
            val result = eng.searchBlocking(multiPv = 1, movetimeMs = 600, depth = null, timeoutMs = 2500)
            val best = result.bestMove ?: return@launch
            val from = squareFromName(best.substring(0, 2))
            val to = squareFromName(best.substring(2, 4))
            _ui.update { it.copy(bestMoveArrow = from to to) }
        }
    }

    private fun requestEngineMove() {
        val eng = engine ?: return
        val difficulty = _ui.value.difficulty
        _ui.update { it.copy(isEngineThinking = true) }
        viewModelScope.launch(Dispatchers.Default) {
            eng.setOption("Threads", difficulty.threads.toString())
            eng.setOption("Hash", difficulty.hashMb.toString())
            eng.setPosition(board.toFen())
            val result = eng.searchBlocking(
                multiPv = difficulty.multiPv,
                movetimeMs = difficulty.movetimeMs,
                depth = difficulty.depth,
                timeoutMs = EngineDifficulty.timeoutFor(difficulty)
            )

            val chosenUci = pickMove(result, difficulty)
            val lines = result.lines.mapIndexed { idx, info ->
                AnalysisLine(
                    rank = idx + 1,
                    scoreText = formatScore(info.scoreCp, info.scoreMate),
                    depth = info.depth ?: 0,
                    sanMoves = info.pv.take(6)
                )
            }

            launchOnMain {
                _ui.update { it.copy(isEngineThinking = false, multiPvLines = lines) }
                if (chosenUci != null && chosenUci.length >= 4) {
                    val from = squareFromName(chosenUci.substring(0, 2))
                    val to = squareFromName(chosenUci.substring(2, 4))
                    val promo = if (chosenUci.length > 4) pieceTypeFromChar(chosenUci[4]) else null
                    val move = Move(from, to, if (promo != null) MoveFlag.PROMOTION else MoveFlag.NORMAL, promo)
                    if (board.playIfLegal(move)) {
                        _ui.update { it.copy(lastMove = from to to) }
                        syncBoardToUi()
                        checkGameEnd()
                    }
                }
            }
        }
    }

    private fun pickMove(result: UciEngine.SearchResult, difficulty: EngineDifficulty): String? {
        if (difficulty.blunderChance <= 0.0 || result.lines.size <= 1) return result.bestMove
        return if (Random.nextDouble() < difficulty.blunderChance) {
            val alt = result.lines.drop(1).randomOrNull()
            alt?.pv?.firstOrNull() ?: result.bestMove
        } else {
            result.bestMove
        }
    }

    private fun pieceTypeFromChar(c: Char): PieceType? = when (c.lowercaseChar()) {
        'q' -> PieceType.QUEEN; 'r' -> PieceType.ROOK; 'b' -> PieceType.BISHOP; 'n' -> PieceType.KNIGHT
        else -> null
    }

    private fun formatScore(cp: Int?, mate: Int?): String = when {
        mate != null -> "#$mate"
        cp != null -> String.format("%+.2f", cp / 100.0)
        else -> "–"
    }

    private fun checkGameEnd() {
        when {
            board.isCheckmate() -> _ui.update { it.copy(isGameOver = true, gameOverText = "Мат! Победили " + if (board.sideToMove == Color.WHITE) "чёрные" else "белые") }
            board.isStalemate() -> _ui.update { it.copy(isGameOver = true, gameOverText = "Пат — ничья") }
            board.halfMoveClock >= 100 -> _ui.update { it.copy(isGameOver = true, gameOverText = "Ничья по правилу 50 ходов") }
        }
    }

    private fun syncBoardToUi() {
        val chars = (0 until 64).map { sq -> board.pieceAt(sq)?.unicode() }
        val checkSq = if (board.isInCheck(board.sideToMove)) board.kingSquare(board.sideToMove) else null
        _ui.update {
            it.copy(
                fen = board.toFen(),
                boardChars = chars,
                sideToMove = board.sideToMove,
                sanHistory = board.sanHistory.toList(),
                inCheckSquare = checkSq,
                bestMoveArrow = null,
                threatArrow = null
            )
        }
    }

    private suspend fun launchOnMain(block: () -> Unit) {
        kotlinx.coroutines.withContext(Dispatchers.Main) { block() }
    }

    override fun onCleared() {
        engine?.quit()
        super.onCleared()
    }
}
