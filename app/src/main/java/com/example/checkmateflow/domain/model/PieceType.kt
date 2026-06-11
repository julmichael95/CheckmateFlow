package com.example.checkmateflow.domain.model

import kotlinx.serialization.Serializable

/** FEN / SAN symbol used to represent this piece type. Pawn uses 'P' in FEN. */
@Serializable
enum class PieceType(val symbol: Char) {
    KING('K'),
    QUEEN('Q'),
    ROOK('R'),
    BISHOP('B'),
    KNIGHT('N'),
    PAWN('P'),
}
