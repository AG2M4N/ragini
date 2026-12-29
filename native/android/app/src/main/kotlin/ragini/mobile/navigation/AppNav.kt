package ragini.mobile.navigation

import androidx.compose.animation.AnimatedContentTransitionScope
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.Animatable
import androidx.compose.foundation.LocalIndication
import androidx.compose.foundation.background
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import ragini.mobile.components.pressEffect
import ragini.mobile.components.pressable
import ragini.mobile.components.rememberHaptics
import ragini.mobile.components.rememberLast
import ragini.mobile.theme.Motion
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Spacing
import ragini.mobile.ui.account.AccountScreen
import ragini.mobile.ui.connection.ConnectionBar
import ragini.mobile.ui.dashboard.DashboardScreen
import ragini.mobile.ui.owner.OwnerAgentKeysScreen
import ragini.mobile.ui.owner.OwnerAgentsScreen
import ragini.mobile.ui.owner.OwnerAuditScreen
import ragini.mobile.ui.owner.OwnerBackupsScreen
import ragini.mobile.ui.owner.OwnerConfigScreen
import ragini.mobile.ui.owner.OwnerUsersScreen
import ragini.mobile.ui.records.RecordDetailScreen
import ragini.mobile.ui.records.RecordsScreen
import ragini.mobile.ui.reports.ReportsScreen

private val BAR_HEIGHT = 60.dp

/** How much smaller the icon of a tab starts when the tab is chosen. */
private const val ICON_FROM = 0.75f

/** Every screen a signed-in user can reach. */
@Composable
fun AppNav() {
    val controller = rememberNavController()
    val navigator = remember(controller) { Navigator(controller) }
    val entry by controller.currentBackStackEntryAsState()
    val currentTab = tabAt(entry)

    CompositionLocalProvider(LocalNavigator provides navigator) {
        // The status bar's space is taken here, for every screen, because the
        // connection bar comes in between.
        Column(Modifier.fillMaxSize().background(RaginiColors.bg).statusBarsPadding()) {
            ConnectionBar()
            Box(Modifier.weight(1f).fillMaxWidth()) {
                NavHost(
                    navController = controller,
                    startDestination = Routes.HOME,
                    modifier = Modifier.fillMaxSize(),
                    // From tab to tab they fade through; any other screen lies on top
                    // and slides in from the right, and back out again.
                    enterTransition = { if (betweenTabs()) Motion.tabIn else Motion.pushIn },
                    exitTransition = { if (betweenTabs()) Motion.tabOut else Motion.pushOut },
                    popEnterTransition = { if (betweenTabs()) Motion.tabIn else Motion.popIn },
                    popExitTransition = { if (betweenTabs()) Motion.tabOut else Motion.popOut },
                ) {
                    tab(Tab.HOME) { DashboardScreen() }
                    tab(Tab.RECORDS) { RecordsScreen() }
                    tab(Tab.REPORTS) { ReportsScreen() }
                    tab(Tab.ACCOUNT) { AccountScreen() }

                    composable(
                        route = Routes.RECORD,
                        arguments = listOf(navArgument("id") { type = NavType.IntType }),
                    ) { recordEntry ->
                        val id = recordEntry.arguments?.getInt("id") ?: return@composable
                        PushedScreen("Record", recordEntry) { RecordDetailScreen(id = id) }
                    }

                    pushed(Routes.OWNER_USERS, "Users") { OwnerUsersScreen() }
                    pushed(Routes.OWNER_AGENT_KEYS, "Agent keys") { OwnerAgentKeysScreen() }
                    pushed(Routes.OWNER_AGENTS, "Agents") { OwnerAgentsScreen() }
                    pushed(Routes.OWNER_AUDIT, "Audit log") { OwnerAuditScreen() }
                    pushed(Routes.OWNER_BACKUPS, "Backups") { OwnerBackupsScreen() }
                    pushed(Routes.OWNER_CONFIG, "Config") { OwnerConfigScreen() }
                }
                // There is no entry yet in the first moment, and then nothing to slide.
                TabBar(currentTab, visible = entry == null || currentTab != null, navigator::openTab)
            }
        }
    }
}

private fun tabAt(entry: NavBackStackEntry?): Tab? =
    Tab.entries.firstOrNull { it.route == entry?.destination?.route }

private fun AnimatedContentTransitionScope<NavBackStackEntry>.betweenTabs(): Boolean =
    tabAt(initialState) != null && tabAt(targetState) != null

private fun NavGraphBuilder.tab(tab: Tab, content: @Composable () -> Unit) {
    composable(tab.route) {
        // No background of its own: it would cover the tab before it while the
        // content here has yet to fade in, and the screen would turn black.
        Box(
            Modifier
                .fillMaxSize()
                // The space of the bottom bar, which also covers this much of what
                // the keyboard does.
                .navigationBarsPadding()
                .padding(bottom = BAR_HEIGHT)
                .consumeWindowInsets(PaddingValues(bottom = BAR_HEIGHT)),
        ) {
            content()
        }
    }
}

private fun NavGraphBuilder.pushed(route: String, title: String, content: @Composable () -> Unit) {
    composable(route) { entry -> PushedScreen(title, entry, content) }
}

/** A screen on top of the tabs: a bar with its name and a way back. */
@Composable
private fun PushedScreen(title: String, entry: NavBackStackEntry, content: @Composable () -> Unit) {
    val navigator = LocalNavigator.current
    Column(Modifier.fillMaxSize().background(RaginiColors.bg)) {
        Row(
            modifier = Modifier.fillMaxWidth().height(52.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .pressable(onClick = { navigator.leave(entry) }, role = Role.Button)
                    .semantics { contentDescription = "Back" }
                    .fillMaxHeight()
                    .padding(horizontal = Spacing.lg),
                contentAlignment = Alignment.Center,
            ) {
                Text(text = "←", color = RaginiColors.accent, fontSize = 22.sp)
            }
            Text(
                text = title,
                style = RaginiText.h2,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
            )
        }
        // Insets used here are not applied again by the Screen inside.
        Box(Modifier.weight(1f).fillMaxWidth().navigationBarsPadding()) { content() }
    }
}

/**
 * Lies over the screens rather than below them, so that nothing has to be laid
 * out again while it slides away.
 */
@Composable
private fun BoxScope.TabBar(current: Tab?, visible: Boolean, onSelect: (Tab) -> Unit) {
    val shown = rememberLast(current)
    AnimatedVisibility(
        visible = visible,
        modifier = Modifier.align(Alignment.BottomCenter),
        enter = Motion.barIn,
        exit = Motion.barOut,
        label = "tabs",
    ) {
        if (shown != null) BottomBar(shown, onSelect)
    }
}

@Composable
private fun BottomBar(current: Tab, onSelect: (Tab) -> Unit) {
    Column(Modifier.fillMaxWidth().background(RaginiColors.card).navigationBarsPadding()) {
        HorizontalDivider(thickness = Dp.Hairline, color = RaginiColors.border)
        Row(Modifier.fillMaxWidth().height(BAR_HEIGHT)) {
            Tab.entries.forEach { tab ->
                BottomBarTab(
                    tab = tab,
                    selected = tab == current,
                    onSelect = { onSelect(tab) },
                    modifier = Modifier.weight(1f).fillMaxHeight(),
                )
            }
        }
    }
}

@Composable
private fun BottomBarTab(
    tab: Tab,
    selected: Boolean,
    onSelect: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val source = remember { MutableInteractionSource() }
    val haptics = rememberHaptics()
    val color by animateColorAsState(
        targetValue = if (selected) RaginiColors.accent else RaginiColors.paperMute,
        animationSpec = Motion.standard(),
        label = "tab",
    )
    // Bounces when the tab is chosen, but not when the bar appears.
    val bounce = remember { Animatable(1f) }
    val bounced = remember { BooleanArray(1) { selected } }
    LaunchedEffect(selected) {
        if (selected && !bounced[0]) {
            bounce.snapTo(ICON_FROM)
            bounce.animateTo(1f, Motion.bouncy)
        }
        bounced[0] = selected
    }
    Column(
        modifier = modifier
            .pressEffect(source)
            .selectable(
                selected = selected,
                interactionSource = source,
                indication = LocalIndication.current,
                role = Role.Tab,
                onClick = {
                    if (!selected) haptics.select()
                    onSelect()
                },
            ),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        Text(
            text = tab.glyph,
            color = color,
            fontSize = 20.sp,
            modifier = Modifier.graphicsLayer {
                scaleX = bounce.value
                scaleY = bounce.value
            },
        )
        Text(
            text = tab.label,
            color = color,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            letterSpacing = 0.3.sp,
        )
    }
}
