package ragini.mobile.navigation

import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.consumeWindowInsets
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.selection.selectable
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.navigation.NavGraphBuilder
import androidx.navigation.NavType
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Spacing
import ragini.mobile.ui.account.AccountScreen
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

/** Every screen a signed-in user can reach. */
@Composable
fun AppNav() {
    val controller = rememberNavController()
    val navigator = remember(controller) { Navigator(controller) }
    val entry by controller.currentBackStackEntryAsState()
    val currentTab = Tab.entries.firstOrNull { it.route == entry?.destination?.route }

    CompositionLocalProvider(LocalNavigator provides navigator) {
        Column(Modifier.fillMaxSize().background(RaginiColors.bg)) {
            NavHost(
                navController = controller,
                startDestination = Routes.HOME,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                enterTransition = { EnterTransition.None },
                exitTransition = { ExitTransition.None },
                popEnterTransition = { EnterTransition.None },
                popExitTransition = { ExitTransition.None },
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
                    PushedScreen("Record") { RecordDetailScreen(id = id) }
                }

                pushed(Routes.OWNER_USERS, "Users") { OwnerUsersScreen() }
                pushed(Routes.OWNER_AGENT_KEYS, "Agent keys") { OwnerAgentKeysScreen() }
                pushed(Routes.OWNER_AGENTS, "Agents") { OwnerAgentsScreen() }
                pushed(Routes.OWNER_AUDIT, "Audit log") { OwnerAuditScreen() }
                pushed(Routes.OWNER_BACKUPS, "Backups") { OwnerBackupsScreen() }
                pushed(Routes.OWNER_CONFIG, "Config") { OwnerConfigScreen() }
            }
            if (currentTab != null) BottomBar(currentTab, navigator::openTab)
        }
    }
}

private fun NavGraphBuilder.tab(tab: Tab, content: @Composable () -> Unit) {
    composable(tab.route) {
        // The bottom bar already takes up this much of what the keyboard covers.
        Box(
            Modifier
                .fillMaxSize()
                .consumeWindowInsets(WindowInsets.navigationBars)
                .consumeWindowInsets(PaddingValues(bottom = BAR_HEIGHT)),
        ) {
            content()
        }
    }
}

private fun NavGraphBuilder.pushed(route: String, title: String, content: @Composable () -> Unit) {
    composable(route) { PushedScreen(title, content) }
}

/** A screen on top of the tabs: a bar with its name and a way back. */
@Composable
private fun PushedScreen(title: String, content: @Composable () -> Unit) {
    val navigator = LocalNavigator.current
    Column(Modifier.fillMaxSize().background(RaginiColors.bg).statusBarsPadding()) {
        Row(
            modifier = Modifier.fillMaxWidth().height(52.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Box(
                modifier = Modifier
                    .clickable(role = Role.Button) { navigator.back() }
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

@Composable
private fun BottomBar(current: Tab, onSelect: (Tab) -> Unit) {
    Column(Modifier.fillMaxWidth().background(RaginiColors.card).navigationBarsPadding()) {
        HorizontalDivider(thickness = Dp.Hairline, color = RaginiColors.border)
        Row(Modifier.fillMaxWidth().height(BAR_HEIGHT)) {
            Tab.entries.forEach { tab ->
                val color = if (tab == current) RaginiColors.accent else RaginiColors.paperMute
                Column(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .selectable(
                            selected = tab == current,
                            role = Role.Tab,
                            onClick = { onSelect(tab) },
                        ),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.Center,
                ) {
                    Text(text = tab.glyph, color = color, fontSize = 20.sp)
                    Text(
                        text = tab.label,
                        color = color,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.SemiBold,
                        letterSpacing = 0.3.sp,
                    )
                }
            }
        }
    }
}
