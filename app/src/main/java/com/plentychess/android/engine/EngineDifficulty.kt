package com.plentychess.android.engine

/**
 * PlentyChess has no UCI_LimitStrength/UCI_Elo option (unlike Stockfish), so
 * these six ranks are an app-level approximation: we bound search time/depth
 * and, for the weaker ranks, sometimes pick a slightly-worse MultiPV line
 * instead of the engine's absolute best move.
 */
enum class EngineDifficulty(
    val label: String,
    val approxElo: String,
    val movetimeMs: Int?,
    val depth: Int?,
    val multiPv: Int,
    /** Chance (0..1) of NOT playing the top line but a lower-ranked MultiPV line instead. */
    val blunderChance: Double,
    val threads: Int,
    val hashMb: Int
) {
    BEGINNER("Новичок", "~800 ELO", movetimeMs = 60, depth = 4, multiPv = 4, blunderChance = 0.55, threads = 1, hashMb = 16),
    AMATEUR("Любитель", "~1100 ELO", movetimeMs = 120, depth = 6, multiPv = 4, blunderChance = 0.40, threads = 1, hashMb = 16),
    INTERMEDIATE("Середнячок", "~1450 ELO", movetimeMs = 300, depth = 8, multiPv = 3, blunderChance = 0.25, threads = 1, hashMb = 32),
    CLUB("Клубный игрок", "~1800 ELO", movetimeMs = 700, depth = 12, multiPv = 2, blunderChance = 0.12, threads = 2, hashMb = 64),
    MASTER("Мастер", "~2200 ELO", movetimeMs = 1500, depth = 16, multiPv = 1, blunderChance = 0.03, threads = 2, hashMb = 128),
    MAXIMUM("Максимум (PlentyChess Full Power)", "без ограничения", movetimeMs = 4000, depth = null, multiPv = 1, blunderChance = 0.0, threads = 4, hashMb = 256);

    companion object {
        /** Search timeout given to the process, generous relative to movetime so it never hard-kills a thinking move. */
        fun timeoutFor(difficulty: EngineDifficulty): Long =
            ((difficulty.movetimeMs ?: 8000) + 3000).toLong()
    }
}
