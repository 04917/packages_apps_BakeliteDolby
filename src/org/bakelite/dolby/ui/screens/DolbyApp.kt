/*
 * Copyright (C) 2026 BakeliteDolby
 * SPDX-License-Identifier: Apache-2.0
 */

package org.bakelite.dolby.ui.screens

import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Equalizer
import androidx.compose.material.icons.outlined.SurroundSound
import androidx.compose.material.icons.outlined.Tune
import androidx.compose.material.icons.rounded.Equalizer
import androidx.compose.material.icons.rounded.SurroundSound
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.LargeTopAppBar
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarDuration
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.SnackbarResult
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.res.stringResource
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import kotlinx.coroutines.flow.merge
import org.bakelite.dolby.R
import org.bakelite.dolby.domain.models.DolbyUiEvent
import org.bakelite.dolby.ui.theme.DolbyType
import org.bakelite.dolby.ui.viewmodel.DolbyViewModel
import org.bakelite.dolby.ui.viewmodel.EqualizerViewModel

private enum class DolbyDestination(
    val route: String,
    val labelRes: Int,
    val selectedIcon: ImageVector,
    val unselectedIcon: ImageVector,
) {
    ATMOS(
        route = "atmos",
        labelRes = R.string.nav_atmos,
        selectedIcon = Icons.Rounded.SurroundSound,
        unselectedIcon = Icons.Outlined.SurroundSound,
    ),
    EQUALIZER(
        route = "equalizer",
        labelRes = R.string.nav_equalizer,
        selectedIcon = Icons.Rounded.Equalizer,
        unselectedIcon = Icons.Outlined.Equalizer,
    ),
    TUNING(
        route = "tuning",
        labelRes = R.string.nav_tuning,
        selectedIcon = Icons.Rounded.Tune,
        unselectedIcon = Icons.Outlined.Tune,
    ),
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DolbyApp(
    dolbyViewModel: DolbyViewModel,
    equalizerViewModel: EqualizerViewModel,
) {
    val navController = rememberNavController()
    val snackbarHostState = remember { SnackbarHostState() }
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route ?: DolbyDestination.ATMOS.route

    val dolbyState by dolbyViewModel.uiState.collectAsStateWithLifecycle()
    val eqState by equalizerViewModel.uiState.collectAsStateWithLifecycle()

    LaunchedEffect(Unit) {
        merge(dolbyViewModel.uiEvent, equalizerViewModel.uiEvent).collect { event ->
            when (event) {
                is DolbyUiEvent.ShowMessage -> {
                    val result = snackbarHostState.showSnackbar(
                        message = event.message,
                        actionLabel = event.actionLabel,
                        duration = if (event.actionLabel != null) {
                            SnackbarDuration.Long
                        } else {
                            SnackbarDuration.Short
                        },
                    )
                    if (result == SnackbarResult.ActionPerformed) {
                        event.onAction?.invoke()
                    }
                }
            }
        }
    }

    val scrollBehavior = TopAppBarDefaults.exitUntilCollapsedScrollBehavior()

    fun navigateTo(route: String) {
        navController.navigate(route) {
            popUpTo(navController.graph.findStartDestination().id) {
                saveState = true
            }
            launchSingleTop = true
            restoreState = true
        }
    }

    Scaffold(
        modifier = Modifier
            .fillMaxSize()
            .nestedScroll(scrollBehavior.nestedScrollConnection),
        containerColor = MaterialTheme.colorScheme.surface,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            when (currentRoute) {
                DolbyDestination.ATMOS.route -> LargeTopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.dolby_title),
                            style = DolbyType.HeadlineMediumEmphasized,
                        )
                    },
                    scrollBehavior = scrollBehavior,
                    colors = TopAppBarDefaults.largeTopAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                )

                DolbyDestination.EQUALIZER.route -> TopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.nav_equalizer),
                            style = DolbyType.TitleLargeEmphasized,
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                )

                else -> TopAppBar(
                    title = {
                        Text(
                            text = stringResource(R.string.nav_tuning),
                            style = DolbyType.TitleLargeEmphasized,
                        )
                    },
                    colors = TopAppBarDefaults.topAppBarColors(
                        containerColor = MaterialTheme.colorScheme.surface,
                        scrolledContainerColor = MaterialTheme.colorScheme.surfaceContainer,
                    ),
                )
            }
        },
        bottomBar = {
            NavigationBar(
                containerColor = MaterialTheme.colorScheme.surfaceContainer,
            ) {
                DolbyDestination.entries.forEach { destination ->
                    val selected = currentRoute == destination.route
                    val label = stringResource(destination.labelRes)
                    NavigationBarItem(
                        selected = selected,
                        onClick = { navigateTo(destination.route) },
                        icon = {
                            Icon(
                                imageVector = if (selected) {
                                    destination.selectedIcon
                                } else {
                                    destination.unselectedIcon
                                },
                                contentDescription = null,
                            )
                        },
                        label = {
                            Text(
                                text = label,
                                style = if (selected) {
                                    DolbyType.LabelLargeEmphasized
                                } else {
                                    MaterialTheme.typography.labelMedium
                                },
                            )
                        },
                    )
                }
            }
        },
    ) { innerPadding ->
        NavHost(
            navController = navController,
            startDestination = DolbyDestination.ATMOS.route,
            enterTransition = { fadeIn(animationSpec = tween(150)) },
            exitTransition = { fadeOut(animationSpec = tween(120)) },
        ) {
            composable(DolbyDestination.ATMOS.route) {
                AtmosHomeScreen(
                    uiState = dolbyState,
                    contentPadding = innerPadding,
                    onRetryEngine = dolbyViewModel::retryEngine,
                    onToggleDolby = dolbyViewModel::setDolbyEnabled,
                    onSelectProfile = dolbyViewModel::setProfile,
                    onOpenEqualizer = { navigateTo(DolbyDestination.EQUALIZER.route) },
                    onSelectIeq = dolbyViewModel::setIeqPreset,
                    onToggleVolumeLeveler = dolbyViewModel::setVolumeLeveler,
                    onToggleDialogueEnhancer = dolbyViewModel::setDialogueEnhancer,
                    onDialogueAmountChange = dolbyViewModel::setDialogueAmount,
                    onToggleSpeakerVirtualizer = dolbyViewModel::setSpeakerVirtualizer,
                    onToggleHeadphoneVirtualizer = dolbyViewModel::setHeadphoneVirtualizer,
                    onStereoWideningChange = dolbyViewModel::setStereoWidening,
                )
            }

            composable(DolbyDestination.EQUALIZER.route) {
                EqualizerScreen(
                    uiState = eqState,
                    contentPadding = innerPadding,
                    onSelectBandMode = equalizerViewModel::setBandMode,
                    onBandGainChange = equalizerViewModel::updateBandGain,
                    onSelectPreset = equalizerViewModel::selectPreset,
                    onSavePreset = equalizerViewModel::saveCustomPreset,
                    onDeletePreset = equalizerViewModel::deleteCustomPreset,
                    onFlatten = equalizerViewModel::flatten,
                )
            }

            composable(DolbyDestination.TUNING.route) {
                TuningScreen(
                    uiState = dolbyState,
                    contentPadding = innerPadding,
                    onBassLevelChange = dolbyViewModel::setBassLevel,
                    onBassCurveChange = dolbyViewModel::setBassCurve,
                    onMidLevelChange = dolbyViewModel::setMidLevel,
                    onTrebleLevelChange = dolbyViewModel::setTrebleLevel,
                    onToggleDeviceMemory = dolbyViewModel::setDeviceStateMemory,
                    onResetCurrentProfile = dolbyViewModel::resetCurrentProfile,
                    onResetAllProfiles = dolbyViewModel::resetAllProfiles,
                )
            }
        }
    }
}
