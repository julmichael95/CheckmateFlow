package com.example.checkmateflow.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class BoardTheme {
    WOOD, MODERN
}

@Serializable
data class UserSettings(
    val playerColor: PieceColor = PieceColor.WHITE,
    val boardTheme: BoardTheme = BoardTheme.MODERN,
    val showCoordinates: Boolean = true
)
