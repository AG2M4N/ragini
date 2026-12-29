package ragini.mobile.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Text
import androidx.compose.material3.pulltorefresh.PullToRefreshBox
import androidx.compose.material3.pulltorefresh.PullToRefreshDefaults
import androidx.compose.material3.pulltorefresh.rememberPullToRefreshState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import ragini.mobile.LocalAppState
import ragini.mobile.theme.Motion
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Spacing

/**
 * A scrolling screen with an optional header and pull-to-refresh. The children
 * are spaced and padded like the rest of the app.
 *
 * For a long list use [ScreenFrame] with a LazyColumn, and [ScreenHeader] as
 * its first item.
 *
 * @param onRefresh enables pull-to-refresh.
 * @param onMenu shows the three-line menu button.
 */
@Composable
fun Screen(
    title: String? = null,
    crumb: String? = null,
    subtitle: String? = null,
    refreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    rightAccessory: (@Composable () -> Unit)? = null,
    onMenu: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    ScreenFrame(refreshing = refreshing, onRefresh = onRefresh) {
        Column(
            Modifier
                .fillMaxSize()
                .verticalScroll(rememberScrollState())
                .padding(bottom = Spacing.xxl),
        ) {
            if (title != null || crumb != null) {
                ScreenHeader(
                    title = title,
                    crumb = crumb,
                    subtitle = subtitle,
                    rightAccessory = rightAccessory,
                    onMenu = onMenu,
                    modifier = Modifier.entrance(0),
                )
            }
            Column(
                modifier = Modifier.fillMaxWidth().padding(horizontal = Spacing.lg),
                verticalArrangement = Arrangement.spacedBy(Spacing.md),
                content = content,
            )
        }
    }
}

/**
 * Keyboard insets, the coming in of its sections (see [entrance]) and
 * pull-to-refresh. [content] has to scroll for the pull gesture to work. The
 * background is up to what holds the screen: from tab to tab they overlap.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ScreenFrame(
    refreshing: Boolean = false,
    onRefresh: (() -> Unit)? = null,
    content: @Composable () -> Unit,
) {
    val modifier = Modifier.fillMaxSize().imePadding()
    WithEntrance {
        if (onRefresh == null) {
            Box(modifier) { content() }
            return@WithEntrance
        }
        // Without a connection, pulling down tries that again. The spinner has
        // nothing to wait for then, but Material only puts it away after it has
        // been told to spin.
        val connection = LocalAppState.current.connection
        var retrying by remember { mutableStateOf(false) }
        LaunchedEffect(retrying) {
            if (retrying) {
                delay(Motion.ACKNOWLEDGE_MS)
                retrying = false
            }
        }
        val spinning = refreshing || retrying
        val state = rememberPullToRefreshState()
        PullToRefreshBox(
            isRefreshing = spinning,
            onRefresh = {
                if (connection.isReady) {
                    onRefresh()
                } else {
                    connection.retry()
                    retrying = true
                }
            },
            modifier = modifier,
            state = state,
            indicator = {
                PullToRefreshDefaults.Indicator(
                    state = state,
                    isRefreshing = spinning,
                    modifier = Modifier.align(Alignment.TopCenter),
                    containerColor = RaginiColors.ink3,
                    color = RaginiColors.accent,
                )
            },
        ) {
            content()
        }
    }
}

@Composable
fun ScreenHeader(
    title: String?,
    modifier: Modifier = Modifier,
    crumb: String? = null,
    subtitle: String? = null,
    rightAccessory: (@Composable () -> Unit)? = null,
    onMenu: (() -> Unit)? = null,
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(
                start = Spacing.lg,
                end = Spacing.lg,
                top = Spacing.lg,
                bottom = Spacing.md,
            ),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.Bottom,
    ) {
        Column(Modifier.weight(1f)) {
            if (crumb != null) {
                Text(
                    text = crumb.uppercase(),
                    style = RaginiText.mute.copy(letterSpacing = 1.2.sp),
                    modifier = Modifier.padding(bottom = 4.dp),
                )
            }
            if (title != null) Text(text = title, style = RaginiText.h1)
            if (subtitle != null) {
                Text(
                    text = subtitle,
                    color = RaginiColors.paperDim,
                    fontSize = 13.sp,
                    modifier = Modifier.padding(top = 2.dp),
                )
            }
        }
        if (rightAccessory != null) rightAccessory()
        if (onMenu != null) MenuButton(onMenu)
    }
}

@Composable
private fun MenuButton(onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Column(
        modifier = Modifier
            .size(36.dp)
            .pressable(onClick, shape, role = Role.Button)
            .background(RaginiColors.cardAlt)
            .border(Dp.Hairline, RaginiColors.border2, shape)
            .semantics { contentDescription = "Menu" },
        verticalArrangement = Arrangement.spacedBy(4.dp, Alignment.CenterVertically),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        repeat(3) {
            Box(
                Modifier
                    .width(16.dp)
                    .height(1.5.dp)
                    .background(RaginiColors.paper2, RoundedCornerShape(1.dp)),
            )
        }
    }
}
