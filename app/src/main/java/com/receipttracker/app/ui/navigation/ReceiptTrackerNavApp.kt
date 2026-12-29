package com.receipttracker.app.ui.navigation

import android.net.Uri
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ReceiptLong
import androidx.compose.material.icons.filled.BarChart
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationBar
import androidx.compose.material3.NavigationBarItem
import androidx.compose.material3.NavigationBarItemDefaults
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.unit.dp
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.receipttracker.app.AppContainer
import com.receipttracker.app.data.model.GroceryCategory
import com.receipttracker.app.data.model.InsightPeriod
import com.receipttracker.app.ui.components.appBackdrop
import com.receipttracker.app.ui.screens.detail.ReceiptDetailScreen
import com.receipttracker.app.ui.screens.detail.ReceiptDetailViewModel
import com.receipttracker.app.ui.screens.insights.InsightsNavigation
import com.receipttracker.app.ui.screens.insights.InsightsScreen
import com.receipttracker.app.ui.screens.insights.InsightsViewModel
import com.receipttracker.app.ui.screens.insights.ItemsScreen
import com.receipttracker.app.ui.screens.insights.ItemsViewModel
import com.receipttracker.app.ui.screens.insights.ProductScreen
import com.receipttracker.app.ui.screens.insights.ProductViewModel
import com.receipttracker.app.ui.screens.receipts.ReceiptsScreen
import com.receipttracker.app.ui.screens.receipts.ReceiptsViewModel
import com.receipttracker.app.ui.screens.review.ReviewReceiptScreen
import com.receipttracker.app.ui.screens.review.ReviewReceiptViewModel
import com.receipttracker.app.ui.screens.settings.SettingsScreen
import com.receipttracker.app.ui.screens.settings.SettingsViewModel
import com.receipttracker.app.ui.theme.appColors

private sealed class TopLevelTab(
    val route: String,
    val label: String,
    val icon: ImageVector
) {
    data object Receipts : TopLevelTab("receipts", "Receipts", Icons.AutoMirrored.Filled.ReceiptLong)
    data object Insights : TopLevelTab("insights", "Insights", Icons.Default.BarChart)
    data object Settings : TopLevelTab("settings", "Settings", Icons.Default.Settings)

    companion object {
        val entries = listOf(Receipts, Insights, Settings)
    }
}

private object Routes {
    const val REVIEW = "review/{receiptId}?pages={pages}"
    const val DETAIL = "detail/{receiptId}"
    const val ITEMS = "items/{period}/{currency}?category={category}"
    const val PRODUCT = "product?key={key}&edit={edit}"

    /** Settings opened from a half-finished receipt: Back returns to that receipt. */
    const val SETUP = "setup"
    private const val PAGE_SEPARATOR = "|"

    /** Scan paths travel in the route, so a review survives the app being killed in the background. */
    fun review(receiptId: Long, scanPaths: List<String> = emptyList()): String =
        "review/$receiptId?pages=${Uri.encode(scanPaths.joinToString(PAGE_SEPARATOR))}"

    fun scanPaths(argument: String?): List<String> =
        argument.orEmpty().split(PAGE_SEPARATOR).filter { it.isNotBlank() }

    fun detail(receiptId: Long): String = "detail/$receiptId"

    fun items(category: GroceryCategory?, period: InsightPeriod, currency: String): String =
        "items/${period.name}/${Uri.encode(currency)}?category=${category?.name.orEmpty()}"

    fun product(key: String, edit: Boolean = false): String = "product?key=${Uri.encode(key)}&edit=$edit"
}

@Composable
fun ReceiptTrackerNavApp(container: AppContainer) {
    val navController = rememberNavController()
    val backStackEntry by navController.currentBackStackEntryAsState()
    val currentRoute = backStackEntry?.destination?.route
    val showBottomBar = currentRoute in TopLevelTab.entries.map { it.route }

    Scaffold(
        modifier = Modifier.appBackdrop(),
        containerColor = Color.Transparent,
        // Each screen handles its own insets; applying them here as well leaves a dead strip.
        contentWindowInsets = WindowInsets(0),
        bottomBar = {
            if (showBottomBar) {
                NavigationBar(
                    modifier = Modifier.clip(RoundedCornerShape(topStart = 26.dp, topEnd = 26.dp)),
                    containerColor = MaterialTheme.appColors.card,
                    tonalElevation = 0.dp
                ) {
                    TopLevelTab.entries.forEach { tab ->
                        val selected = currentRoute == tab.route
                        NavigationBarItem(
                            selected = selected,
                            onClick = {
                                navController.navigate(tab.route) {
                                    popUpTo(navController.graph.findStartDestination().id) {
                                        saveState = true
                                    }
                                    launchSingleTop = true
                                    restoreState = true
                                }
                            },
                            icon = { Icon(tab.icon, contentDescription = null) },
                            label = { Text(tab.label) },
                            colors = NavigationBarItemDefaults.colors(
                                selectedIconColor = MaterialTheme.colorScheme.onPrimary,
                                selectedTextColor = MaterialTheme.colorScheme.primary,
                                indicatorColor = MaterialTheme.colorScheme.primary
                            )
                        )
                    }
                }
            }
        }
    ) { innerPadding ->
        Box(modifier = Modifier.padding(innerPadding).consumeWindowInsets(innerPadding)) {
            NavHost(
                navController = navController,
                startDestination = TopLevelTab.Receipts.route,
                enterTransition = { fadeIn(tween(180)) },
                exitTransition = { fadeOut(tween(120)) }
            ) {
                composable(TopLevelTab.Receipts.route) {
                    val vm: ReceiptsViewModel = viewModel(
                        factory = ReceiptsViewModel.Factory(
                            repository = container.receiptRepository,
                            settingsStore = container.settingsStore
                        )
                    )
                    ReceiptsScreen(
                        viewModel = vm,
                        onReceiptClick = { id -> navController.navigate(Routes.detail(id)) },
                        onNewScanReady = { paths -> navController.navigate(Routes.review(-1L, paths)) },
                        onManualEntryClick = { navController.navigate(Routes.review(-1L)) },
                        onOpenSettingsClick = {
                            navController.navigate(TopLevelTab.Settings.route) {
                                popUpTo(navController.graph.findStartDestination().id) {
                                    saveState = true
                                }
                                launchSingleTop = true
                                restoreState = true
                            }
                        }
                    )
                }

                composable(TopLevelTab.Insights.route) {
                    val vm: InsightsViewModel = viewModel(
                        factory = InsightsViewModel.Factory(
                            repository = container.receiptRepository,
                            settingsStore = container.settingsStore
                        )
                    )
                    InsightsScreen(
                        viewModel = vm,
                        navigation = InsightsNavigation(
                            openItems = { category, period, currency ->
                                navController.navigate(Routes.items(category, period, currency))
                            },
                            openProduct = { key -> navController.navigate(Routes.product(key)) },
                            addPackSize = { key -> navController.navigate(Routes.product(key, edit = true)) },
                            openReceipt = { id -> navController.navigate(Routes.detail(id)) }
                        )
                    )
                }

                composable(
                    route = Routes.ITEMS,
                    arguments = listOf(navArgument("category") { defaultValue = "" })
                ) { entry ->
                    val category = entry.arguments?.getString("category").orEmpty()
                    val period = entry.arguments?.getString("period")
                    val vm: ItemsViewModel = viewModel(
                        factory = ItemsViewModel.Factory(
                            category = GroceryCategory.entries.firstOrNull { it.name == category },
                            period = InsightPeriod.entries.firstOrNull { it.name == period } ?: InsightPeriod.ALL_TIME,
                            currency = entry.arguments?.getString("currency").orEmpty(),
                            repository = container.receiptRepository
                        )
                    )
                    ItemsScreen(
                        viewModel = vm,
                        onBack = { navController.popBackStack() },
                        onProductClick = { key -> navController.navigate(Routes.product(key)) }
                    )
                }

                composable(
                    route = Routes.PRODUCT,
                    arguments = listOf(
                        navArgument("key") { defaultValue = "" },
                        navArgument("edit") { defaultValue = false }
                    )
                ) { entry ->
                    val vm: ProductViewModel = viewModel(
                        factory = ProductViewModel.Factory(
                            productKey = entry.arguments?.getString("key").orEmpty(),
                            repository = container.receiptRepository
                        )
                    )
                    ProductScreen(
                        viewModel = vm,
                        startEditing = entry.arguments?.getBoolean("edit") == true,
                        onBack = { navController.popBackStack() },
                        onReceiptClick = { id -> navController.navigate(Routes.detail(id)) }
                    )
                }

                composable(TopLevelTab.Settings.route) {
                    SettingsScreen(viewModel = settingsViewModel(container))
                }

                composable(Routes.SETUP) {
                    SettingsScreen(
                        viewModel = settingsViewModel(container),
                        onBack = { navController.popBackStack() }
                    )
                }

                composable(
                    route = Routes.REVIEW,
                    arguments = listOf(
                        navArgument("receiptId") { type = NavType.LongType },
                        navArgument("pages") {
                            type = NavType.StringType
                            defaultValue = ""
                        }
                    )
                ) { entry ->
                    val receiptId = entry.arguments?.getLong("receiptId") ?: -1L
                    val scanPaths = Routes.scanPaths(entry.arguments?.getString("pages"))
                    val vm: ReviewReceiptViewModel = viewModel(
                        factory = ReviewReceiptViewModel.Factory(
                            receiptId = receiptId,
                            initialScanPaths = scanPaths,
                            repository = container.receiptRepository,
                            settingsStore = container.settingsStore
                        )
                    )
                    ReviewReceiptScreen(
                        viewModel = vm,
                        onBack = { navController.popBackStack() },
                        onSaved = { savedId ->
                            navController.navigate(Routes.detail(savedId)) {
                                popUpTo(TopLevelTab.Receipts.route)
                            }
                        },
                        onOpenSettings = { navController.navigate(Routes.SETUP) }
                    )
                }

                composable(
                    route = Routes.DETAIL,
                    arguments = listOf(navArgument("receiptId") { type = NavType.LongType })
                ) { entry ->
                    val receiptId = entry.arguments?.getLong("receiptId") ?: -1L
                    val vm: ReceiptDetailViewModel = viewModel(
                        factory = ReceiptDetailViewModel.Factory(
                            receiptId = receiptId,
                            repository = container.receiptRepository
                        )
                    )
                    ReceiptDetailScreen(
                        viewModel = vm,
                        onBack = { navController.popBackStack() },
                        onEditClick = { id -> navController.navigate(Routes.review(id)) }
                    )
                }
            }
        }
    }
}

@Composable
private fun settingsViewModel(container: AppContainer): SettingsViewModel = viewModel(
    factory = SettingsViewModel.Factory(
        settingsStore = container.settingsStore,
        extractor = container.geminiExtractor,
        localExtractor = container.localLlmExtractor,
        localModelManager = container.localModelManager,
        repository = container.receiptRepository,
        receiptBackup = container.receiptBackup,
        applicationScope = container.applicationScope
    )
)
