package com.plentychess.android.chess

enum class Color { WHITE, BLACK;
    fun opposite(): Color = if (this == WHITE) BLACK else WHITE
}

enum class PieceType(val san: Char) {
    PAWN('P'), KNIGHT('N'), BISHOP('B'), ROOK('R'), QUEEN('Q'), KING('K')
}

data class Piece(val type: PieceType, val color: Color) {
    /** FEN / display character, uppercase for white, lowercase for black. */
    fun fenChar(): Char =
        if (color == Color.WHITE) type.san else type.san.lowercaseChar()

    /** Unicode chess glyph, used for board rendering (no external art/IP involved). */
    fun unicode(): String = when (color) {
        Color.WHITE -> when (type) {
            PieceType.KING -> "\u2654"
            PieceType.QUEEN -> "\u2655"
            PieceType.ROOK -> "\u2656"
            PieceType.BISHOP -> "\u2657"
            PieceType.KNIGHT -> "\u2658"
            PieceType.PAWN -> "\u2659"
        }
        Color.BLACK -> when (type) {
            PieceType.KING -> "\u265A"
            PieceType.QUEEN -> "\u265B"
            PieceType.ROOK -> "\u265C"
            PieceType.BISHOP -> "\u265D"
            PieceType.KNIGHT -> "\u265E"
            PieceType.PAWN -> "\u265F"
        }
    }
}

/** 0 = a1, 7 = h1, 56 = a8, 63 = h8 (classic little-endian rank-file board). */
typealias Square = Int

fun squareOf(file: Int, rank: Int): Square = rank * 8 + file
fun fileOf(sq: Square): Int = sq % 8
fun rankOf(sq: Square): Int = sq / 8

fun squareName(sq: Square): String {
    val file = ('a' + fileOf(sq))
    val rank = ('1' + rankOf(sq))
    return "$file$rank"
}

fun squareFromName(name: String): Square {
    val file = name[0] - 'a'
    val rank = name[1] - '1'
    return squareOf(file, rank)
}

enum class MoveFlag { NORMAL, DOUBLE_PAWN, EN_PASSANT, CASTLE_KING, CASTLE_QUEEN, PROMOTION }

data class Move(
    val from: Square,
    val to: Square,
    val flag: MoveFlag = MoveFlag.NORMAL,
    val promotion: PieceType? = null
) {
    /** UCI long algebraic notation, e.g. e2e4, e7e8q. */
    fun uci(): String {
        val promo = promotion?.san?.lowercaseChar()?.toString() ?: ""
        return squareName(from) + squareName(to) + promo
    }
}
