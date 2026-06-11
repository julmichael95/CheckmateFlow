package com.example.checkmateflow.domain.model

import kotlinx.serialization.Serializable

/**
 * Complete, immutable snapshot of a chess game, plus the full game-rules engine.
 *
 * Every public mutating operation ([makeMove], [undoLastMove]) returns a **new** [ChessGame];
 * this instance is never modified. Because the class is a `data class`, callers can safely
 * hold references to historical snapshots (e.g. for undo stacks in the UI layer).
 *
 * ### Usage
 * ```kotlin
 * var game = ChessGame.newGame()            // standard starting position
 * val moves = game.getLegalMoves(Square.E2) // e-pawn candidates
 * game = game.makeMove(moves.first())       // apply a move
 * game = game.undoLastMove()                // revert
 * ```
 *
 * ### Threefold repetition
 * Use [newGame] instead of the raw constructor so that the opening position is pre-seeded
 * into [positionHistory] and counted correctly toward the draw threshold.
 *
 * ### Fields follow FIDE / PGN conventions
 * - [halfMoveClock] — plies since the last pawn move or capture (50-move rule threshold: 100).
 * - [fullMoveNumber] — starts at 1, increments after each Black move.
 */
@Serializable
data class ChessGame(
    val board: ChessBoard = ChessBoard(),
    val activeColor: PieceColor = PieceColor.WHITE,
    val castlingRights: CastlingRights = CastlingRights(),
    val enPassantTarget: Square? = null,
    val moveHistory: List<Move> = emptyList(),
    val halfMoveClock: Int = 0,
    val fullMoveNumber: Int = 1,
    val status: GameStatus = GameStatus.ONGOING,
    /**
     * Position keys appended after every half-move.
     * Each key encodes board layout + active color + castling rights + en-passant target.
     * Repeated keys indicate position repetition.
     */
    val positionHistory: List<String> = emptyList(),
) {

    // ─────────────────────────────────────────────────────────────────────────
    // Public read-only properties
    // ─────────────────────────────────────────────────────────────────────────

    val isOver: Boolean get() = status != GameStatus.ONGOING
    val lastMove: Move? get() = moveHistory.lastOrNull()

    // ─────────────────────────────────────────────────────────────────────────
    // Public API
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Returns all legal moves for the piece on [from].
     *
     * Returns an empty list when [from] is empty or occupied by the non-active color.
     * All returned moves are guaranteed to leave the active king out of check.
     */
    fun getLegalMoves(from: Square): List<Move> {
        val piece = board[from] ?: return emptyList()
        if (piece.color != activeColor) return emptyList()
        return pseudoLegalMoves(from).filter { isLegal(it) }
    }

    /**
     * Returns all legal moves available to the active color.
     * An empty result means the game is over (checkmate or stalemate).
     */
    fun getAllLegalMoves(): List<Move> =
        board.squaresOf(activeColor).flatMap { getLegalMoves(it) }

    /**
     * Applies [move] to the current position and returns the resulting [ChessGame].
     *
     * The move must originate from [getLegalMoves] or [getAllLegalMoves].
     * Passing an illegal move is a programming error and produces undefined state.
     * Returns `this` unchanged when the game is already over or when [move.from] is empty.
     */
    fun makeMove(move: Move): ChessGame {
        if (isOver) return this
        val movingPiece = board[move.from] ?: return this

        // Stamp undo metadata before any state changes
        val annotatedMove = move.copy(
            prevCastlingRights  = castlingRights,
            prevEnPassantTarget = enPassantTarget,
            prevHalfMoveClock   = halfMoveClock,
            movedPieceWasMoved  = movingPiece.hasMoved,
        )

        val newBoard           = applyToBoard(move, movingPiece)
        val newCastlingRights  = updatedCastlingRights(move, movingPiece)
        val newEnPassantTarget = if (move.isPawnDoublePush)
            Square(move.from.file, (move.from.rank + move.to.rank) / 2)
        else null

        val newHalfMoveClock = if (movingPiece.type == PieceType.PAWN || move.isCapture) 0
                               else halfMoveClock + 1
        val newFullMoveNumber = if (activeColor == PieceColor.BLACK) fullMoveNumber + 1
                                else fullMoveNumber

        val next = copy(
            board           = newBoard,
            activeColor     = activeColor.opposite(),
            castlingRights  = newCastlingRights,
            enPassantTarget = newEnPassantTarget,
            moveHistory     = moveHistory + annotatedMove,
            halfMoveClock   = newHalfMoveClock,
            fullMoveNumber  = newFullMoveNumber,
        )

        val posKey = next.positionKey()
        return next.copy(positionHistory = positionHistory + posKey).withUpdatedStatus()
    }

    /**
     * Reverses the last half-move and returns the previous position.
     * Returns `this` unchanged when [moveHistory] is empty.
     */
    fun undoLastMove(): ChessGame {
        if (moveHistory.isEmpty()) return this
        val last = moveHistory.last()
        val pieces = board.pieces.toMutableMap()

        // ── 1. Move the piece back to its origin ─────────────────────────────
        val movedPiece = pieces.remove(last.to) ?: return this
        val restoredPiece = when {
            last.isPromotion -> Piece(PieceType.PAWN, movedPiece.color, hasMoved = last.movedPieceWasMoved)
            else             -> movedPiece.copy(hasMoved = last.movedPieceWasMoved)
        }
        pieces[last.from] = restoredPiece

        // ── 2. Restore any captured piece ────────────────────────────────────
        // En-passant victims sit on a different square than the move destination.
        if (last.captured != null) {
            val captureSquare = if (last.isEnPassant)
                Square(last.to.file, last.from.rank)
            else
                last.to
            pieces[captureSquare] = last.captured
        }

        // ── 3. Restore the rook for castling ─────────────────────────────────
        // Castling is only legal when the rook has not moved, so hasMoved = false is always correct.
        if (last.isCastleKingside) {
            val rank = last.from.rank
            pieces.remove(Square(5, rank))?.let { rook ->
                pieces[Square(7, rank)] = rook.copy(hasMoved = false)
            }
        } else if (last.isCastleQueenside) {
            val rank = last.from.rank
            pieces.remove(Square(3, rank))?.let { rook ->
                pieces[Square(0, rank)] = rook.copy(hasMoved = false)
            }
        }

        // ── 4. Restore scalar game state ─────────────────────────────────────
        val prevFullMove = if (activeColor == PieceColor.WHITE) fullMoveNumber - 1 else fullMoveNumber

        return copy(
            board           = ChessBoard(pieces),
            activeColor     = activeColor.opposite(),
            castlingRights  = last.prevCastlingRights ?: castlingRights,
            enPassantTarget = last.prevEnPassantTarget,
            moveHistory     = moveHistory.dropLast(1),
            halfMoveClock   = last.prevHalfMoveClock,
            fullMoveNumber  = prevFullMove,
            status          = GameStatus.ONGOING,
            positionHistory = positionHistory.dropLast(1),
        )
    }

    /**
     * Returns true if [color]'s king is currently in check.
     * Defaults to [activeColor] so callers can write `game.isInCheck()`.
     */
    fun isInCheck(color: PieceColor = activeColor): Boolean {
        val kingSquare = board.kingSquare(color) ?: return false
        return isAttackedOn(board, kingSquare, color.opposite())
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Pseudo-legal move generation
    //
    // Pseudo-legal moves obey all geometric piece rules but do NOT guarantee
    // the moving king is left out of check — that is enforced by isLegal().
    // ─────────────────────────────────────────────────────────────────────────

    private fun pseudoLegalMoves(from: Square): List<Move> {
        val piece = board[from] ?: return emptyList()
        return when (piece.type) {
            PieceType.PAWN   -> pawnMoves(from, piece)
            PieceType.KNIGHT -> leaperMoves(from, piece, KNIGHT_OFFSETS)
            PieceType.BISHOP -> sliderMoves(from, piece, DIAGONAL_DIRS)
            PieceType.ROOK   -> sliderMoves(from, piece, ORTHOGONAL_DIRS)
            PieceType.QUEEN  -> sliderMoves(from, piece, ALL_DIRS)
            PieceType.KING   -> kingMoves(from, piece)
        }
    }

    private fun pawnMoves(from: Square, piece: Piece): List<Move> {
        val moves   = mutableListOf<Move>()
        val dir     = piece.color.pawnDirection
        val promoRk = piece.color.promotionRank

        // ── Single push ──────────────────────────────────────────────────────
        val push1 = Square(from.file, from.rank + dir)
        if (push1.isValid && board[push1] == null) {
            if (push1.rank == promoRk) {
                PROMOTION_TYPES.forEach { promo ->
                    moves += Move(from = from, to = push1, promotion = promo)
                }
            } else {
                moves += Move(from = from, to = push1)

                // Double push — only from the pawn's starting rank
                if (from.rank == piece.color.pawnRank) {
                    val push2 = Square(from.file, from.rank + 2 * dir)
                    if (board[push2] == null) {
                        moves += Move(from = from, to = push2, flags = setOf(MoveFlag.PAWN_DOUBLE_PUSH))
                    }
                }
            }
        }

        // ── Diagonal captures (including promotion captures) ──────────────────
        for (df in listOf(-1, 1)) {
            val capSq = Square(from.file + df, from.rank + dir)
            if (!capSq.isValid) continue
            val victim = board[capSq]

            when {
                // Normal capture
                victim != null && victim.color != piece.color -> {
                    if (capSq.rank == promoRk) {
                        PROMOTION_TYPES.forEach { promo ->
                            moves += Move(from = from, to = capSq, promotion = promo, captured = victim)
                        }
                    } else {
                        moves += Move(from = from, to = capSq, captured = victim)
                    }
                }

                // En-passant capture
                capSq == enPassantTarget -> {
                    val capturedPawn = board[Square(capSq.file, from.rank)]
                    moves += Move(
                        from     = from,
                        to       = capSq,
                        captured = capturedPawn,
                        flags    = setOf(MoveFlag.EN_PASSANT),
                    )
                }
            }
        }

        return moves
    }

    /** Generates moves for a piece that jumps to fixed offsets (knight, king adjacency). */
    private fun leaperMoves(
        from: Square,
        piece: Piece,
        offsets: List<Pair<Int, Int>>,
    ): List<Move> = offsets.mapNotNull { (df, dr) ->
        val to = Square(from.file + df, from.rank + dr)
        if (!to.isValid) return@mapNotNull null
        val victim = board[to]
        if (victim?.color == piece.color) return@mapNotNull null
        Move(from = from, to = to, captured = victim)
    }

    /** Generates moves for a sliding piece (bishop, rook, queen). */
    private fun sliderMoves(
        from: Square,
        piece: Piece,
        directions: List<Pair<Int, Int>>,
    ): List<Move> {
        val moves = mutableListOf<Move>()
        for ((df, dr) in directions) {
            var sq = Square(from.file + df, from.rank + dr)
            while (sq.isValid) {
                val occupant = board[sq]
                when {
                    occupant == null              -> moves += Move(from = from, to = sq)
                    occupant.color != piece.color -> { moves += Move(from = from, to = sq, captured = occupant); break }
                    else                          -> break   // blocked by own piece
                }
                sq = Square(sq.file + df, sq.rank + dr)
            }
        }
        return moves
    }

    private fun kingMoves(from: Square, piece: Piece): List<Move> {
        val moves = leaperMoves(from, piece, KING_OFFSETS).toMutableList()
        addCastlingMoves(from, piece, moves)
        return moves
    }

    /**
     * Appends any legal castling moves for [piece] to [moves].
     *
     * FIDE rules verified here:
     *  - King and rook must not have moved ([hasMoved] == false AND [castlingRights] flag set).
     *  - All squares between king and rook must be empty.
     *  - King must not be in check on its current square.
     *  - King must not pass through an attacked square.
     *
     * The "king must not land on an attacked square" rule is handled by the legality filter,
     * which simulates the full move.
     */
    private fun addCastlingMoves(from: Square, piece: Piece, moves: MutableList<Move>) {
        val opponent = piece.color.opposite()
        val rank     = from.rank

        // Cannot castle out of check
        if (isAttackedOn(board, from, opponent)) return

        // ── King-side (toward h-file) ─────────────────────────────────────────
        if (castlingRights.kingSide(piece.color)) {
            val rookSq = Square(7, rank)
            val rook   = board[rookSq]
            if (rook?.type == PieceType.ROOK && rook.color == piece.color && !rook.hasMoved) {
                val f = Square(5, rank)
                val g = Square(6, rank)
                // f1/f8 and g1/g8 must be empty; king may not cross f1/f8 under attack
                if (board[f] == null && board[g] == null && !isAttackedOn(board, f, opponent)) {
                    moves += Move(from = from, to = g, flags = setOf(MoveFlag.CASTLE_KINGSIDE))
                }
            }
        }

        // ── Queen-side (toward a-file) ────────────────────────────────────────
        if (castlingRights.queenSide(piece.color)) {
            val rookSq = Square(0, rank)
            val rook   = board[rookSq]
            if (rook?.type == PieceType.ROOK && rook.color == piece.color && !rook.hasMoved) {
                val b = Square(1, rank)
                val c = Square(2, rank)
                val d = Square(3, rank)
                // b1/b8, c1/c8, d1/d8 must be empty; king may not cross d1/d8 under attack
                if (board[b] == null && board[c] == null && board[d] == null &&
                    !isAttackedOn(board, d, opponent)
                ) {
                    moves += Move(from = from, to = c, flags = setOf(MoveFlag.CASTLE_QUEENSIDE))
                }
            }
        }
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Legality filter
    //
    // Simulates a move on a scratch board and verifies the moving side's king
    // is not left in check.
    // ─────────────────────────────────────────────────────────────────────────

    private fun isLegal(move: Move): Boolean {
        val movingPiece = board[move.from] ?: return false
        val simulated   = simulateOnBoard(move)
        // After the move the king may have changed square (king move or castling)
        val kingSquare  = if (movingPiece.type == PieceType.KING) move.to
                          else simulated.kingSquare(movingPiece.color) ?: return false
        return !isAttackedOn(simulated, kingSquare, movingPiece.color.opposite())
    }

    /** Returns a [ChessBoard] reflecting [move] applied, without changing any [ChessGame] fields. */
    private fun simulateOnBoard(move: Move): ChessBoard {
        val movingPiece = board[move.from] ?: return board
        val pieces      = board.pieces.toMutableMap()

        pieces.remove(move.from)
        pieces[move.to] = when {
            move.isPromotion -> Piece(move.promotion!!, movingPiece.color, hasMoved = true)
            else             -> movingPiece.copy(hasMoved = true)
        }

        if (move.isEnPassant) {
            pieces.remove(Square(move.to.file, move.from.rank))
        }

        if (move.isCastleKingside) {
            val rank = move.from.rank
            pieces.remove(Square(7, rank))?.let { pieces[Square(5, rank)] = it.copy(hasMoved = true) }
        } else if (move.isCastleQueenside) {
            val rank = move.from.rank
            pieces.remove(Square(0, rank))?.let { pieces[Square(3, rank)] = it.copy(hasMoved = true) }
        }

        return ChessBoard(pieces)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Attack detection — reverse ray-casting from the target square
    //
    // For each piece type, we cast rays from [target] outward and look for an
    // attacker of [byColor].  This is O(constant) per call and avoids generating
    // all opponent moves.
    // ─────────────────────────────────────────────────────────────────────────

    private fun isAttackedOn(testBoard: ChessBoard, target: Square, byColor: PieceColor): Boolean {
        val pawnDir = byColor.pawnDirection

        // Pawns: attack diagonally "forward" for byColor, so from target look "backward"
        for (df in listOf(-1, 1)) {
            val sq = Square(target.file + df, target.rank - pawnDir)
            if (sq.isValid) {
                val p = testBoard[sq]
                if (p?.type == PieceType.PAWN && p.color == byColor) return true
            }
        }

        // Knights
        for ((df, dr) in KNIGHT_OFFSETS) {
            val sq = Square(target.file + df, target.rank + dr)
            if (sq.isValid) {
                val p = testBoard[sq]
                if (p?.type == PieceType.KNIGHT && p.color == byColor) return true
            }
        }

        // King (adjacent squares only — prevents infinite recursion from castling checks)
        for ((df, dr) in KING_OFFSETS) {
            val sq = Square(target.file + df, target.rank + dr)
            if (sq.isValid) {
                val p = testBoard[sq]
                if (p?.type == PieceType.KING && p.color == byColor) return true
            }
        }

        // Diagonal sliders: bishop and queen
        for ((df, dr) in DIAGONAL_DIRS) {
            var sq = Square(target.file + df, target.rank + dr)
            while (sq.isValid) {
                val p = testBoard[sq]
                if (p != null) {
                    if (p.color == byColor && (p.type == PieceType.BISHOP || p.type == PieceType.QUEEN)) return true
                    break
                }
                sq = Square(sq.file + df, sq.rank + dr)
            }
        }

        // Orthogonal sliders: rook and queen
        for ((df, dr) in ORTHOGONAL_DIRS) {
            var sq = Square(target.file + df, target.rank + dr)
            while (sq.isValid) {
                val p = testBoard[sq]
                if (p != null) {
                    if (p.color == byColor && (p.type == PieceType.ROOK || p.type == PieceType.QUEEN)) return true
                    break
                }
                sq = Square(sq.file + df, sq.rank + dr)
            }
        }

        return false
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Board mutation helpers
    // ─────────────────────────────────────────────────────────────────────────

    private fun applyToBoard(move: Move, movingPiece: Piece): ChessBoard {
        val pieces = board.pieces.toMutableMap()

        pieces.remove(move.from)
        pieces[move.to] = when {
            move.isPromotion -> Piece(move.promotion!!, movingPiece.color, hasMoved = true)
            else             -> movingPiece.copy(hasMoved = true)
        }

        if (move.isEnPassant) {
            pieces.remove(Square(move.to.file, move.from.rank))
        }

        if (move.isCastleKingside) {
            val rank = move.from.rank
            pieces.remove(Square(7, rank))?.let { pieces[Square(5, rank)] = it.copy(hasMoved = true) }
        } else if (move.isCastleQueenside) {
            val rank = move.from.rank
            pieces.remove(Square(0, rank))?.let { pieces[Square(3, rank)] = it.copy(hasMoved = true) }
        }

        return ChessBoard(pieces)
    }

    /**
     * Revokes castling rights that are no longer valid after [move].
     *
     * Rights are revoked when:
     * - The king moves (both sides lost for that color).
     * - A rook moves off its starting corner square.
     * - A rook is *captured* on its starting corner square (opponent's move).
     */
    private fun updatedCastlingRights(move: Move, movingPiece: Piece): CastlingRights {
        var rights = castlingRights

        when {
            movingPiece.type == PieceType.KING ->
                rights = rights.revokeAll(movingPiece.color)

            movingPiece.type == PieceType.ROOK ->
                rights = when (move.from) {
                    Square.A1 -> rights.copy(whiteQueenSide = false)
                    Square.H1 -> rights.copy(whiteKingSide  = false)
                    Square.A8 -> rights.copy(blackQueenSide = false)
                    Square.H8 -> rights.copy(blackKingSide  = false)
                    else      -> rights
                }
        }

        // Capturing a rook on its home square also eliminates that castling right
        rights = when (move.to) {
            Square.A1 -> rights.copy(whiteQueenSide = false)
            Square.H1 -> rights.copy(whiteKingSide  = false)
            Square.A8 -> rights.copy(blackQueenSide = false)
            Square.H8 -> rights.copy(blackKingSide  = false)
            else      -> rights
        }

        return rights
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Game-status detection
    // ─────────────────────────────────────────────────────────────────────────

    /**
     * Recomputes [status] after a move has been applied.
     * Evaluated in cheapest-first order: clock rules before legal-move generation.
     */
    private fun withUpdatedStatus(): ChessGame {
        // 50-move rule (100 half-moves = 50 full moves)
        if (halfMoveClock >= 100) return copy(status = GameStatus.DRAW_FIFTY_MOVE_RULE)

        // Insufficient mating material
        if (hasInsufficientMaterial()) return copy(status = GameStatus.DRAW_INSUFFICIENT_MATERIAL)

        // Threefold repetition: the position just reached has appeared ≥ 3 times
        val currentKey = positionHistory.lastOrNull()
        if (currentKey != null && positionHistory.count { it == currentKey } >= 3) {
            return copy(status = GameStatus.DRAW_THREEFOLD_REPETITION)
        }

        // Checkmate / stalemate: requires full legal-move generation for the active side
        val legalMoves = getAllLegalMoves()
        return when {
            legalMoves.isEmpty() && isInCheck() -> copy(status = GameStatus.CHECKMATE)
            legalMoves.isEmpty()                -> copy(status = GameStatus.STALEMATE)
            else                                -> this
        }
    }

    /**
     * Returns true when neither side has sufficient material to deliver checkmate.
     *
     * Covered cases (FIDE Article 6.9 / Appendix G):
     * - K vs K
     * - K+B vs K  or  K+N vs K
     * - K+N+N vs K  (two knights cannot force checkmate against a bare king)
     * - K+B vs K+B with bishops on the same square colour
     */
    private fun hasInsufficientMaterial(): Boolean {
        val entries  = board.pieces.entries.toList()
        val nonKings = entries.filter { it.value.type != PieceType.KING }

        return when (nonKings.size) {
            0 -> true    // K vs K

            1 -> nonKings[0].value.type.let { it == PieceType.BISHOP || it == PieceType.KNIGHT }

            2 -> {
                val a = nonKings[0]; val b = nonKings[1]

                // K+N+N vs K — same player owns both knights; cannot force checkmate
                if (a.value.type == PieceType.KNIGHT &&
                    b.value.type == PieceType.KNIGHT &&
                    a.value.color == b.value.color
                ) return true

                // K+B vs K+B — draw only when bishops share the same square colour
                a.value.type == PieceType.BISHOP &&
                    b.value.type == PieceType.BISHOP &&
                    a.value.color != b.value.color &&
                    (a.key.file + a.key.rank) % 2 == (b.key.file + b.key.rank) % 2
            }

            else -> false
        }
    }

    /**
     * Lightweight, deterministic position key for threefold-repetition tracking.
     *
     * Encodes: sorted piece layout | active color | castling rights | en-passant file.
     * Does NOT include [halfMoveClock] or [fullMoveNumber] — those do not affect whether
     * a position is "the same" under FIDE repetition rules.
     */
    private fun positionKey(): String = buildString {
        board.pieces.entries.sortedBy { it.key.index }.forEach { (sq, pc) ->
            append(sq.index)
            append(pc.color.ordinal)
            append(pc.type.ordinal)
        }
        append('|')
        append(activeColor.ordinal)
        append(if (castlingRights.whiteKingSide)  '1' else '0')
        append(if (castlingRights.whiteQueenSide) '1' else '0')
        append(if (castlingRights.blackKingSide)  '1' else '0')
        append(if (castlingRights.blackQueenSide) '1' else '0')
        append('|')
        // Only the en-passant FILE matters; both sides must be able to execute the capture
        append(enPassantTarget?.file ?: -1)
    }

    // ─────────────────────────────────────────────────────────────────────────
    // Companion object
    // ─────────────────────────────────────────────────────────────────────────

    companion object {

        private val PROMOTION_TYPES = listOf(
            PieceType.QUEEN, PieceType.ROOK, PieceType.BISHOP, PieceType.KNIGHT,
        )

        private val KNIGHT_OFFSETS = listOf(
            Pair( 2,  1), Pair( 2, -1), Pair(-2,  1), Pair(-2, -1),
            Pair( 1,  2), Pair( 1, -2), Pair(-1,  2), Pair(-1, -2),
        )

        private val KING_OFFSETS = listOf(
            Pair( 1,  0), Pair(-1,  0), Pair( 0,  1), Pair( 0, -1),
            Pair( 1,  1), Pair( 1, -1), Pair(-1,  1), Pair(-1, -1),
        )

        private val DIAGONAL_DIRS = listOf(
            Pair( 1,  1), Pair( 1, -1), Pair(-1,  1), Pair(-1, -1),
        )

        private val ORTHOGONAL_DIRS = listOf(
            Pair( 1,  0), Pair(-1,  0), Pair( 0,  1), Pair( 0, -1),
        )

        private val ALL_DIRS = DIAGONAL_DIRS + ORTHOGONAL_DIRS

        /**
         * Creates a game from the standard starting position with the initial position
         * pre-seeded into [positionHistory].
         *
         * Prefer this over `ChessGame()` so that returning to the opening position
         * after moves counts correctly toward threefold repetition.
         */
        fun newGame(): ChessGame {
            val initial = ChessGame()
            return initial.copy(positionHistory = listOf(initial.positionKey()))
        }
    }
}
