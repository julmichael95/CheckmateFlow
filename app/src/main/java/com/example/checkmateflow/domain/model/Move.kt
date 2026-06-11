package com.example.checkmateflow.domain.model

import kotlinx.serialization.Serializable

/**
 * Special circumstances that change how a move is executed or recorded.
 * A [Move] may carry zero or more flags simultaneously.
 */
@Serializable
enum class MoveFlag {
    /** King moves two squares toward the h-rook; rook jumps to f-file. */
    CASTLE_KINGSIDE,

    /** King moves two squares toward the a-rook; rook jumps to d-file. */
    CASTLE_QUEENSIDE,

    /**
     * Pawn captures the en-passant target square.
     * The captured pawn sits on [Move.from].rank, [Move.to].file — not on [Move.to].
     */
    EN_PASSANT,

    /**
     * Pawn advances two squares from its starting rank.
     * The square skipped becomes the en-passant target for the opponent's next ply.
     */
    PAWN_DOUBLE_PUSH,
}

/**
 * An immutable description of a single half-move (ply).
 *
 * ### Move-generation phase
 * [from], [to], [promotion], [captured], and [flags] are populated when the move is generated.
 * The four `prev*` / [movedPieceWasMoved] fields default to their zero values.
 *
 * ### Recording phase
 * [ChessGame.makeMove] stamps the `prev*` and [movedPieceWasMoved] fields before appending the
 * move to [ChessGame.moveHistory], enabling O(1) undo without replaying the full game.
 */
@Serializable
data class Move(
    val from: Square,
    val to: Square,
    val promotion: PieceType? = null,
    /** The piece removed from the board by this move, including en-passant victims. */
    val captured: Piece? = null,
    val flags: Set<MoveFlag> = emptySet(),

    // ── Undo metadata (set by ChessGame.makeMove) ────────────────────────────
    val prevCastlingRights: CastlingRights? = null,
    val prevEnPassantTarget: Square? = null,
    val prevHalfMoveClock: Int = 0,
    /** Whether the moving piece already had hasMoved == true before this ply. */
    val movedPieceWasMoved: Boolean = false,
) {
    val isPromotion: Boolean get() = promotion != null
    val isCapture: Boolean get() = captured != null
    val isCastle: Boolean get() = MoveFlag.CASTLE_KINGSIDE in flags || MoveFlag.CASTLE_QUEENSIDE in flags
    val isCastleKingside: Boolean get() = MoveFlag.CASTLE_KINGSIDE in flags
    val isCastleQueenside: Boolean get() = MoveFlag.CASTLE_QUEENSIDE in flags
    val isEnPassant: Boolean get() = MoveFlag.EN_PASSANT in flags
    val isPawnDoublePush: Boolean get() = MoveFlag.PAWN_DOUBLE_PUSH in flags

    /** Long-algebraic string for debugging/logging, e.g. "e2e4", "e7e8q". */
    override fun toString(): String =
        "${from}${to}${promotion?.symbol?.lowercaseChar() ?: ""}"
}
