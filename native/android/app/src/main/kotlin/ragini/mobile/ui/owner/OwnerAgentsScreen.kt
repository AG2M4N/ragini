package ragini.mobile.ui.owner

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlin.math.roundToLong
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch
import ragini.core.AgentFailureItem
import ragini.core.AgentFailureType
import ragini.core.AgentHealth
import ragini.core.relativeTime
import ragini.core.userMessage
import ragini.mobile.components.AnimatedRows
import ragini.mobile.components.Badge
import ragini.mobile.components.Card
import ragini.mobile.components.ConfirmModal
import ragini.mobile.components.DangerButton
import ragini.mobile.components.Reveal
import ragini.mobile.components.Screen
import ragini.mobile.components.Tone
import ragini.mobile.components.WhilePresent
import ragini.mobile.components.entrance
import ragini.mobile.components.rememberHaptics
import ragini.mobile.currentApi
import ragini.mobile.theme.RaginiColors
import ragini.mobile.theme.RaginiText
import ragini.mobile.theme.Spacing
import ragini.mobile.ui.common.rememberLoad
import ragini.mobile.ui.common.rememberNow

/** Identifies a stuck item across reloads. */
private data class StuckKey(
    val agentId: String,
    val type: AgentFailureType,
    /** The queue item's id, or the file's name. */
    val itemId: String,
)

private class StuckItem(
    val key: StuckKey,
    val primary: String,
    val secondary: String?,
    val attempts: Int? = null,
    val ageSeconds: Double? = null,
)

/** One agent's three lists as one. What the server could not identify is left out. */
private fun stuckItems(agent: AgentHealth): List<StuckItem> {
    fun files(items: List<AgentFailureItem>, type: AgentFailureType) = items.mapNotNull { item ->
        val name = item.name ?: return@mapNotNull null
        StuckItem(
            key = StuckKey(agent.agentId, type, name),
            primary = name,
            secondary = item.reason?.ifEmpty { null } ?: "Could not be read",
            ageSeconds = item.ageSeconds,
        )
    }
    val queue = agent.queueFailed.mapNotNull { item ->
        val id = item.id ?: return@mapNotNull null
        StuckItem(
            key = StuckKey(agent.agentId, AgentFailureType.QUEUE, id.toString()),
            primary = item.label?.ifEmpty { null } ?: item.endpoint?.ifEmpty { null }
                ?: "Stuck sync",
            secondary = item.lastError,
            attempts = item.attempts,
        )
    }
    return queue +
        files(agent.bookingFailed, AgentFailureType.BOOKING_FAILED) +
        files(agent.reportFailed, AgentFailureType.REPORT_FAILED)
}

private fun age(seconds: Double): String = when {
    seconds < 90 -> "${seconds.toLong()}s"
    seconds < 5_400 -> "${(seconds / 60).roundToLong()}m"
    seconds < 172_800 -> "${(seconds / 3_600).roundToLong()}h"
    else -> "${(seconds / 86_400).roundToLong()}d"
}

@Composable
fun OwnerAgentsScreen() = OwnerOnly { AgentsContent() }

@Composable
private fun AgentsContent() {
    val api = currentApi()
    val scope = rememberCoroutineScope()
    val haptics = rememberHaptics()
    val now = rememberNow()
    val agents = rememberLoad("agents-health", refreshEveryMs = 15_000) { api.agentHealth.list() }
    var confirming by remember { mutableStateOf<StuckItem?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    // Asked to be deleted. They stay listed as "Deleting…" until the agent PC
    // has picked the request up and stops reporting them.
    var deleting by remember { mutableStateOf(emptySet<StuckKey>()) }

    // Forget finished deletions, so that the same file failing again shows anew.
    val latest = agents.value
    LaunchedEffect(latest) {
        if (latest != null) {
            deleting = deleting intersect latest.flatMap(::stuckItems).map { it.key }.toSet()
        }
    }

    // Not an ActionState: several items may be deleted at the same time.
    fun delete(key: StuckKey) {
        deleting = deleting + key
        scope.launch {
            try {
                api.agentHealth.cancel(key.agentId, key.type, key.itemId)
                haptics.success()
                agents.refresh()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                deleting = deleting - key
                error = e.userMessage()
                haptics.failure()
            }
        }
    }

    Screen(
        crumb = agents.crumb { "${it.size} agents" },
        refreshing = agents.refreshing,
        onRefresh = agents::refresh,
    ) {
        Text(
            text = "Items stuck on each reception PC — uploads still retrying to the server, " +
                "or files the agent couldn't read. Delete one to stop it retrying.",
            style = RaginiText.dim,
            modifier = Modifier.entrance(1),
        )
        LoadedList(agents) { list ->
            AnimatedRows(list, keyOf = { it.agentId }, spacing = Spacing.md) { _, agent ->
                AgentCard(agent, now, deleting, onDelete = { confirming = it })
            }
        }
    }

    WhilePresent(confirming) { item, visible ->
        ConfirmModal(
            visible = visible,
            title = "Delete this stuck item?",
            message = "${item.primary}\n\nThe agent will stop retrying it.",
            confirmText = "Delete",
            onConfirm = { delete(item.key) },
            onClose = { confirming = null },
            danger = true,
        )
    }
    NoticeModal(title = "Delete failed", message = error, onClose = { error = null })
}

@Composable
private fun AgentCard(
    agent: AgentHealth,
    now: Long,
    deleting: Set<StuckKey>,
    onDelete: (StuckItem) -> Unit,
) {
    val (pending, stuck) = stuckItems(agent).partition { it.key in deleting }
    Card {
        Row(
            horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                text = agent.agentId,
                style = RaginiText.h2.copy(fontSize = 16.sp),
                modifier = Modifier.weight(1f),
            )
            OnlineBadge(isOnline(agent.lastSeenAt, now))
        }
        agent.description?.takeIf { it.isNotEmpty() }?.let {
            Meta(it, Modifier.padding(top = 2.dp))
        }

        Reveal(stuck.isEmpty() && pending.isEmpty()) {
            Text(
                text = "✓ All clear — everything is syncing",
                color = RaginiColors.good,
                fontSize = 13.sp,
                modifier = Modifier.padding(top = Spacing.sm),
            )
        }
        AnimatedRows(stuck, keyOf = { it.key }) { _, item ->
            Column { StuckRow(item, onDelete = { onDelete(item) }) }
        }
        AnimatedRows(pending, keyOf = { it.key }) { _, item -> Column { DeletingRow(item) } }

        if (!agent.reportedAt.isNullOrEmpty()) {
            Meta(
                text = "reported ${relativeTime(agent.reportedAt, now)}",
                modifier = Modifier.padding(top = Spacing.sm),
                fontSize = 11.sp,
            )
        }
    }
}

@Composable
private fun StuckRow(item: StuckItem, onDelete: () -> Unit) {
    val retrying = item.key.type == AgentFailureType.QUEUE
    ItemDivider()
    Row(horizontalArrangement = Arrangement.spacedBy(Spacing.sm)) {
        Column(Modifier.weight(1f)) {
            Row(
                horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Badge(
                    text = if (retrying) "Retrying" else "Unreadable",
                    tone = if (retrying) Tone.WARN else Tone.BAD,
                )
                Primary(item.primary, Modifier.weight(1f))
            }
            if (!item.secondary.isNullOrEmpty()) {
                Text(
                    text = item.secondary,
                    color = RaginiColors.paperMute,
                    fontSize = 12.sp,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.padding(top = 3.dp),
                )
            }
            item.attempts?.let {
                Meta("retried $it×", Modifier.padding(top = 2.dp), fontSize = 11.sp)
            }
            item.ageSeconds?.let {
                Meta("waiting ${age(it)}", Modifier.padding(top = 2.dp), fontSize = 11.sp)
            }
        }
        DangerButton(text = "Delete", onClick = onDelete)
    }
}

@Composable
private fun DeletingRow(item: StuckItem) {
    ItemDivider()
    Row(
        modifier = Modifier.fillMaxWidth().alpha(0.5f),
        horizontalArrangement = Arrangement.spacedBy(Spacing.sm),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Primary(item.primary, Modifier.weight(1f))
        Meta("Deleting…", fontSize = 11.sp)
    }
}

@Composable
private fun ItemDivider() {
    HorizontalDivider(
        modifier = Modifier.padding(vertical = Spacing.sm),
        thickness = 1.dp,
        color = RaginiColors.border2,
    )
}

@Composable
private fun Primary(text: String, modifier: Modifier = Modifier) {
    Text(
        text = text,
        color = RaginiColors.paper,
        fontSize = 13.sp,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
        modifier = modifier,
    )
}
