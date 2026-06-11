package com.example.checkmateflow.game

import androidx.lifecycle.ViewModel
import androidx.lifecycle.ViewModelProvider
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.CreationExtras
import com.example.checkmateflow.data.SettingsRepository
import com.example.checkmateflow.domain.model.BoardTheme
import com.example.checkmateflow.domain.model.ChessGame
import com.example.checkmateflow.domain.model.GameStatus
import com.example.checkmateflow.domain.model.Move
import com.example.checkmateflow.domain.model.Piece
import com.example.checkmateflow.domain.model.PieceColor
import com.example.checkmateflow.domain.model.PieceType
import com.example.checkmateflow.domain.model.Square
import com.example.checkmateflow.domain.model.UserSettings
import androidx.compose.runtime.Immutable
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

// ─────────────────────────────────────────────────────────────────────────────
// UI state models
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Captures the from/to squares of a pawn move that requires a promotion choice.
 * Set on [GameUiState] while the picker dialog is visible; cleared once
 * [ChessGameViewModel.onPromotionChosen] is called.
 */
data class PromotionState(
    val from: Square,
    val to: Square,
    val color: PieceColor,
)

/**
 * Complete, immutable snapshot of everything the board UI needs to draw a single frame.
 *
 * All fields are derived from [ChessGame] + [UserSettings] by [ChessGameViewModel].
 * Composables read exclusively from this class — they never import from the domain layer
 * directly, which keeps the rendering logic decoupled from game rules.
 *
 * [@Immutable] tells the Compose compiler that every public property is stable after
 * construction and will never be mutated in place.  This allows the compiler to skip
 * recomposing composables whose [GameUiState] inputs have not changed (structural equality),
 * even though the class contains [List] fields that Compose would otherwise treat as
 * unstable.  The contract is upheld because every "update" replaces the whole instance
 * via [copy] — no list is ever mutated after it is assigned.
 *
 * @property board 8×8 matrix indexed `[rank][file]` (rank 0 = rank 1, file 0 = a-file).
 * @property activeColor The side whose turn it is to move.
 * @property selectedSquare Square the user has tapped to select a piece; null if nothing is
 *   selected.
 * @property legalMoveTargets Destination squares the selected piece can legally reach.
 *   Empty when nothing is selected.
 * @property lastMove The most recently played half-move, or null at game start.
 * @property moveHistoryNotation Formatted move list, e.g. `["1. e4", "e5", "2. Nf3", "Nc6"]`.
 * @property statusText Human-readable status for the status bar, e.g. `"White to move – check!"`.
 * @property isInCheck True when the active player's king is currently in check.
 * @property kingInCheckSquare The square occupied by the king that is in check; null otherwise.
 *   Passed separately so the board renderer can highlight it without scanning the board.
 * @property isGameOver True when [ChessGame.status] is not [GameStatus.ONGOING].
 * @property canUndo True when there is at least one move to undo.
 * @property promotionPending Non-null while the user must choose a promotion piece.
 * @property userSettings Current persisted display preferences.
 */
@Immutable
data class GameUiState(
    val board: List<List<Piece?>> = emptyBoard(),
    val activeColor: PieceColor = PieceColor.WHITE,
    val selectedSquare: Square? = null,
    val legalMoveTargets: List<Square> = emptyList(),
    val lastMove: Move? = null,
    val moveHistoryNotation: List<String> = emptyList(),
    val statusText: String = "White to move",
    val isInCheck: Boolean = false,
    val kingInCheckSquare: Square? = null,
    val isGameOver: Boolean = false,
    val canUndo: Boolean = false,
    val promotionPending: PromotionState? = null,
    val userSettings: UserSettings = UserSettings(),
) {
    companion object {
        fun emptyBoard(): List<List<Piece?>> = List(8) { List(8) { null } }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// ViewModel
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Bridge between the chess engine ([ChessGame]) and the Compose UI ([GameScreen]).
 *
 * ### Threading model
 * [game] and [currentSettings] are written and read **only on the main thread**.
 * Expensive engine calls ([ChessGame.getLegalMoves], [ChessGame.makeMove], etc.) are
 * dispatched to [Dispatchers.Default] via [withContext], but always receive a local
 * *snapshot* of [game] captured on the main thread before the context switch.
 * This eliminates data races without requiring a mutex.
 *
 * ### Startup
 * Two coroutines launch in [init]:
 * 1. A one-shot load that restores the most recently saved game from DataStore via
 *    `savedGameFlow.first()`.
 * 2. A long-running `collect` on `userSettingsFlow` that keeps [currentSettings] in sync.
 *
 * Both run on the main-thread dispatcher so they interleave cooperatively — whichever
 * DataStore flow emits first will update state, and the second will layer its changes on top.
 * The final steady state is always consistent.
 *
 * ### Promotion
 * When a pawn reaches the back rank there are four legal moves to the same destination
 * (one per promotable piece type). [onSquareClicked] detects this and suspends normal play
 * by setting [GameUiState.promotionPending]. The UI should display a picker; once the user
 * chooses, call [onPromotionChosen] to complete the move.
 *
 * ### Concurrency model
 * [gameMutex] serializes every coroutine that reads or writes [game].  Without it, two rapid
 * taps could each capture the *same* [game] snapshot, compute independent results, and race
 * to write back — the second write would silently discard the first move (lost-update).
 * The mutex is always acquired *inside* a `viewModelScope.launch` block (i.e. on the main
 * thread) so there is no risk of blocking the main thread; `withLock` suspends until the
 * previous coroutine finishes.
 */
class ChessGameViewModel(private val repository: SettingsRepository) : ViewModel() {

    // ── Engine state ──────────────────────────────────────────────────────────
    // Written and read exclusively while holding [gameMutex].

    private var game: ChessGame = ChessGame.newGame()
    private var currentSettings: UserSettings = UserSettings()

    /**
     * Serialises all coroutines that touch [game] so that rapid taps never
     * produce a lost-update race (two coroutines reading the same snapshot and
     * each writing back independently).
     */
    private val gameMutex = Mutex()

    // ── Exposed state ─────────────────────────────────────────────────────────

    private val _uiState = MutableStateFlow(buildUiState())
    val uiState: StateFlow<GameUiState> = _uiState.asStateFlow()

    // ── Initialization ────────────────────────────────────────────────────────

    init {
        // Load both saved game and user settings concurrently, then emit a single
        // consistent first frame.  Doing this in two separate coroutines caused a
        // one-frame flash where the restored board position was shown with default
        // settings (wrong theme / orientation) before the settings coroutine fired.
        viewModelScope.launch {
            val (savedGame, initialSettings) = coroutineScope {
                val gameDeferred     = async { repository.savedGameFlow.first() }
                val settingsDeferred = async { repository.userSettingsFlow.first() }
                Pair(gameDeferred.await(), settingsDeferred.await())
            }

            gameMutex.withLock {
                if (savedGame != null) game = savedGame
                currentSettings = initialSettings
                _uiState.value = buildUiState()
            }

            // Continuous: react to subsequent user-settings changes.
            repository.userSettingsFlow.collect { settings ->
                gameMutex.withLock {
                    currentSettings = settings
                    val s = _uiState.value
                    _uiState.value = buildUiState(
                        selectedSquare   = s.selectedSquare,
                        legalTargets     = s.legalMoveTargets,
                        promotionPending = s.promotionPending,
                    )
                }
            }
        }
    }

    // ── Public intents ────────────────────────────────────────────────────────

    /**
     * Primary touch handler wired to every square on the board.
     *
     * **State machine:**
     *
     * ```
     * ┌─────────────────────┬──────────────────────────────────────────────────────┐
     * │ Current state        │ Tap target                 │ Outcome                 │
     * ├─────────────────────┼────────────────────────────┼─────────────────────────┤
     * │ Nothing selected     │ Own piece                  │ Select + show targets   │
     * │ Nothing selected     │ Anything else              │ No-op                   │
     * │ Piece selected       │ Legal target (1 move)      │ Execute move            │
     * │ Piece selected       │ Legal target (4 moves)     │ Show promotion picker   │
     * │ Piece selected       │ Own piece (different sq)   │ Switch selection        │
     * │ Piece selected       │ Selected square (same sq)  │ Deselect                │
     * │ Piece selected       │ Anything else              │ Deselect                │
     * │ Promotion pending    │ Any                        │ Ignored                 │
     * └─────────────────────┴────────────────────────────┴─────────────────────────┘
     * ```
     */
    fun onSquareClicked(square: Square) {
        // Fast-path guard: check volatile flags before acquiring the mutex so
        // obviously-ignored taps (game over, awaiting promotion) are free.
        if (game.isOver) return
        if (_uiState.value.promotionPending != null) return

        viewModelScope.launch {
            gameMutex.withLock {
                // Re-check inside the lock: another coroutine might have changed
                // these flags between the guard above and lock acquisition.
                if (game.isOver) return@withLock
                if (_uiState.value.promotionPending != null) return@withLock

                val selected = _uiState.value.selectedSquare

                when {
                    // ── Nothing selected: try to pick up a piece ──────────────────
                    selected == null -> {
                        if (game.board[square]?.color == game.activeColor) {
                            val targets = legalTargetsFor(square)
                            _uiState.value = buildUiState(
                                selectedSquare = square,
                                legalTargets   = targets,
                            )
                        }
                    }

                    // ── Tap on the already-selected square: deselect ──────────────
                    square == selected -> {
                        _uiState.value = buildUiState()
                    }

                    // ── Piece selected — resolve the tap ──────────────────────────
                    else -> {
                        val candidates = movesFromTo(selected, square)
                        when {
                            candidates.isNotEmpty() -> applyOrPromote(candidates, selected, square)

                            game.board[square]?.color == game.activeColor -> {
                                val targets = legalTargetsFor(square)
                                _uiState.value = buildUiState(
                                    selectedSquare = square,
                                    legalTargets   = targets,
                                )
                            }

                            else -> _uiState.value = buildUiState()
                        }
                    }
                }
            }
        }
    }

    /**
     * Called by the promotion picker once the player has chosen a piece type.
     * Completes the pending pawn promotion and resumes normal play.
     *
     * Acquires [gameMutex] and re-reads [promotionPending] inside the lock so that
     * a rapid double-tap cannot apply the promotion twice if it was already cleared
     * by a concurrent coroutine.
     */
    fun onPromotionChosen(pieceType: PieceType) {
        if (_uiState.value.promotionPending == null) return
        viewModelScope.launch {
            gameMutex.withLock {
                val pending = _uiState.value.promotionPending ?: return@withLock
                val snapshot = game
                val move = withContext(Dispatchers.Default) {
                    snapshot.getLegalMoves(pending.from)
                        .first { it.to == pending.to && it.promotion == pieceType }
                }
                game = withContext(Dispatchers.Default) { snapshot.makeMove(move) }
                repository.saveGame(game)
                _uiState.value = buildUiState()
            }
        }
    }

    /**
     * Resets to a fresh standard game, clearing any persisted position.
     *
     * Acquires [gameMutex] so that an in-flight [onSquareClicked] coroutine
     * cannot write its result on top of the freshly-reset board.
     */
    fun onNewGame() {
        viewModelScope.launch {
            gameMutex.withLock {
                game = ChessGame.newGame()
                repository.clearGame()
                _uiState.value = buildUiState()
            }
        }
    }

    /**
     * Reverts the last half-move. No-op when move history is empty.
     * The new position is persisted after the undo.
     *
     * Acquires [gameMutex] for the same reason as [onNewGame]: the lock prevents
     * a racing [onSquareClicked] from applying a move to the pre-undo position.
     */
    fun onUndoMove() {
        viewModelScope.launch {
            gameMutex.withLock {
                val snapshot = game
                game = withContext(Dispatchers.Default) { snapshot.undoLastMove() }
                repository.saveGame(game)
                _uiState.value = buildUiState()
            }
        }
    }

    /**
     * Persists updated [UserSettings].
     * The [userSettingsFlow] collector in [init] will receive the emission and update state.
     */
    fun updateSettings(settings: UserSettings) {
        viewModelScope.launch {
            repository.saveUserSettings(settings)
        }
    }

    // ── Private helpers ───────────────────────────────────────────────────────

    /**
     * Returns destination squares reachable from [from] by the active player.
     * Runs on [Dispatchers.Default]; captures a snapshot of [game] before the switch.
     */
    private suspend fun legalTargetsFor(from: Square): List<Square> {
        val snapshot = game
        return withContext(Dispatchers.Default) {
            snapshot.getLegalMoves(from).map { it.to }
        }
    }

    /**
     * Returns all legal moves that start on [from] and end on [to].
     * Under normal play this returns exactly 1 move; it returns 4 only for pawn promotions.
     */
    private suspend fun movesFromTo(from: Square, to: Square): List<Move> {
        val snapshot = game
        return withContext(Dispatchers.Default) {
            snapshot.getLegalMoves(from).filter { it.to == to }
        }
    }

    /**
     * Either executes an unambiguous move or opens the promotion picker.
     *
     * [candidates] contains moves sharing the same [from]/[to] pair.
     * When [candidates].size == 1 the move is applied immediately.
     * When [candidates].size > 1 they are all pawn promotions; [GameUiState.promotionPending]
     * is set so the UI can surface the picker before play resumes.
     */
    private suspend fun applyOrPromote(candidates: List<Move>, from: Square, to: Square) {
        if (candidates.size == 1) {
            val snapshot = game
            game = withContext(Dispatchers.Default) { snapshot.makeMove(candidates.single()) }
            repository.saveGame(game)
            _uiState.value = buildUiState()
        } else {
            // Multiple candidates → all are pawn promotions to the same square.
            _uiState.value = buildUiState(
                selectedSquare   = from,
                legalTargets     = listOf(to),
                promotionPending = PromotionState(from, to, game.activeColor),
            )
        }
    }

    /**
     * Derives a [GameUiState] from the current [game] and [currentSettings].
     *
     * Transient overlay values ([selectedSquare], [legalTargets], [promotionPending]) default
     * to their "cleared" values so a plain `buildUiState()` call always resets selection.
     * Pass them explicitly to preserve selection across updates that don't change those values
     * (e.g. a settings change should not deselect a piece the user has already picked up).
     */
    private fun buildUiState(
        selectedSquare: Square? = null,
        legalTargets: List<Square> = emptyList(),
        promotionPending: PromotionState? = null,
    ): GameUiState {
        val inCheck = game.isInCheck()
        return GameUiState(
            board                = boardMatrix(),
            activeColor          = game.activeColor,
            selectedSquare       = selectedSquare,
            legalMoveTargets     = legalTargets,
            lastMove             = game.lastMove,
            moveHistoryNotation  = buildNotation(),
            statusText           = formatStatus(inCheck),
            isInCheck            = inCheck,
            kingInCheckSquare    = if (inCheck) game.board.kingSquare(game.activeColor) else null,
            isGameOver           = game.isOver,
            canUndo              = game.moveHistory.isNotEmpty(),
            promotionPending     = promotionPending,
            userSettings         = currentSettings,
        )
    }

    /** Converts [ChessGame.board] into the 8×8 list-of-lists the composable indexes by [rank][file]. */
    private fun boardMatrix(): List<List<Piece?>> =
        List(8) { rank -> List(8) { file -> game.board[Square(file, rank)] } }

    /**
     * Formats the move history for the scrollable chip row.
     *
     * White's moves are prefixed with the full-move number; Black's are not:
     * `["1. e4", "e5", "2. Nf3", "Nc6", "3. Bb5", "a6", …]`
     *
     * The destination square in algebraic notation is deliberately simple — it fits
     * the compact chip display and avoids the complexity of full SAN disambiguation.
     */
    private fun buildNotation(): List<String> =
        game.moveHistory.mapIndexed { index, move ->
            val prefix = if (index % 2 == 0) "${index / 2 + 1}. " else ""
            "$prefix${move.to.toAlgebraic()}"
        }

    /**
     * Returns a human-readable status string for the game status bar.
     *
     * Uses an en-dash (–) to match the typographic style of the app.
     */
    private fun formatStatus(inCheck: Boolean): String = when (game.status) {
        GameStatus.ONGOING -> {
            val side = if (game.activeColor == PieceColor.WHITE) "White" else "Black"
            if (inCheck) "$side to move – check!" else "$side to move"
        }
        GameStatus.CHECKMATE -> {
            val winner = if (game.activeColor == PieceColor.WHITE) "Black" else "White"
            "Checkmate – $winner wins!"
        }
        GameStatus.STALEMATE                  -> "Stalemate – draw"
        GameStatus.DRAW_INSUFFICIENT_MATERIAL -> "Draw – insufficient material"
        GameStatus.DRAW_THREEFOLD_REPETITION  -> "Draw – threefold repetition"
        GameStatus.DRAW_FIFTY_MOVE_RULE       -> "Draw – fifty-move rule"
    }

    // ── Factory ───────────────────────────────────────────────────────────────

    companion object {
        /**
         * Creates a [ViewModelProvider.Factory] that injects [repository] into this ViewModel.
         * Pass the result to `viewModel(factory = …)` at the call site in Compose.
         */
        fun provideFactory(repository: SettingsRepository): ViewModelProvider.Factory =
            object : ViewModelProvider.Factory {
                @Suppress("UNCHECKED_CAST")
                override fun <T : ViewModel> create(
                    modelClass: Class<T>,
                    extras: CreationExtras,
                ): T = ChessGameViewModel(repository) as T
            }
    }
}
