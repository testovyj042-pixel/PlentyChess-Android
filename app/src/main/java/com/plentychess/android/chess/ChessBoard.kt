package com.plentychess.android.chess

/**
 * Compact legal-move chess rules engine used purely for the UI (board state,
 * legality checks, SAN/FEN, highlighting legal destinations, game end
 * detection). The actual thinking is delegated to the native PlentyChess UCI
 * engine; this class never evaluates positions.
 */
class ChessBoard {
    val squares = arrayOfNulls<Piece>(64)
    var sideToMove: Color = Color.WHITE
        private set

    // Castling rights
    var whiteKingSide = true
    var whiteQueenSide = true
    var blackKingSide = true
    var blackQueenSide = true

    var enPassantTarget: Square? = null
    var halfMoveClock = 0
    var fullMoveNumber = 1

    val moveHistory = mutableListOf<Move>()
    val sanHistory = mutableListOf<String>()
    private val stateStack = mutableListOf<UndoState>()

    private data class UndoState(
        val captured: Piece?,
        val whiteKS: Boolean, val whiteQS: Boolean,
        val blackKS: Boolean, val blackQS: Boolean,
        val enPassant: Square?,
        val halfMove: Int,
        val rookFrom: Square? = null,
        val rookTo: Square? = null
    )

    init { resetToStartPosition() }

    fun resetToStartPosition() {
        loadFen(START_FEN)
    }

    fun loadFen(fen: String) {
        squares.fill(null)
        moveHistory.clear()
        sanHistory.clear()
        stateStack.clear()

        val parts = fen.trim().split(" ")
        val rows = parts[0].split("/")
        for (r in 0..7) {
            val rank = 7 - r
            var file = 0
            for (c in rows[r]) {
                if (c.isDigit()) {
                    file += c - '0'
                } else {
                    val color = if (c.isUpperCase()) Color.WHITE else Color.BLACK
                    val type = when (c.uppercaseChar()) {
                        'P' -> PieceType.PAWN
                        'N' -> PieceType.KNIGHT
                        'B' -> PieceType.BISHOP
                        'R' -> PieceType.ROOK
                        'Q' -> PieceType.QUEEN
                        'K' -> PieceType.KING
                        else -> error("Bad FEN piece $c")
                    }
                    squares[squareOf(file, rank)] = Piece(type, color)
                    file++
                }
            }
        }
        sideToMove = if (parts.getOrElse(1) { "w" } == "w") Color.WHITE else Color.BLACK
        val castling = parts.getOrElse(2) { "-" }
        whiteKingSide = castling.contains('K')
        whiteQueenSide = castling.contains('Q')
        blackKingSide = castling.contains('k')
        blackQueenSide = castling.contains('q')
        val ep = parts.getOrElse(3) { "-" }
        enPassantTarget = if (ep == "-") null else squareFromName(ep)
        halfMoveClock = parts.getOrElse(4) { "0" }.toIntOrNull() ?: 0
        fullMoveNumber = parts.getOrElse(5) { "1" }.toIntOrNull() ?: 1
    }

    fun toFen(): String {
        val sb = StringBuilder()
        for (r in 7 downTo 0) {
            var empty = 0
            for (f in 0..7) {
                val p = squares[squareOf(f, r)]
                if (p == null) {
                    empty++
                } else {
                    if (empty > 0) { sb.append(empty); empty = 0 }
                    sb.append(p.fenChar())
                }
            }
            if (empty > 0) sb.append(empty)
            if (r > 0) sb.append('/')
        }
        sb.append(if (sideToMove == Color.WHITE) " w " else " b ")
        var castling = ""
        if (whiteKingSide) castling += "K"
        if (whiteQueenSide) castling += "Q"
        if (blackKingSide) castling += "k"
        if (blackQueenSide) castling += "q"
        sb.append(if (castling.isEmpty()) "-" else castling)
        sb.append(" ")
        sb.append(enPassantTarget?.let { squareName(it) } ?: "-")
        sb.append(" ").append(halfMoveClock).append(" ").append(fullMoveNumber)
        return sb.toString()
    }

    fun pieceAt(sq: Square): Piece? = squares[sq]

    fun kingSquare(color: Color): Square =
        squares.indexOfFirst { it?.type == PieceType.KING && it.color == color }

    fun isSquareAttacked(sq: Square, byColor: Color): Boolean {
        // Pawns
        val dir = if (byColor == Color.WHITE) -1 else 1
        val pr = rankOf(sq) + dir
        if (pr in 0..7) {
            for (df in intArrayOf(-1, 1)) {
                val pf = fileOf(sq) + df
                if (pf in 0..7) {
                    val p = squares[squareOf(pf, pr)]
                    if (p != null && p.color == byColor && p.type == PieceType.PAWN) return true
                }
            }
        }
        // Knights
        for ((df, dr) in KNIGHT_DELTAS) {
            val f = fileOf(sq) + df; val r = rankOf(sq) + dr
            if (f in 0..7 && r in 0..7) {
                val p = squares[squareOf(f, r)]
                if (p != null && p.color == byColor && p.type == PieceType.KNIGHT) return true
            }
        }
        // King
        for ((df, dr) in KING_DELTAS) {
            val f = fileOf(sq) + df; val r = rankOf(sq) + dr
            if (f in 0..7 && r in 0..7) {
                val p = squares[squareOf(f, r)]
                if (p != null && p.color == byColor && p.type == PieceType.KING) return true
            }
        }
        // Sliding: bishop/queen diagonals, rook/queen orthogonals
        for ((df, dr) in BISHOP_DELTAS) {
            var f = fileOf(sq) + df; var r = rankOf(sq) + dr
            while (f in 0..7 && r in 0..7) {
                val p = squares[squareOf(f, r)]
                if (p != null) {
                    if (p.color == byColor && (p.type == PieceType.BISHOP || p.type == PieceType.QUEEN)) return true
                    break
                }
                f += df; r += dr
            }
        }
        for ((df, dr) in ROOK_DELTAS) {
            var f = fileOf(sq) + df; var r = rankOf(sq) + dr
            while (f in 0..7 && r in 0..7) {
                val p = squares[squareOf(f, r)]
                if (p != null) {
                    if (p.color == byColor && (p.type == PieceType.ROOK || p.type == PieceType.QUEEN)) return true
                    break
                }
                f += df; r += dr
            }
        }
        return false
    }

    fun isInCheck(color: Color): Boolean = isSquareAttacked(kingSquare(color), color.opposite())

    /** Pseudo-legal moves for the piece on [from], ignoring self-check. */
    private fun pseudoMovesFrom(from: Square): List<Move> {
        val piece = squares[from] ?: return emptyList()
        val moves = mutableListOf<Move>()
        val color = piece.color
        val file = fileOf(from); val rank = rankOf(from)

        fun addSliding(deltas: List<Pair<Int, Int>>) {
            for ((df, dr) in deltas) {
                var f = file + df; var r = rank + dr
                while (f in 0..7 && r in 0..7) {
                    val to = squareOf(f, r)
                    val occ = squares[to]
                    if (occ == null) {
                        moves += Move(from, to)
                    } else {
                        if (occ.color != color) moves += Move(from, to)
                        break
                    }
                    f += df; r += dr
                }
            }
        }

        when (piece.type) {
            PieceType.PAWN -> {
                val dir = if (color == Color.WHITE) 1 else -1
                val startRank = if (color == Color.WHITE) 1 else 6
                val promoRank = if (color == Color.WHITE) 7 else 0
                val oneStep = rank + dir
                if (oneStep in 0..7 && squares[squareOf(file, oneStep)] == null) {
                    if (oneStep == promoRank) {
                        for (pt in listOf(PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT)) {
                            moves += Move(from, squareOf(file, oneStep), MoveFlag.PROMOTION, pt)
                        }
                    } else {
                        moves += Move(from, squareOf(file, oneStep))
                        val twoStep = rank + dir * 2
                        if (rank == startRank && squares[squareOf(file, twoStep)] == null) {
                            moves += Move(from, squareOf(file, twoStep), MoveFlag.DOUBLE_PAWN)
                        }
                    }
                }
                for (df in intArrayOf(-1, 1)) {
                    val f = file + df
                    if (f !in 0..7) continue
                    val r = rank + dir
                    if (r !in 0..7) continue
                    val to = squareOf(f, r)
                    val occ = squares[to]
                    if (occ != null && occ.color != color) {
                        if (r == promoRank) {
                            for (pt in listOf(PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT)) {
                                moves += Move(from, to, MoveFlag.PROMOTION, pt)
                            }
                        } else {
                            moves += Move(from, to)
                        }
                    } else if (to == enPassantTarget) {
                        moves += Move(from, to, MoveFlag.EN_PASSANT)
                    }
                }
            }
            PieceType.KNIGHT -> {
                for ((df, dr) in KNIGHT_DELTAS) {
                    val f = file + df; val r = rank + dr
                    if (f in 0..7 && r in 0..7) {
                        val to = squareOf(f, r)
                        val occ = squares[to]
                        if (occ == null || occ.color != color) moves += Move(from, to)
                    }
                }
            }
            PieceType.BISHOP -> addSliding(BISHOP_DELTAS)
            PieceType.ROOK -> addSliding(ROOK_DELTAS)
            PieceType.QUEEN -> addSliding(BISHOP_DELTAS + ROOK_DELTAS)
            PieceType.KING -> {
                for ((df, dr) in KING_DELTAS) {
                    val f = file + df; val r = rank + dr
                    if (f in 0..7 && r in 0..7) {
                        val to = squareOf(f, r)
                        val occ = squares[to]
                        if (occ == null || occ.color != color) moves += Move(from, to)
                    }
                }
                // Castling
                val homeRank = if (color == Color.WHITE) 0 else 7
                if (rank == homeRank && file == 4 && !isInCheck(color)) {
                    val kingSideRight = if (color == Color.WHITE) whiteKingSide else blackKingSide
                    val queenSideRight = if (color == Color.WHITE) whiteQueenSide else blackQueenSide
                    val opp = color.opposite()
                    if (kingSideRight &&
                        squares[squareOf(5, homeRank)] == null && squares[squareOf(6, homeRank)] == null &&
                        squares[squareOf(7, homeRank)]?.let { it.type == PieceType.ROOK && it.color == color } == true &&
                        !isSquareAttacked(squareOf(5, homeRank), opp) && !isSquareAttacked(squareOf(6, homeRank), opp)
                    ) {
                        moves += Move(from, squareOf(6, homeRank), MoveFlag.CASTLE_KING)
                    }
                    if (queenSideRight &&
                        squares[squareOf(3, homeRank)] == null && squares[squareOf(2, homeRank)] == null &&
                        squares[squareOf(1, homeRank)] == null &&
                        squares[squareOf(0, homeRank)]?.let { it.type == PieceType.ROOK && it.color == color } == true &&
                        !isSquareAttacked(squareOf(3, homeRank), opp) && !isSquareAttacked(squareOf(2, homeRank), opp)
                    ) {
                        moves += Move(from, squareOf(2, homeRank), MoveFlag.CASTLE_QUEEN)
                    }
                }
            }
        }
        return moves
    }

    /** All fully legal moves for the side to move (or a single square if given). */
    fun legalMoves(from: Square? = null): List<Move> {
        val candidates = if (from != null) {
            val p = squares[from] ?: return emptyList()
            if (p.color != sideToMove) return emptyList()
            pseudoMovesFrom(from)
        } else {
            squares.indices.filter { squares[it]?.color == sideToMove }.flatMap { pseudoMovesFrom(it) }
        }
        val mover = sideToMove
        return candidates.filter { move ->
            makeMove(move)
            val ok = !isInCheck(mover)
            undoMove()
            ok
        }
    }

    /** Applies [move] unconditionally (caller must have validated legality upstream for public API). */
    fun makeMove(move: Move) {
        val piece = squares[move.from] ?: return
        val captured = squares[move.to]
        var rookFrom: Square? = null
        var rookTo: Square? = null

        val undo = UndoState(
            captured = captured,
            whiteKS = whiteKingSide, whiteQS = whiteQueenSide,
            blackKS = blackKingSide, blackQS = blackQueenSide,
            enPassant = enPassantTarget,
            halfMove = halfMoveClock
        )

        var newEnPassant: Square? = null

        when (move.flag) {
            MoveFlag.EN_PASSANT -> {
                val capturedPawnSq = squareOf(fileOf(move.to), rankOf(move.from))
                squares[capturedPawnSq] = null
            }
            MoveFlag.DOUBLE_PAWN -> {
                newEnPassant = squareOf(fileOf(move.from), (rankOf(move.from) + rankOf(move.to)) / 2)
            }
            MoveFlag.CASTLE_KING -> {
                val homeRank = rankOf(move.from)
                rookFrom = squareOf(7, homeRank); rookTo = squareOf(5, homeRank)
                squares[rookTo] = squares[rookFrom]; squares[rookFrom] = null
            }
            MoveFlag.CASTLE_QUEEN -> {
                val homeRank = rankOf(move.from)
                rookFrom = squareOf(0, homeRank); rookTo = squareOf(3, homeRank)
                squares[rookTo] = squares[rookFrom]; squares[rookFrom] = null
            }
            else -> {}
        }

        squares[move.to] = if (move.flag == MoveFlag.PROMOTION) Piece(move.promotion!!, piece.color) else piece
        squares[move.from] = null

        if (piece.type == PieceType.KING) {
            if (piece.color == Color.WHITE) { whiteKingSide = false; whiteQueenSide = false }
            else { blackKingSide = false; blackQueenSide = false }
        }
        if (piece.type == PieceType.ROOK) {
            when (move.from) {
                squareOf(0, 0) -> whiteQueenSide = false
                squareOf(7, 0) -> whiteKingSide = false
                squareOf(0, 7) -> blackQueenSide = false
                squareOf(7, 7) -> blackKingSide = false
            }
        }
        if (captured?.type == PieceType.ROOK) {
            when (move.to) {
                squareOf(0, 0) -> whiteQueenSide = false
                squareOf(7, 0) -> whiteKingSide = false
                squareOf(0, 7) -> blackQueenSide = false
                squareOf(7, 7) -> blackKingSide = false
            }
        }

        halfMoveClock = if (piece.type == PieceType.PAWN || captured != null) 0 else halfMoveClock + 1
        if (sideToMove == Color.BLACK) fullMoveNumber++
        enPassantTarget = newEnPassant
        sideToMove = sideToMove.opposite()

        stateStack.add(undo.copy(rookFrom = rookFrom, rookTo = rookTo))
        moveHistory.add(move)
    }

    fun undoMove() {
        if (moveHistory.isEmpty()) return
        val move = moveHistory.removeAt(moveHistory.lastIndex)
        val undo = stateStack.removeAt(stateStack.lastIndex)

        sideToMove = sideToMove.opposite()
        if (sideToMove == Color.BLACK) fullMoveNumber--

        val movedPiece = squares[move.to]!!
        squares[move.from] = if (move.flag == MoveFlag.PROMOTION) Piece(PieceType.PAWN, movedPiece.color) else movedPiece
        squares[move.to] = undo.captured

        if (move.flag == MoveFlag.EN_PASSANT) {
            val capturedPawnSq = squareOf(fileOf(move.to), rankOf(move.from))
            squares[capturedPawnSq] = Piece(PieceType.PAWN, sideToMove.opposite())
            squares[move.to] = null
        }
        if (undo.rookFrom != null && undo.rookTo != null) {
            squares[undo.rookFrom] = squares[undo.rookTo]
            squares[undo.rookTo] = null
        }

        whiteKingSide = undo.whiteKS; whiteQueenSide = undo.whiteQS
        blackKingSide = undo.blackKS; blackQueenSide = undo.blackQS
        enPassantTarget = undo.enPassant
        halfMoveClock = undo.halfMove
        if (sanHistory.isNotEmpty()) sanHistory.removeAt(sanHistory.lastIndex)
    }

    /** Plays [move] if legal, recording simplified SAN. Returns true if applied. */
    fun playIfLegal(move: Move): Boolean {
        val legal = legalMoves(move.from).firstOrNull {
            it.to == move.to && (move.flag != MoveFlag.PROMOTION || it.promotion == move.promotion)
        } ?: return false
        val san = toSan(legal)
        makeMove(legal)
        sanHistory.add(san)
        return true
    }

    fun isCheckmate(): Boolean = legalMoves().isEmpty() && isInCheck(sideToMove)
    fun isStalemate(): Boolean = legalMoves().isEmpty() && !isInCheck(sideToMove)

    private fun toSan(move: Move): String {
        if (move.flag == MoveFlag.CASTLE_KING) return "O-O"
        if (move.flag == MoveFlag.CASTLE_QUEEN) return "O-O-O"
        val piece = squares[move.from]!!
        val capture = squares[move.to] != null || move.flag == MoveFlag.EN_PASSANT
        val dest = squareName(move.to)
        val promo = move.promotion?.let { "=${it.san}" } ?: ""
        return if (piece.type == PieceType.PAWN) {
            val filePrefix = if (capture) "${('a' + fileOf(move.from))}x" else ""
            "$filePrefix$dest$promo"
        } else {
            "${piece.type.san}${if (capture) "x" else ""}$dest"
        }
    }

    companion object {
        const val START_FEN = "rnbqkbnr/pppppppp/8/8/8/8/PPPPPPPP/RNBQKBNR w KQkq - 0 1"

        private val KNIGHT_DELTAS = listOf(
            -2 to -1, -2 to 1, -1 to -2, -1 to 2, 1 to -2, 1 to 2, 2 to -1, 2 to 1
        )
        private val KING_DELTAS = listOf(
            -1 to -1, -1 to 0, -1 to 1, 0 to -1, 0 to 1, 1 to -1, 1 to 0, 1 to 1
        )
        private val BISHOP_DELTAS = listOf(-1 to -1, -1 to 1, 1 to -1, 1 to 1)
        private val ROOK_DELTAS = listOf(-1 to 0, 1 to 0, 0 to -1, 0 to 1)
    }
}
