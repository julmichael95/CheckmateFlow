package com.example.checkmateflow.domain.model

import kotlinx.serialization.Serializable

@Serializable
enum class GameStatus {
    ONGOING,
    CHECKMATE,
    STALEMATE,
    DRAW_INSUFFICIENT_MATERIAL,
    DRAW_THREEFOLD_REPETITION,
    DRAW_FIFTY_MOVE_RULE
}
