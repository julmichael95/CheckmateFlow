package com.example.checkmateflow.domain.model

import kotlinx.serialization.Serializable

@Serializable
data class CastlingRights(
    val whiteKingSide: Boolean = true,
    val whiteQueenSide: Boolean = true,
    val blackKingSide: Boolean = true,
    val blackQueenSide: Boolean = true,
) {
    /** Whether [color] may still castle king-side. */
    fun kingSide(color: PieceColor): Boolean =
        if (color == PieceColor.WHITE) whiteKingSide else blackKingSide

    /** Whether [color] may still castle queen-side. */
    fun queenSide(color: PieceColor): Boolean =
        if (color == PieceColor.WHITE) whiteQueenSide else blackQueenSide

    /** Returns a copy with both castling rights for [color] revoked. */
    fun revokeAll(color: PieceColor): CastlingRights =
        if (color == PieceColor.WHITE) copy(whiteKingSide = false, whiteQueenSide = false)
        else copy(blackKingSide = false, blackQueenSide = false)

    companion object {
        /** No side may castle — used after loading positions where rights are unknown. */
        val NONE = CastlingRights(
            whiteKingSide = false,
            whiteQueenSide = false,
            blackKingSide = false,
            blackQueenSide = false,
        )
    }
}
