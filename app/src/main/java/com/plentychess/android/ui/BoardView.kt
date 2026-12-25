package com.plentychess.android.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color as UiColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.plentychess.android.chess.fileOf
import com.plentychess.android.chess.rankOf
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin

private val LIGHT_SQUARE = UiColor(0xFFEBECD0)
private val DARK_SQUARE = UiColor(0xFF779556)
private val SELECTED = UiColor(0x66F6F669)
private val LAST_MOVE = UiColor(0x55F6F669)
private val CHECK_COLOR = UiColor(0x66FF4444)
private val TARGET_DOT = UiColor(0x55000000)
private val BEST_MOVE_ARROW = UiColor(0xCC2AA198)
private val THREAT_ARROW = UiColor(0xCCD33682)

@Composable
fun ChessBoardView(
    boardChars: List<String?>,
    selectedSquare: Int?,
    legalTargets: Set<Int>,
    lastMove: Pair<Int, Int>?,
    inCheckSquare: Int?,
    bestMoveArrow: Pair<Int, Int>?,
    threatArrow: Pair<Int, Int>?,
    flipped: Boolean,
    onSquareTapped: (Int) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(modifier = modifier.fillMaxWidth().aspectRatio(1f)) {
        // Squares + pieces, laid out as a Column of Rows of equally-weighted Boxes.
        androidx.compose.foundation.layout.Column(Modifier.fillMaxWidth().aspectRatio(1f)) {
            for (displayRow in 0..7) {
                androidx.compose.foundation.layout.Row(Modifier.fillMaxWidth()) {
                    for (displayCol in 0..7) {
                        val file = if (flipped) 7 - displayCol else displayCol
                        val rank = if (flipped) displayRow else 7 - displayRow
                        val sq = rank * 8 + file
                        val isLight = (file + rank) % 2 == 1
                        val baseColor = if (isLight) LIGHT_SQUARE else DARK_SQUARE
                        val overlay = when {
                            sq == inCheckSquare -> CHECK_COLOR
                            sq == selectedSquare -> SELECTED
                            lastMove != null && (sq == lastMove.first || sq == lastMove.second) -> LAST_MOVE
                            else -> UiColor.Transparent
                        }

                        Box(
                            modifier = Modifier
                                .weight(1f)
                                .aspectRatio(1f)
                                .background(baseColor)
                                .background(overlay)
                                .clickable { onSquareTapped(sq) },
                            contentAlignment = Alignment.Center
                        ) {
                            boardChars[sq]?.let { glyph ->
                                Text(glyph, fontSize = 28.sp)
                            }
                            if (sq in legalTargets && boardChars[sq] == null) {
                                Box(
                                    Modifier.size(14.dp).background(TARGET_DOT, shape = androidx.compose.foundation.shape.CircleShape)
                                )
                            } else if (sq in legalTargets) {
                                Box(
                                    Modifier
                                        .fillMaxWidth()
                                        .aspectRatio(1f)
                                        .background(UiColor.Transparent)
                                )
                            }
                        }
                    }
                }
            }
        }

        // Arrows overlay (best move / threat), drawn on top in square-fraction coordinates.
        Canvas(modifier = Modifier.fillMaxWidth().aspectRatio(1f)) {
            val cell = size.width / 8f
            fun centerOf(sq: Int): Offset {
                val file = fileOf(sq); val rank = rankOf(sq)
                val col = if (flipped) 7 - file else file
                val row = if (flipped) rank else 7 - rank
                return Offset(col * cell + cell / 2f, row * cell + cell / 2f)
            }
            fun drawArrow(pair: Pair<Int, Int>, color: UiColor) {
                val from = centerOf(pair.first); val to = centerOf(pair.second)
                drawLine(color, from, to, strokeWidth = cell * 0.12f, cap = StrokeCap.Round)
                val angle = atan2((to.y - from.y).toDouble(), (to.x - from.x).toDouble())
                val headLen = cell * 0.35
                val a1 = angle + Math.PI / 7
                val a2 = angle - Math.PI / 7
                val p1 = Offset(to.x - (headLen * cos(a1)).toFloat(), to.y - (headLen * sin(a1)).toFloat())
                val p2 = Offset(to.x - (headLen * cos(a2)).toFloat(), to.y - (headLen * sin(a2)).toFloat())
                drawLine(color, to, p1, strokeWidth = cell * 0.12f, cap = StrokeCap.Round)
                drawLine(color, to, p2, strokeWidth = cell * 0.12f, cap = StrokeCap.Round)
            }
            threatArrow?.let { drawArrow(it, THREAT_ARROW) }
            bestMoveArrow?.let { drawArrow(it, BEST_MOVE_ARROW) }
        }
    }
}
