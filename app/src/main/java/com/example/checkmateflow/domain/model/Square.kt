package com.example.checkmateflow.domain.model

import kotlinx.serialization.Serializable

/**
 * A single board square.
 *
 * Coordinates are 0-indexed: file 0 = 'a', rank 0 = '1'.
 * So Square(4, 0) == e1, Square(0, 7) == a8.
 */
@Serializable
data class Square(val file: Int, val rank: Int) {

    /** Linear index 0-63, row-major (a1=0, b1=1, …, h8=63). */
    val index: Int get() = rank * 8 + file

    /** True when the coordinate is inside the 8×8 board. */
    val isValid: Boolean get() = file in 0..7 && rank in 0..7

    /** Standard algebraic notation, e.g. Square(4, 3) → "e4". */
    fun toAlgebraic(): String = "${'a' + file}${rank + 1}"

    override fun toString(): String = toAlgebraic()

    companion object {
        fun fromIndex(index: Int): Square = Square(index % 8, index / 8)

        /**
         * Parses a two-character algebraic string such as "e4".
         * Throws [IllegalArgumentException] for malformed input.
         */
        fun fromAlgebraic(notation: String): Square {
            require(notation.length == 2 && notation[0] in 'a'..'h' && notation[1] in '1'..'8') {
                "Invalid square notation: \"$notation\""
            }
            return Square(notation[0] - 'a', notation[1] - '1')
        }

        // Named constants for squares that appear repeatedly in castling and setup code.
        val A1 = Square(0, 0)
        val E1 = Square(4, 0)
        val H1 = Square(7, 0)
        val A8 = Square(0, 7)
        val E8 = Square(4, 7)
        val H8 = Square(7, 7)
    }
}
