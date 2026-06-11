package com.example.checkmateflow.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class Piece(
    val type: PieceType,
    val color: PieceColor,
    /**
     * Set to true once the piece has made its first move.
     * Relevant for castling eligibility (king and rooks) and
     * pawn double-push eligibility.
     */
    val hasMoved: Boolean = false,
)
