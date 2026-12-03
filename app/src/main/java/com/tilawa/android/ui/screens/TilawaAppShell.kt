package com.tilawa.android.ui.screens

import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoStories
import androidx.compose.material.icons.rounded.History
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationRail
import androidx.compose.material3.NavigationRailItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import com.tilawa.android.ui.viewmodel.TilawaUiState
import com.tilawa.android.ui.viewmodel.TilawaViewModel

enum class AppDestination(val label: String, val icon: ImageVector) {
    RECITE("التلاوة", Icons.Rounded.AutoStories),
    SURAHS("السور", Icons.Rounded.MenuBook),
    HISTORY("السجل", Icons.Rounded.History),
    SETTINGS("الإعدادات", Icons.Rounded.Tune)
}

@Composable
fun TilawaAppShell(
    uiState: TilawaUiState,
    viewModel: TilawaViewModel,
    onStartRecitationRequested: () -> Unit
) {
    var currentDest by rememberSaveable { mutableStateOf(AppDestination.RECITE) }

    BoxWithConstraints(modifier = Modifier.fillMaxSize()) {
        val useNavigationRail = maxWidth >= 680.dp

        if (useNavigationRail) {
            Row(modifier = Modifier.fillMaxSize()) {
                NavigationRail(
                    containerColor = MaterialTheme.colorScheme.surface
                ) {
                    AppDestination.entries.forEach { dest ->
                        NavigationRailItem(
                            selected = currentDest == dest,
                            onClick = { currentDest = dest },
                            icon = { Icon(dest.icon, contentDescription = dest.label) },
                            label = { Text(dest.label, style = MaterialTheme.typography.labelMedium) }
                        )
                    }
                }
                Box(modifier = Modifier.weight(1f).fillMaxSize()) {
                    DestinationContent(
                        dest = currentDest,
                        uiState = uiState,
                        viewModel = viewModel,
                        onStartRecitationRequested = onStartRecitationRequested,
                        onNavigateToRecite = { currentDest = AppDestination.RECITE }
                    )
                }
            }
        } else {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                bottomBar = {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        AppDestination.entries.forEach { dest ->
                            NavigationBarItem(
                                selected = currentDest == dest,
                                onClick = { currentDest = dest },
                                icon = { Icon(dest.icon, contentDescription = dest.label) },
                                label = { Text(dest.label, style = MaterialTheme.typography.labelMedium) }
                            )
                        }
                    }
                }
            ) { innerPadding ->
                Box(
                    modifier = Modifier
                        .fillMaxSize()
                        .padding(innerPadding)
                ) {
                    DestinationContent(
                        dest = currentDest,
                        uiState = uiState,
                        viewModel = viewModel,
                        onStartRecitationRequested = onStartRecitationRequested,
                        onNavigateToRecite = { currentDest = AppDestination.RECITE }
                    )
                }
            }
        }
    }
}

@Composable
private fun DestinationContent(
    dest: AppDestination,
    uiState: TilawaUiState,
    viewModel: TilawaViewModel,
    onStartRecitationRequested: () -> Unit,
    onNavigateToRecite: () -> Unit
) {
    when (dest) {
        AppDestination.RECITE -> RecitationScreen(
            uiState = uiState,
            viewModel = viewModel,
            onStartRecitationRequested = onStartRecitationRequested
        )

        AppDestination.SURAHS -> SurahsScreen(
            surahs = uiState.surahs,
            currentSurah = uiState.currentSurah,
            onSelectForReading = { surah ->
                viewModel.selectSurah(surah)
                onNavigateToRecite()
            },
            onSelectForMemorization = { passage ->
                viewModel.setMemorizationPassage(passage)
                onNavigateToRecite()
            }
        )

        AppDestination.HISTORY -> HistoryScreen(
            history = uiState.history,
            onClearHistory = viewModel::clearHistory
        )

        AppDestination.SETTINGS -> SettingsScreen(
            uiState = uiState,
            viewModel = viewModel
        )
    }
}
