package com.example.checkmateflow.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class PieceColor {
    WHITE,
    BLACK;

    /** Rank (0-indexed) where this color's pieces start. */
    val backRank: Int get() = if (this == WHITE) 0 else 7

    /** Rank where this color's pawns start. */
    val pawnRank: Int get() = if (this == WHITE) 1 else 6

    /** Rank a pawn must reach to promote. */
    val promotionRank: Int get() = if (this == WHITE) 7 else 0

    /** +1 for White (ranks increase), -1 for Black. */
    val pawnDirection: Int get() = if (this == WHITE) 1 else -1

    fun opposite(): PieceColor = if (this == WHITE) BLACK else WHITE
}
