package com.example.checkmateflow.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Check
import androidx.compose.material3.*
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.checkmateflow.domain.model.BoardTheme
import com.example.checkmateflow.domain.model.PieceColor
import com.example.checkmateflow.game.ChessGameViewModel
import com.example.checkmateflow.ui.theme.BoardDark
import com.example.checkmateflow.ui.theme.BoardLight

// ─────────────────────────────────────────────────────────────────────────────
// SettingsScreen
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Settings screen reachable from the game's overflow menu.
 *
 * Changes take effect immediately — each tap calls [ChessGameViewModel.updateSettings]
 * which persists to DataStore and re-emits on [userSettingsFlow], so the board
 * on the back-stack updates without any extra wiring.
 *
 * Three sections:
 * - **Play as** — segmented button choosing board orientation (White / Black).
 * - **Board Theme** — visual mini-board swatches for Modern and Classic Wood.
 * - **Appearance** — coordinate label toggle.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun SettingsScreen(
    viewModel: ChessGameViewModel,
    onBack:    () -> Unit,
) {
    val uiState  by viewModel.uiState.collectAsState()
    val settings = uiState.userSettings

    Scaffold(
        topBar = {
            CenterAlignedTopAppBar(
                title = {
                    Text(
                        text       = "Settings",
                        style      = MaterialTheme.typography.titleLarge,
                        fontWeight = FontWeight.Bold,
                    )
                },
                navigationIcon = {
                    IconButton(onClick = onBack) {
                        Icon(
                            imageVector        = Icons.AutoMirrored.Filled.ArrowBack,
                            contentDescription = "Back",
                        )
                    }
                },
                colors = TopAppBarDefaults.centerAlignedTopAppBarColors(
                    containerColor    = MaterialTheme.colorScheme.surface,
                    titleContentColor = MaterialTheme.colorScheme.onSurface,
                ),
            )
        },
    ) { innerPadding ->
        Column(
            modifier = Modifier
                .padding(innerPadding)
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 16.dp, vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(16.dp),
        ) {

            // ── Play as ───────────────────────────────────────────────────────
            SettingsCard(title = "Play as") {
                // M3 SingleChoiceSegmentedButtonRow is the idiomatic component for
                // a small set of mutually exclusive choices in settings screens.
                SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                    SideButton(
                        index      = 0,
                        count      = 2,
                        pieceGlyph = "♔",
                        label      = "White",
                        selected   = settings.playerColor == PieceColor.WHITE,
                        onClick    = {
                            viewModel.updateSettings(settings.copy(playerColor = PieceColor.WHITE))
                        },
                    )
                    SideButton(
                        index      = 1,
                        count      = 2,
                        pieceGlyph = "♚",
                        label      = "Black",
                        selected   = settings.playerColor == PieceColor.BLACK,
                        onClick    = {
                            viewModel.updateSettings(settings.copy(playerColor = PieceColor.BLACK))
                        },
                    )
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    text  = "Changes board orientation. Your current game continues.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                )
            }

            // ── Board Theme ───────────────────────────────────────────────────
            SettingsCard(title = "Board Theme") {
                Row(
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                    modifier              = Modifier.fillMaxWidth(),
                ) {
                    ThemePreviewTile(
                        label      = "Modern",
                        darkColor  = BoardDark,
                        lightColor = BoardLight,
                        isSelected = settings.boardTheme == BoardTheme.MODERN,
                        onClick    = {
                            viewModel.updateSettings(settings.copy(boardTheme = BoardTheme.MODERN))
                        },
                        modifier   = Modifier.weight(1f),
                    )
                    ThemePreviewTile(
                        label      = "Classic Wood",
                        darkColor  = Color(0xFF8D6E63),
                        lightColor = Color(0xFFD7CCC8),
                        isSelected = settings.boardTheme == BoardTheme.WOOD,
                        onClick    = {
                            viewModel.updateSettings(settings.copy(boardTheme = BoardTheme.WOOD))
                        },
                        modifier   = Modifier.weight(1f),
                    )
                }
            }

            // ── Appearance ────────────────────────────────────────────────────
            SettingsCard(title = "Appearance") {
                CoordinatesToggle(
                    checked   = settings.showCoordinates,
                    onToggle  = { viewModel.updateSettings(settings.copy(showCoordinates = it)) },
                )
            }

            // Bottom breathing room above the navigation bar
            Spacer(Modifier.height(8.dp))
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// SettingsCard
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Elevated card that groups a labelled settings section.
 *
 * The title is rendered in `labelMedium` uppercase with `primary` color — the
 * same pattern used by Android's built-in Settings app for section headers.
 */
@Composable
private fun SettingsCard(
    title:   String,
    content: @Composable ColumnScope.() -> Unit,
) {
    ElevatedCard(
        modifier  = Modifier.fillMaxWidth(),
        elevation = CardDefaults.elevatedCardElevation(defaultElevation = 2.dp),
    ) {
        Column(
            modifier            = Modifier.padding(horizontal = 16.dp, vertical = 16.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Text(
                text          = title.uppercase(),
                style         = MaterialTheme.typography.labelMedium,
                fontWeight    = FontWeight.ExtraBold,
                color         = MaterialTheme.colorScheme.primary,
                letterSpacing = 0.8.sp,
            )
            content()
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// SideButton  (helper inside SingleChoiceSegmentedButtonRow)
// ─────────────────────────────────────────────────────────────────────────────

/**
 * One segment of the "Play as" selector.
 *
 * When selected, [SegmentedButtonDefaults.Icon] swaps the piece glyph for the
 * standard M3 checkmark, giving a clear visual confirmation without extra chrome.
 * When unselected the piece glyph remains visible as a mnemonic.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun SingleChoiceSegmentedButtonRowScope.SideButton(
    index:      Int,
    count:      Int,
    pieceGlyph: String,
    label:      String,
    selected:   Boolean,
    onClick:    () -> Unit,
) {
    SegmentedButton(
        shape    = SegmentedButtonDefaults.itemShape(index = index, count = count),
        selected = selected,
        onClick  = onClick,
        // Default icon: M3 checkmark (✓) when selected, nothing when not.
        // Piece glyph lives in the label so it is always visible and guides
        // the user's choice even before they tap.
        icon = { SegmentedButtonDefaults.Icon(active = selected) },
    ) {
        Row(
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp),
        ) {
            Text(pieceGlyph, fontSize = 14.sp)
            Text(label)
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// ThemePreviewTile
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Selectable card that previews a board color scheme.
 *
 * The swatch renders a 4 × 4 mini-board with the exact same [darkColor] /
 * [lightColor] values used in [ChessSquare], so what the player sees here is
 * a faithful preview of what they'll get in-game.
 *
 * Selected state:  2 dp `primary`-colored border + checkmark + bold label.
 * Unselected state: 1 dp `outlineVariant` border + normal label.
 */
@Composable
private fun ThemePreviewTile(
    label:      String,
    darkColor:  Color,
    lightColor: Color,
    isSelected: Boolean,
    onClick:    () -> Unit,
    modifier:   Modifier = Modifier,
) {
    val borderColor = if (isSelected)
        MaterialTheme.colorScheme.primary
    else
        MaterialTheme.colorScheme.outlineVariant

    val borderWidth = if (isSelected) 2.dp else 1.dp

    Column(
        modifier = modifier
            .clip(RoundedCornerShape(12.dp))
            .border(borderWidth, borderColor, RoundedCornerShape(12.dp))
            .clickable(onClick = onClick)
            .padding(12.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        // Mini-board swatch — 4 × 4 grid of alternating colored squares
        Box(
            modifier = Modifier
                .fillMaxWidth()
                .aspectRatio(1f)
                .clip(RoundedCornerShape(6.dp)),
        ) {
            Column(modifier = Modifier.fillMaxSize()) {
                repeat(4) { row ->
                    Row(modifier = Modifier.weight(1f)) {
                        repeat(4) { col ->
                            Box(
                                modifier = Modifier
                                    .weight(1f)
                                    .fillMaxHeight()
                                    .background(
                                        if ((row + col) % 2 == 1) darkColor else lightColor
                                    ),
                            )
                        }
                    }
                }
            }
        }

        // Label row — checkmark appears only when selected
        Row(
            verticalAlignment     = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
            if (isSelected) {
                Icon(
                    imageVector        = Icons.Default.Check,
                    contentDescription = null,
                    modifier           = Modifier.size(14.dp),
                    tint               = MaterialTheme.colorScheme.primary,
                )
            }
            Text(
                text       = label,
                style      = MaterialTheme.typography.labelLarge,
                fontWeight = if (isSelected) FontWeight.Bold else FontWeight.Normal,
                color      = if (isSelected)
                    MaterialTheme.colorScheme.primary
                else
                    MaterialTheme.colorScheme.onSurface,
            )
        }
    }
}

// ─────────────────────────────────────────────────────────────────────────────
// CoordinatesToggle
// ─────────────────────────────────────────────────────────────────────────────

/**
 * Toggle row for the "Show Coordinates" preference.
 *
 * The entire row is clickable so the tap target is not limited to the small
 * Switch thumb — standard M3 settings UX pattern.
 */
@Composable
private fun CoordinatesToggle(
    checked:  Boolean,
    onToggle: (Boolean) -> Unit,
) {
    Row(
        modifier              = Modifier
            .fillMaxWidth()
            .clickable { onToggle(!checked) },
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment     = Alignment.CenterVertically,
    ) {
        Column(modifier = Modifier.weight(1f)) {
            Text(
                text  = "Show Coordinates",
                style = MaterialTheme.typography.bodyLarge,
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text  = "Rank numbers (1–8) and file letters (a–h)",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            )
        }
        Spacer(Modifier.width(16.dp))
        Switch(
            checked         = checked,
            onCheckedChange = onToggle,
        )
    }
}
