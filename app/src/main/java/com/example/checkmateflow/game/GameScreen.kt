package com.example.checkmateflow.game

import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.CornerSize
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.TextUnit
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.checkmateflow.domain.model.*
import com.example.checkmateflow.ui.theme.*

// ─────────────────────────────────────────────────────────────────────────────
// Spacing tokens  (8 dp grid, M3 §Spacing)
// ─────────────────────────────────────────────────────────────────────────────

private object Spacing {
    val xs  =  4.dp
    val s   =  8.dp
    val m   = 16.dp
    val l   = 24.dp
    val xl  = 32.dp
    val xxl = 48.dp
}

// ─────────────────────────────────────────────────────────────────────────────
// GameScreen
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Root screen: wires [Scaffold] shell to the [viewModel] and hosts every
 * sub-composable.  The [PromotionDialog] is placed *above* the Scaffold so it
 * covers the top bar and cannot be dismissed with a back gesture.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GameScreen(
    viewModel: ChessGameViewModel,
    onSettingsClick: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val uiState by viewModel.uiState.collectAsState()

    // Stable lambda references — new KFunction objects are created on every call to
    // viewModel::method, which would mark ChessBoard / GameTopBar / StatusSection as
    // changed even when neither the board state nor the handler's logic has changed.
    // Wrapping in remember() gives each call site a stable identity across recompositions.
    val onSquareClick      = remember(viewModel) { viewModel::onSquareClicked }
    val onPromotionChosen  = remember(viewModel) { viewModel::onPromotionChosen }
    val onNewGame          = remember(viewModel) { viewModel::onNewGame }
    val onUndoMove         = remember(viewModel) { viewModel::onUndoMove }

    // Promotion overlay — must be resolved before any other interaction
    uiState.promotionPending?.let { pending ->
        PromotionDialog(
            color         = pending.color,
            onPieceChosen = onPromotionChosen,
        )
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        topBar = {
            GameTopBar(
                canUndo    = uiState.canUndo,
                isGameOver = uiState.isGameOver,
                onNewGame  = onNewGame,
                onUndoMove = onUndoMove,
                onSettings = onSettingsClick,
            )
        },
        bottomBar = {
            StatusSection(
                uiState   = uiState,
                onNewGame = onNewGame,
            )
        },
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background),
            contentAlignment = Alignment.Center,
        ) {
            ChessBoard(
                board              = uiState.board,
                selectedSquare     = uiState.selectedSquare,
                legalTargetSquares = uiState.legalMoveTargets,
                lastMove           = uiState.lastMove,
                kingInCheckSquare  = uiState.kingInCheckSquare,
                isGameOver         = uiState.isGameOver,
                settings           = uiState.userSettings,
                onSquareClick      = onSquareClick,
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// GameTopBar
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Centered top bar with a single **⋮ overflow** menu so the title area stays
 * uncluttered on small screens.
 *
 * - *New Game* — always enabled.
 * - *Undo Move* — disabled when history is empty or the game has ended.
 * - (divider)
 * - *Settings* — navigates to the settings screen.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GameTopBar(
    canUndo:    Boolean,
    isGameOver: Boolean,
    onNewGame:  () -> Unit,
    onUndoMove: () -> Unit,
    onSettings: () -> Unit,
) {
    var menuExpanded by remember { mutableStateOf(false) }

    CenterAlignedTopAppBar(
        title = {
            Text(
                text       = "CheckmateFlow",
                style      = MaterialTheme.typography.titleLarge,
                fontWeight = FontWeight.Bold,
            )
        },
        actions = {
            Box {
                IconButton(onClick = { menuExpanded = true }) {
                    Icon(Icons.Default.MoreVert, contentDescription = "More options")
                }
                DropdownMenu(
                    expanded         = menuExpanded,
                    onDismissRequest = { menuExpanded = false },
                ) {
                    DropdownMenuItem(
                        text        = { Text("New Game") },
                        leadingIcon = { Icon(Icons.Default.Refresh, contentDescription = null) },
                        onClick     = { menuExpanded = false; onNewGame() },
                    )
                    DropdownMenuItem(
                        text        = { Text("Undo Move") },
                        leadingIcon = {
                            Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = null)
                        },
                        enabled = canUndo && !isGameOver,
                        onClick = { menuExpanded = false; onUndoMove() },
                    )
                    HorizontalDivider()
                    DropdownMenuItem(
                        text        = { Text("Settings") },
                        leadingIcon = { Icon(Icons.Default.Settings, contentDescription = null) },
                        onClick     = { menuExpanded = false; onSettings() },
                    )
                }
            }
        },
        colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
            containerColor    = MaterialTheme.colorScheme.surface,
            titleContentColor = MaterialTheme.colorScheme.onSurface,
        ),
    )
}

// ─────────────────────────────────────────────────────────────────────────────
// PromotionDialog
// ─────────────────────────────────────────────────────────────────────────────

/** Non-dismissable modal promotion picker. */
@Composable
private fun PromotionDialog(
    color:         PieceColor,
    onPieceChosen: (PieceType) -> Unit,
) {
    val choices = listOf(
        PieceType.QUEEN  to "♛",
        PieceType.ROOK   to "♜",
        PieceType.BISHOP to "♝",
        PieceType.KNIGHT to "♞",
    )
    val pieceColor  = if (color == PieceColor.WHITE) Color.White else Color(0xFF1A1A1A)
    val shadowColor = if (color == PieceColor.WHITE)
        Color.Black.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.40f)

    AlertDialog(
        onDismissRequest = { /* intentionally non-dismissable */ },
        title = {
            Text(
                text       = "Promote Pawn",
                style      = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
            )
        },
        text = {
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.s, Alignment.CenterHorizontally),
                modifier              = Modifier.fillMaxWidth(),
            ) {
                choices.forEach { (type, symbol) ->
                    Surface(
                        onClick  = { onPieceChosen(type) },
                        shape    = RoundedCornerShape(12.dp),
                        color    = MaterialTheme.colorScheme.surfaceVariant,
                        border   = BorderStroke(1.dp, MaterialTheme.colorScheme.outline),
                        modifier = Modifier.size(64.dp),
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Text(
                                text  = symbol,
                                fontSize = 36.sp,
                                color = pieceColor,
                                style = TextStyle(
                                    shadow = Shadow(shadowColor, Offset(1.5f, 1.5f), 3f)
                                ),
                            )
                        }
                    }
                }
            }
        },
        confirmButton = {},
        dismissButton = {},
    )
}

// ─────────────────────────────────────────────────────────────────────────────
// StatusSection
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Adaptive bottom panel with two distinct layouts:
 *
 * **Ongoing** — side-to-move dot + status text (turns error-red when in check,
 *   panel background animates to a subtle red tint) + move-history chip row.
 *
 * **Game over** — large result headline + *Play Again* button + move-history chip
 *   row.  The transition between both layouts is a directional crossfade via
 *   [AnimatedContent].
 */
@Composable
fun StatusSection(
    uiState:   GameUiState,
    onNewGame: () -> Unit,
) {
    val surfaceVariant  = MaterialTheme.colorScheme.surfaceVariant
    val checkTint       = CheckHighlight.copy(alpha = 0.12f)

    // Panel background pulses red on check
    val panelColor by animateColorAsState(
        targetValue   = if (uiState.isInCheck && !uiState.isGameOver) checkTint else surfaceVariant,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label         = "StatusPanelColor",
    )

    Surface(
        tonalElevation = 8.dp,
        modifier       = Modifier.fillMaxWidth(),
        color          = panelColor,
        shape          = MaterialTheme.shapes.extraLarge.copy(
            bottomStart = CornerSize(0.dp),
            bottomEnd   = CornerSize(0.dp),
        ),
    ) {
        Column(
            modifier = Modifier
                .padding(horizontal = Spacing.l, vertical = Spacing.m)
                .navigationBarsPadding(),
        ) {

            // ── Animated ongoing ↔ game-over transition ───────────────────────
            AnimatedContent(
                targetState  = uiState.isGameOver,
                transitionSpec = {
                    val enter = fadeIn(tween(280)) +
                            slideInVertically(tween(280, easing = FastOutSlowInEasing)) { -it / 5 }
                    val exit  = fadeOut(tween(180)) +
                            slideOutVertically(tween(180)) { it / 5 }
                    enter togetherWith exit
                },
                label = "StatusContent",
            ) { isOver ->
                if (isOver) {
                    GameOverContent(statusText = uiState.statusText, onNewGame = onNewGame)
                } else {
                    OngoingContent(uiState = uiState)
                }
            }

            HorizontalDivider(
                modifier  = Modifier.padding(vertical = Spacing.m),
                thickness = 1.dp,
                color     = MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f),
            )

            // ── Move history (always shown) ───────────────────────────────────
            MoveListRow(allMoves = uiState.moveHistoryNotation)
        }
    }
}

@Composable
private fun GameOverContent(statusText: String, onNewGame: () -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(Spacing.m)) {
        Text(
            text       = statusText,
            style      = MaterialTheme.typography.headlineMedium,
            fontWeight = FontWeight.Bold,
            color      = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Button(
            onClick = onNewGame,
            shape   = RoundedCornerShape(12.dp),
            colors  = ButtonDefaults.buttonColors(
                containerColor = MaterialTheme.colorScheme.primary,
            ),
        ) {
            Icon(
                imageVector        = Icons.Default.Refresh,
                contentDescription = null,
                modifier           = Modifier.size(ButtonDefaults.IconSize),
            )
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text("Play Again", style = MaterialTheme.typography.labelLarge)
        }
    }
}

@Composable
private fun OngoingContent(uiState: GameUiState) {
    Row(
        verticalAlignment = Alignment.CenterVertically,
        modifier          = Modifier.fillMaxWidth(),
    ) {
        // Side-to-move dot — white gets a visible outline in both themes
        Surface(
            modifier = Modifier.size(16.dp),
            shape    = CircleShape,
            color    = if (uiState.activeColor == PieceColor.WHITE) Color.White else Color.Black,
            border   = if (uiState.activeColor == PieceColor.WHITE)
                BorderStroke(1.dp, MaterialTheme.colorScheme.outline)
            else
                BorderStroke(1.dp, Color.White.copy(alpha = 0.4f)),
        ) {}
        Spacer(Modifier.width(Spacing.m))
        Text(
            text       = uiState.statusText,
            style      = MaterialTheme.typography.titleLarge,
            fontWeight = FontWeight.Bold,
            // Switch to error color when in check — reinforces the panel tint
            color      = if (uiState.isInCheck)
                MaterialTheme.colorScheme.error
            else
                MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// MoveListRow + MoveChip
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Horizontally scrollable chip row showing up to the last 10 half-moves.
 *
 * Each chip is styled by side (white = lighter, black = slightly tinted) and
 * recency (latest = [ColorScheme.primaryContainer]).  New chips slide in from
 * the right via [Modifier.animateItem].
 */
@Composable
private fun MoveListRow(allMoves: List<String>) {
    val recentMoves = allMoves.takeLast(10)
    val startIndex  = allMoves.size - recentMoves.size

    val listState = rememberLazyListState()
    LaunchedEffect(recentMoves.size) {
        if (recentMoves.isNotEmpty()) listState.animateScrollToItem(recentMoves.lastIndex)
    }

    Text(
        text          = "MOVES",
        style         = MaterialTheme.typography.labelLarge,
        fontWeight    = FontWeight.ExtraBold,
        color         = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f),
        letterSpacing = 2.sp,
    )
    Spacer(Modifier.height(Spacing.s))

    if (recentMoves.isEmpty()) {
        Text(
            text  = "Game start",
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
        )
    } else {
        LazyRow(
            state                 = listState,
            horizontalArrangement = Arrangement.spacedBy(Spacing.s),
            contentPadding        = PaddingValues(vertical = Spacing.xs),
        ) {
            items(
                count = recentMoves.size,
                key   = { localIdx -> startIndex + localIdx },
            ) { localIdx ->
                val globalIdx   = startIndex + localIdx
                val isWhiteMove = globalIdx % 2 == 0
                val isLatest    = localIdx == recentMoves.lastIndex

                MoveChip(
                    notation    = recentMoves[localIdx],
                    isWhiteMove = isWhiteMove,
                    isLatest    = isLatest,
                    modifier    = Modifier.animateItem(
                        placementSpec = spring(stiffness = Spring.StiffnessLow),
                    ),
                )
            }
        }
    }
}

@Composable
private fun MoveChip(
    notation:    String,
    isWhiteMove: Boolean,
    isLatest:    Boolean,
    modifier:    Modifier = Modifier,
) {
    val chipColor = when {
        isLatest    -> MaterialTheme.colorScheme.primaryContainer
        isWhiteMove -> MaterialTheme.colorScheme.surface
        else        -> MaterialTheme.colorScheme.surfaceVariant
    }
    val textColor = if (isLatest)
        MaterialTheme.colorScheme.onPrimaryContainer
    else
        MaterialTheme.colorScheme.onSurface

    Surface(
        color          = chipColor,
        shape          = RoundedCornerShape(8.dp),
        border         = if (!isLatest)
            BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant) else null,
        tonalElevation = if (isLatest) 4.dp else 0.dp,
        modifier       = modifier,
    ) {
        Text(
            text       = notation,
            modifier   = Modifier.padding(horizontal = 10.dp, vertical = 6.dp),
            style      = MaterialTheme.typography.bodyMedium,
            fontWeight = if (isLatest) FontWeight.SemiBold else FontWeight.Normal,
            color      = textColor,
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// ChessBoard
// ─────────────────────────────────────────────────────────────────────────────

/**
 * 8×8 board inside a rounded, elevated [Surface] frame.
 *
 * The frame shadow animates between 12 dp (idle) and 20 dp (piece lifted) via
 * [animateDpAsState], giving the impression of a piece being physically picked up.
 *
 * A 45 % black overlay is drawn on top when [isGameOver] to freeze the position
 * without hiding the final arrangement.
 */
@Composable
fun ChessBoard(
    board:             List<List<Piece?>>,
    selectedSquare:    Square?,
    legalTargetSquares: List<Square>,
    lastMove:          Move?,
    kingInCheckSquare: Square?,
    isGameOver:        Boolean,
    settings:          UserSettings,
    onSquareClick:     (Square) -> Unit,
) {
    val density = LocalDensity.current

    // ── Board-lift animation ──────────────────────────────────────────────────
    val boardElevation: Dp by animateDpAsState(
        targetValue   = if (selectedSquare != null) 20.dp else 12.dp,
        animationSpec = spring(stiffness = Spring.StiffnessMediumLow),
        label         = "BoardElevation",
    )

    Surface(
        modifier = Modifier
            .aspectRatio(1f)
            .padding(12.dp)
            .shadow(elevation = boardElevation, shape = RoundedCornerShape(12.dp)),
        shape = RoundedCornerShape(12.dp),
        color = if (settings.boardTheme == BoardTheme.WOOD) Color(0xFF5D4037) else Color(0xFF2B2B2B),
    ) {
        BoxWithConstraints(
            modifier = Modifier
                .fillMaxSize()
                .padding(4.dp)
                .clip(RoundedCornerShape(8.dp)),
        ) {
            val squareSize    = minOf(maxWidth, maxHeight) / 8
            val pieceFontSize = with(density) { (squareSize * 0.72f).toSp() }

            val ranks = if (settings.playerColor == PieceColor.WHITE)
                (7 downTo 0).toList() else (0..7).toList()
            val files = if (settings.playerColor == PieceColor.WHITE)
                (0..7).toList() else (7 downTo 0).toList()

            Column {
                for (rank in ranks) {
                    Row {
                        for (file in files) {
                            val square = Square(file, rank)
                            ChessSquare(
                                square            = square,
                                piece             = board[rank][file],
                                isDark            = (file + rank) % 2 == 0,
                                isSelected        = square == selectedSquare,
                                isLegalTarget     = square in legalTargetSquares,
                                isLastMoveFrom    = square == lastMove?.from,
                                isLastMoveTo      = square == lastMove?.to,
                                isKingInCheck     = square == kingInCheckSquare,
                                theme             = settings.boardTheme,
                                showCoordinates   = settings.showCoordinates,
                                isLeftmostColumn  = file == files.first(),
                                isBottomRow       = rank == ranks.last(),
                                pieceFontSize     = pieceFontSize,
                                modifier          = Modifier
                                    .size(squareSize)
                                    .clickable { onSquareClick(square) },
                            )
                        }
                    }
                }
            }

            // Game-over dim overlay
            if (isGameOver) {
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .background(Color.Black.copy(alpha = 0.45f)),
                )
            }
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// ChessSquare
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Single board square with three layered backgrounds:
 *
 * 1. **Base color** — static light/dark tile from the active theme.
 * 2. **Animated highlight** — cross-fades between states with strict priority:
 *    check (red) > selected (emerald) > last-move (blue) > transparent.
 * 3. **Check pulse** — an [CheckPulseOverlay] composable that adds a
 *    softly pulsing red layer *only* on the king-in-check square, so it
 *    visually throbs without any extra overhead on the other 63 squares.
 */
@Composable
private fun ChessSquare(
    square:           Square,
    piece:            Piece?,
    isDark:           Boolean,
    isSelected:       Boolean,
    isLegalTarget:    Boolean,
    isLastMoveFrom:   Boolean,
    isLastMoveTo:     Boolean,
    isKingInCheck:    Boolean,
    theme:            BoardTheme,
    showCoordinates:  Boolean,
    isLeftmostColumn: Boolean,
    isBottomRow:      Boolean,
    pieceFontSize:    TextUnit,
    modifier:         Modifier = Modifier,
) {
    val baseColor = when {
        theme == BoardTheme.WOOD && isDark -> Color(0xFF8D6E63)
        theme == BoardTheme.WOOD           -> Color(0xFFD7CCC8)
        isDark                             -> BoardDark
        else                               -> BoardLight
    }

    // Animated static highlight (handles entry/exit transitions)
    val highlightTarget = when {
        isKingInCheck                  -> CheckHighlight.copy(alpha = 0.70f)
        isSelected                     -> SelectionAccent.copy(alpha = 0.80f)
        isLastMoveFrom || isLastMoveTo -> LastMoveAccent.copy(alpha = 0.35f)
        else                           -> Color.Transparent
    }
    val highlight by animateColorAsState(
        targetValue   = highlightTarget,
        animationSpec = spring(stiffness = Spring.StiffnessLow),
        label         = "SquareHighlight",
    )

    val coordColor = if (isDark)
        Color.White.copy(alpha = 0.30f) else Color.Black.copy(alpha = 0.30f)

    Box(
        modifier         = modifier
            .background(baseColor)
            .background(highlight),
        contentAlignment = Alignment.Center,
    ) {
        // Pulsing overlay — only on the king that is in check
        if (isKingInCheck) CheckPulseOverlay()

        // Rank label — top-left of the leftmost column
        if (showCoordinates && isLeftmostColumn) {
            Text(
                text     = "${square.rank + 1}",
                modifier = Modifier.align(Alignment.TopStart).padding(Spacing.xs),
                style    = MaterialTheme.typography.labelSmall,
                color    = coordColor,
                fontSize = 8.sp,
            )
        }
        // File label — bottom-right of the bottom row
        if (showCoordinates && isBottomRow) {
            Text(
                text     = "${'a' + square.file}",
                modifier = Modifier.align(Alignment.BottomEnd).padding(Spacing.xs),
                style    = MaterialTheme.typography.labelSmall,
                color    = coordColor,
                fontSize = 8.sp,
            )
        }

        // Legal-move indicator — fades and scales in/out with AnimatedVisibility
        AnimatedVisibility(
            visible = isLegalTarget,
            enter   = fadeIn(spring(stiffness = Spring.StiffnessMediumLow)) +
                    scaleIn(spring(stiffness = Spring.StiffnessMediumLow), initialScale = 0.35f),
            exit    = fadeOut(spring(stiffness = Spring.StiffnessMediumLow)) +
                    scaleOut(spring(stiffness = Spring.StiffnessMediumLow), targetScale = 0.35f),
        ) {
            LegalMoveIndicator(isCapture = piece != null)
        }

        // Chess piece
        piece?.let {
            ChessPiece(piece = it, isSelected = isSelected, fontSize = pieceFontSize)
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// CheckPulseOverlay
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Infinite-transition overlay that adds a softly pulsing red tint on top of the
 * base [CheckHighlight] background already set by [animateColorAsState].
 *
 * Extracted as a separate composable so [rememberInfiniteTransition] is only
 * instantiated for the single king square that is actually in check, keeping the
 * other 63 squares free of any continuous animation overhead.
 */
@Composable
private fun CheckPulseOverlay() {
    val pulse   = rememberInfiniteTransition(label = "CheckPulse")
    val alpha by pulse.animateFloat(
        initialValue  = 0.00f,
        targetValue   = 0.22f,
        animationSpec = infiniteRepeatable(
            animation  = tween(durationMillis = 650, easing = FastOutSlowInEasing),
            repeatMode = RepeatMode.Reverse,
        ),
        label = "CheckPulseAlpha",
    )
    Box(
        modifier = Modifier
            .fillMaxSize()
            .background(CheckHighlight.copy(alpha = alpha)),
    )
}

// ─────────────────────────────────────────────────────────────────────────────
// LegalMoveIndicator
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Visual hint for a reachable destination square.
 *
 * - **Empty square** → small filled emerald dot (14 dp).
 * - **Capturable piece** → emerald ring drawn *around* the piece so it stays visible.
 *
 * The enter/exit animation is handled by the parent [AnimatedVisibility] in
 * [ChessSquare]; this composable only draws the static shape.
 */
@Composable
private fun LegalMoveIndicator(isCapture: Boolean) {
    if (isCapture) {
        Box(
            modifier = Modifier
                .size(38.dp)
                .clip(CircleShape)
                .border(4.dp, SelectionAccent.copy(alpha = 0.75f), CircleShape),
        )
    } else {
        Box(
            modifier = Modifier
                .size(14.dp)
                .clip(CircleShape)
                .background(SelectionAccent.copy(alpha = 0.55f)),
        )
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// ChessPiece
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Unicode chess glyph with two interactive animations:
 *
 * - **Scale spring** — piece bounces to 1.22× when selected and back to 1.0× on
 *   deselect, using [Spring.DampingRatioMediumBouncy] for a tactile feel.
 * - **Shadow contrast** — [TextStyle.shadow] adds a contrasting drop-shadow
 *   (dark behind white pieces, light behind dark pieces) so glyphs remain legible
 *   on any square color in both MODERN and WOOD themes, in both light and dark mode.
 */
@Composable
private fun ChessPiece(
    piece:     Piece,
    isSelected: Boolean,
    fontSize:  TextUnit,
) {
    val symbol = when (piece.type) {
        PieceType.KING   -> "♚"
        PieceType.QUEEN  -> "♛"
        PieceType.ROOK   -> "♜"
        PieceType.BISHOP -> "♝"
        PieceType.KNIGHT -> "♞"
        PieceType.PAWN   -> "♟"
    }

    val scale by animateFloatAsState(
        targetValue   = if (isSelected) 1.22f else 1.0f,
        animationSpec = spring(
            dampingRatio = Spring.DampingRatioMediumBouncy,
            stiffness    = Spring.StiffnessLow,
        ),
        label = "PieceScale",
    )

    val pieceColor  = if (piece.color == PieceColor.WHITE) Color.White else Color(0xFF1A1A1A)
    val shadowColor = if (piece.color == PieceColor.WHITE)
        Color.Black.copy(alpha = 0.55f) else Color.White.copy(alpha = 0.35f)

    Text(
        text     = symbol,
        fontSize = fontSize,
        color    = pieceColor,
        style    = TextStyle(
            shadow = Shadow(shadowColor, Offset(1.5f, 1.5f), blurRadius = 3f)
        ),
        modifier = Modifier
            .offset(y = (-1).dp)
            .scale(scale),
    )
}
