package com.riverbank.money.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Snackbar
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import com.riverbank.money.AppViewModel
import com.riverbank.money.ui.theme.RiverbankTheme

sealed interface Overlay {
    data object None : Overlay
    data class Quick(val kind: QuickKind) : Overlay
    data object Allocate : Overlay
    data object Reconcile : Overlay
    data object Transfer : Overlay
    data object Pending : Overlay
    data class Debt(val id: Long?) : Overlay
    data class PoolDetail(val poolId: Long) : Overlay
    data object Log : Overlay
    data object Settings : Overlay
}

private enum class Tab(val label: String) { OVERVIEW("总览"), FUNDS("资金"), DEBTS("债务") }

@Composable
fun Root(vm: AppViewModel) {
    RiverbankTheme {
        val state by vm.state.collectAsState()
        var tab by rememberSaveable { mutableStateOf(Tab.OVERVIEW) }
        var overlay by remember { mutableStateOf<Overlay>(Overlay.None) }
        val keyboard = LocalSoftwareKeyboardController.current
        val host = remember { SnackbarHostState() }

        LaunchedEffect(state.toast) {
            state.toast?.let {
                host.showSnackbar(it)
                vm.consumeToast()
            }
        }

        Box(Modifier.fillMaxSize()) {
            Scaffold(
                containerColor = MaterialTheme.colorScheme.background,
                snackbarHost = {
                    SnackbarHost(host) { data ->
                        Snackbar(
                            snackbarData = data,
                            shape = MaterialTheme.shapes.small,
                            containerColor = MaterialTheme.colorScheme.onBackground,
                            contentColor = MaterialTheme.colorScheme.background,
                        )
                    }
                },
                bottomBar = {
                    NavigationBar(containerColor = MaterialTheme.colorScheme.surface) {
                        Tab.entries.forEach { item ->
                            NavigationBarItem(
                                selected = tab == item,
                                onClick = { tab = item },
                                icon = {
                                    Text(
                                        item.label,
                                        style = MaterialTheme.typography.labelSmall,
                                        color = if (tab == item) {
                                            MaterialTheme.colorScheme.onBackground
                                        } else {
                                            MaterialTheme.colorScheme.outline
                                        },
                                    )
                                },
                                alwaysShowLabel = false,
                                colors = NavigationBarItemDefaults.colors(
                                    selectedIconColor = MaterialTheme.colorScheme.onBackground,
                                    indicatorColor = MaterialTheme.colorScheme.background,
                                ),
                            )
                        }
                    }
                },
                floatingActionButton = {
                    if (overlay is Overlay.None) {
                        val fabSource = remember { MutableInteractionSource() }
                        val fabPressed by fabSource.collectIsPressedAsState()
                        val fabScale by animateFloatAsState(
                            if (fabPressed) 0.95f else 1f,
                            spring(dampingRatio = 0.72f, stiffness = 1_600f),
                            label = "fabPress",
                        )
                        FloatingActionButton(
                            onClick = { overlay = Overlay.Quick(QuickKind.EXPENSE) },
                            containerColor = MaterialTheme.colorScheme.primary,
                            contentColor = MaterialTheme.colorScheme.onPrimary,
                            shape = MaterialTheme.shapes.small,
                            interactionSource = fabSource,
                            modifier = Modifier.graphicsLayer {
                                scaleX = fabScale
                                scaleY = fabScale
                            },
                        ) { Icon(Icons.Default.Add, contentDescription = "记一笔") }
                    }
                },
            ) { padding ->
                Box(Modifier.fillMaxSize().padding(padding)) {
                    when (tab) {
                        Tab.OVERVIEW -> OverviewScreen(vm, onOpen = { overlay = it })
                        Tab.FUNDS -> FundsScreen(vm, onOpen = { overlay = it })
                        Tab.DEBTS -> DebtsScreen(vm, onOpen = { overlay = it })
                    }
                }
            }

            if (overlay !is Overlay.None) {
                val dismiss: () -> Unit = {
                    overlay = Overlay.None
                    keyboard?.hide()
                }
                BackHandler { dismiss() }
                Surface(
                    color = MaterialTheme.colorScheme.background,
                    modifier = Modifier.fillMaxSize(),
                ) {
                    when (val current = overlay) {
                        is Overlay.Quick -> QuickAddScreen(vm, current.kind, dismiss)
                        Overlay.Allocate -> AllocateScreen(vm, dismiss)
                        Overlay.Reconcile -> ReconcileScreen(vm, dismiss)
                        Overlay.Transfer -> TransferScreen(vm, dismiss)
                        Overlay.Pending -> PendingScreen(vm, dismiss)
                        is Overlay.Debt -> DebtEditorScreen(vm, current.id, dismiss)
                        is Overlay.PoolDetail -> PoolDetailScreen(vm, current.poolId, dismiss)
                        Overlay.Log -> LogScreen(vm, dismiss)
                        Overlay.Settings -> SettingsScreen(vm, dismiss)
                        Overlay.None -> Unit
                    }
                }
            }
        }
    }
}
