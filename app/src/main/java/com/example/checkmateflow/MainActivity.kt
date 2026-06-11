package com.example.checkmateflow

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.rememberNavController
import com.example.checkmateflow.data.SettingsRepository
import com.example.checkmateflow.game.ChessGameViewModel
import com.example.checkmateflow.game.GameScreen
import com.example.checkmateflow.ui.SettingsScreen
import com.example.checkmateflow.ui.theme.CheckmateFlowTheme

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val repository = SettingsRepository(applicationContext)
        enableEdgeToEdge()
        setContent {
            CheckmateFlowTheme {
                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    CheckmateFlowApp(repository)
                }
            }
        }
    }
}

private object Routes {
    const val GAME     = "game"
    const val SETTINGS = "settings"
}

@Composable
fun CheckmateFlowApp(repository: SettingsRepository) {
    val navController = rememberNavController()

    // Single ViewModel instance shared across game and settings screens
    val viewModel: ChessGameViewModel = viewModel(
        factory = ChessGameViewModel.provideFactory(repository)
    )

    NavHost(
        navController    = navController,
        startDestination = Routes.GAME
    ) {
        composable(Routes.GAME) {
            GameScreen(
                viewModel       = viewModel,
                onSettingsClick = { navController.navigate(Routes.SETTINGS) }
            )
        }
        composable(Routes.SETTINGS) {
            SettingsScreen(
                viewModel = viewModel,
                onBack    = { navController.popBackStack() }
            )
        }
    }
}
