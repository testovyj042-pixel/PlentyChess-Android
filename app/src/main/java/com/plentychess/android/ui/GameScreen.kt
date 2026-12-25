package com.plentychess.android.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.horizontalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import com.plentychess.android.engine.EngineDifficulty

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GameScreen(vm: GameViewModel = viewModel()) {
    val state by vm.ui.collectAsState()
    var showDifficultyMenu by remember { mutableStateOf(false) }
    var fenDialog by remember { mutableStateOf(false) }
    var fenText by remember { mutableStateOf("") }

    Scaffold(
        topBar = {
            TopAppBar(
                title = { Text("PlentyChess") },
                actions = {
                    IconButton(onClick = { vm.flipBoard() }) { Text("⟲") }
                    IconButton(onClick = { showDifficultyMenu = true }) { Text("⚙") }
                }
            )
        }
    ) { padding ->
        Column(
            modifier = Modifier.padding(padding).padding(8.dp).fillMaxSize(),
        ) {
            state.engineError?.let {
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.errorContainer)) {
                    Text("Движок не найден: $it", modifier = Modifier.padding(12.dp))
                }
                Spacer(Modifier.height(8.dp))
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                EvalBar(state.evalCp, state.evalMate, state.sideToMove, Modifier.width(28.dp).height(280.dp))
                Spacer(Modifier.width(8.dp))
                ChessBoardView(
                    boardChars = state.boardChars,
                    selectedSquare = state.selectedSquare,
                    legalTargets = state.legalTargets,
                    lastMove = state.lastMove,
                    inCheckSquare = state.inCheckSquare,
                    bestMoveArrow = state.bestMoveArrow,
                    threatArrow = state.threatArrow,
                    flipped = state.boardFlipped,
                    onSquareTapped = vm::onSquareTapped,
                    modifier = Modifier.weight(1f)
                )
            }

            Spacer(Modifier.height(8.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("Глубина: ${state.engineDepth}", style = MaterialTheme.typography.labelMedium)
                Text("NPS: ${state.engineNps}", style = MaterialTheme.typography.labelMedium)
                Text("Уровень: ${state.difficulty.label}", style = MaterialTheme.typography.labelMedium)
                if (state.isEngineThinking) Text("думает…", style = MaterialTheme.typography.labelMedium, fontWeight = FontWeight.Bold)
            }

            Spacer(Modifier.height(8.dp))
            MultiPvPanel(state.multiPvLines)

            Spacer(Modifier.height(8.dp))
            Row(
                modifier = Modifier.horizontalScroll(rememberScrollState()),
                horizontalArrangement = Arrangement.spacedBy(6.dp)
            ) {
                Button(onClick = { vm.newGame(true) }) { Text("Новая (белые)") }
                Button(onClick = { vm.newGame(false) }) { Text("Новая (чёрные)") }
                Button(onClick = { vm.undo() }) { Text("Отменить") }
                Button(onClick = { vm.requestHint() }) { Text("Подсказка") }
                Button(onClick = { vm.toggleFreeAnalysis() }) {
                    Text(if (state.freeAnalysisMode) "Режим игры" else "Свободный анализ")
                }
                Button(onClick = { fenText = state.fen; fenDialog = true }) { Text("FEN / PGN") }
            }

            Spacer(Modifier.height(8.dp))
            Text("Ходы:", fontWeight = FontWeight.Bold)
            MoveHistoryRow(state.sanHistory)

            if (state.isGameOver) {
                Spacer(Modifier.height(8.dp))
                Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.secondaryContainer)) {
                    Text(state.gameOverText, modifier = Modifier.padding(12.dp), fontWeight = FontWeight.Bold)
                }
            }
        }
    }

    if (showDifficultyMenu) {
        AlertDialog(
            onDismissRequest = { showDifficultyMenu = false },
            confirmButton = { TextButton(onClick = { showDifficultyMenu = false }) { Text("Готово") } },
            title = { Text("Уровень сложности") },
            text = {
                Column {
                    EngineDifficulty.entries.forEach { d ->
                        Row(
                            modifier = Modifier.fillMaxWidth().clickableRow { vm.setDifficulty(d) },
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            RadioButton(selected = state.difficulty == d, onClick = { vm.setDifficulty(d) })
                            Column(Modifier.padding(start = 8.dp)) {
                                Text(d.label, fontWeight = FontWeight.Bold)
                                Text(d.approxElo, style = MaterialTheme.typography.bodySmall)
                            }
                        }
                    }
                }
            }
        )
    }

    if (fenDialog) {
        AlertDialog(
            onDismissRequest = { fenDialog = false },
            confirmButton = {
                TextButton(onClick = { vm.loadFen(fenText); fenDialog = false }) { Text("Загрузить FEN") }
            },
            dismissButton = { TextButton(onClick = { fenDialog = false }) { Text("Закрыть") } },
            title = { Text("FEN / PGN") },
            text = {
                Column {
                    OutlinedTextField(value = fenText, onValueChange = { fenText = it }, label = { Text("FEN") }, modifier = Modifier.fillMaxWidth())
                    Spacer(Modifier.height(8.dp))
                    Text("PGN:", fontWeight = FontWeight.Bold)
                    Text(vm.exportPgn(), style = MaterialTheme.typography.bodySmall)
                }
            }
        )
    }
}

@Composable
private fun EvalBar(cp: Int?, mate: Int?, sideToMove: com.plentychess.android.chess.Color, modifier: Modifier = Modifier) {
    // Fraction of the bar that is white, from a White-POV score.
    val fraction = when {
        mate != null -> if (mate > 0) 1f else 0f
        cp != null -> (0.5f + (cp.coerceIn(-1000, 1000) / 2000f))
        else -> 0.5f
    }
    Column(modifier = modifier.background(Color.Black)) {
        Box(Modifier.weight(1f - fraction).fillMaxWidth().background(Color.Black))
        Box(Modifier.weight(fraction).fillMaxWidth().background(Color.White))
    }
}

@Composable
private fun MultiPvPanel(lines: List<AnalysisLine>) {
    if (lines.isEmpty()) return
    Column {
        lines.take(3).forEach { line ->
            Text(
                "${line.rank}. [${line.scoreText}] d${line.depth}  " + line.sanMoves.joinToString(" "),
                style = MaterialTheme.typography.bodySmall
            )
        }
    }
}

@Composable
private fun MoveHistoryRow(sanHistory: List<String>) {
    LazyColumn(modifier = Modifier.heightIn(max = 90.dp)) {
        items(sanHistory.chunked(2)) { pair ->
            Text(pair.joinToString("   "), style = MaterialTheme.typography.bodySmall)
        }
    }
}

private fun Modifier.clickableRow(onClick: () -> Unit): Modifier =
    this.clickable(onClick = onClick)
