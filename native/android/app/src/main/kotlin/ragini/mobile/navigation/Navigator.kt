package ragini.mobile.navigation

import androidx.compose.runtime.staticCompositionLocalOf
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController

object Routes {
    const val HOME = "home"
    const val RECORDS = "records"
    const val REPORTS = "reports"
    const val ACCOUNT = "account"

    /** Open it with [Navigator.openRecord]. */
    const val RECORD = "record/{id}"

    const val OWNER_USERS = "owner/users"
    const val OWNER_AGENT_KEYS = "owner/agent-keys"
    const val OWNER_AGENTS = "owner/agents"
    const val OWNER_AUDIT = "owner/audit"
    const val OWNER_BACKUPS = "owner/backups"
    const val OWNER_CONFIG = "owner/config"
}

/** The bottom bar, in order. */
enum class Tab(val route: String, val label: String, val glyph: String) {
    HOME(Routes.HOME, "Home", "◐"),
    RECORDS(Routes.RECORDS, "Records", "≣"),
    REPORTS(Routes.REPORTS, "Reports", "▤"),
    ACCOUNT(Routes.ACCOUNT, "Account", "◯"),
}

/** Moves between screens. Get it with `LocalNavigator.current`. */
class Navigator(private val controller: NavHostController) {
    /** Switches tabs. Each tab keeps its place while another one is open. */
    fun openTab(tab: Tab) {
        controller.navigate(tab.route) {
            popUpTo(controller.graph.findStartDestination().id) { saveState = true }
            launchSingleTop = true
            restoreState = true
        }
    }

    fun openRecord(id: Int) = open("record/$id")

    /** Opens one of [Routes] on top of the current screen. */
    fun open(route: String) {
        controller.navigate(route) { launchSingleTop = true }
    }

    fun back() {
        controller.popBackStack()
    }

    /**
     * Goes back from [screen], unless that is already happening: it can still
     * be tapped while it slides away.
     */
    fun leave(screen: NavBackStackEntry) {
        if (controller.currentBackStackEntry?.id == screen.id) controller.popBackStack()
    }
}

val LocalNavigator = staticCompositionLocalOf<Navigator> { error("No Navigator provided") }
