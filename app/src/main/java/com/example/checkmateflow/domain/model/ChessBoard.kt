package com.example.checkmateflow.domain.model

import kotlinx.serialization.Serializable

/**
 * Snapshot of piece positions on a 64-square board.
 *
 * Immutable: every mutation produces a new [ChessBoard] via [copy].
 * Squares absent from [pieces] are empty.
 */
@Serializable
data class ChessBoard(
    val pieces: Map<Square, Piece> = startingPosition(),
) {
    /** Returns the piece on [square], or null if the square is empty. */
    operator fun get(square: Square): Piece? = pieces[square]

    /** True when [square] is occupied. */
    operator fun contains(square: Square): Boolean = square in pieces

    /** All squares occupied by [color]'s pieces. */
    fun squaresOf(color: PieceColor): List<Square> =
        pieces.entries.filter { it.value.color == color }.map { it.key }

    /** The square occupied by [color]'s king, or null when the king is absent (illegal position). */
    fun kingSquare(color: PieceColor): Square? =
        pieces.entries.find { it.value.type == PieceType.KING && it.value.color == color }?.key

    /** Returns a new board with [piece] placed on [square]. */
    fun withPiece(square: Square, piece: Piece): ChessBoard =
        copy(pieces = pieces + (square to piece))

    /** Returns a new board with [square] cleared. */
    fun withoutPiece(square: Square): ChessBoard =
        copy(pieces = pieces - square)

    companion object {
        /** Standard FIDE starting position. */
        fun startingPosition(): Map<Square, Piece> {
            val board = mutableMapOf<Square, Piece>()

            for (file in 0..7) {
                board[Square(file, PieceColor.WHITE.pawnRank)] = Piece(PieceType.PAWN, PieceColor.WHITE)
                board[Square(file, PieceColor.BLACK.pawnRank)] = Piece(PieceType.PAWN, PieceColor.BLACK)
            }

            placeBackRank(board, PieceColor.WHITE)
            placeBackRank(board, PieceColor.BLACK)

            return board
        }

        private val BACK_RANK_TYPES = listOf(
            PieceType.ROOK,
            PieceType.KNIGHT,
            PieceType.BISHOP,
            PieceType.QUEEN,
            PieceType.KING,
            PieceType.BISHOP,
            PieceType.KNIGHT,
            PieceType.ROOK,
        )

        private fun placeBackRank(board: MutableMap<Square, Piece>, color: PieceColor) {
            BACK_RANK_TYPES.forEachIndexed { file, type ->
                board[Square(file, color.backRank)] = Piece(type, color)
            }
        }
    }
}
