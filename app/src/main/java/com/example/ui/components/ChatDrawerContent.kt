package com.example.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.PushPin
import androidx.compose.material.icons.outlined.AutoStories
import androidx.compose.material.icons.outlined.ChatBubbleOutline
import androidx.compose.material.icons.outlined.DeleteOutline
import androidx.compose.material.icons.outlined.GraphicEq
import androidx.compose.material.icons.outlined.Hub
import androidx.compose.material.icons.outlined.Memory
import androidx.compose.material.icons.outlined.PushPin
import androidx.compose.material.icons.outlined.Search
import androidx.compose.material.icons.outlined.Shield
import androidx.compose.material3.Button
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.NavigationDrawerItem
import androidx.compose.material3.NavigationDrawerItemDefaults
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.data.local.ConversationEntity
import java.util.Calendar

enum class WorkspaceSection {
    CHAT,
    LIVE_VOICE,
    KNOWLEDGE_VAULT,
    AGENT_WORKSPACE,
    MODEL_HUB
}

@Composable
fun ChatDrawerContent(
    currentSection: WorkspaceSection,
    conversations: List<ConversationEntity>,
    activeConversationId: String?,
    searchQuery: String,
    activeModelLabel: String,
    isEngineReady: Boolean,
    onSearchChange: (String) -> Unit,
    onNewChat: () -> Unit,
    onSelectConversation: (String) -> Unit,
    onTogglePin: (ConversationEntity) -> Unit,
    onDeleteConversation: (String) -> Unit,
    onNavigateSection: (WorkspaceSection) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier
            .fillMaxHeight()
            .background(MaterialTheme.colorScheme.surface)
            .statusBarsPadding()
            .navigationBarsPadding()
            .padding(horizontal = 14.dp, vertical = 12.dp)
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.SpaceBetween,
            modifier = Modifier.fillMaxWidth()
        ) {
            Column {
                Text(
                    text = "LocalMind",
                    style = MaterialTheme.typography.titleLarge,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text = "LiteRT • Gemma 4 Edge",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.secondary
                )
            }
            Surface(
                shape = RoundedCornerShape(50),
                color = if (isEngineReady) {
                    MaterialTheme.colorScheme.secondaryContainer
                } else {
                    MaterialTheme.colorScheme.surfaceContainerHigh
                }
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 5.dp),
                    verticalAlignment = Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(5.dp)
                ) {
                    Icon(
                        imageVector = Icons.Outlined.Shield,
                        contentDescription = null,
                        tint = if (isEngineReady) {
                            MaterialTheme.colorScheme.secondary
                        } else {
                            MaterialTheme.colorScheme.onSurfaceVariant
                        },
                        modifier = Modifier.size(13.dp)
                    )
                    Text(
                        text = if (isEngineReady) "Offline Ready" else "Setup",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }

        Spacer(modifier = Modifier.height(14.dp))

        Button(
            onClick = onNewChat,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .height(48.dp)
                .testTag("drawer_new_chat_button")
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text("New Chat")
        }

        Spacer(modifier = Modifier.height(12.dp))

        DrawerNavItem(
            icon = Icons.Outlined.ChatBubbleOutline,
            label = "Chat Studio",
            selected = currentSection == WorkspaceSection.CHAT,
            tag = "nav_chat",
            onClick = { onNavigateSection(WorkspaceSection.CHAT) }
        )
        DrawerNavItem(
            icon = Icons.Outlined.GraphicEq,
            label = "Live Voice (Gemini Live)",
            selected = currentSection == WorkspaceSection.LIVE_VOICE,
            tag = "nav_live_voice",
            onClick = { onNavigateSection(WorkspaceSection.LIVE_VOICE) }
        )
        DrawerNavItem(
            icon = Icons.Outlined.AutoStories,
            label = "Knowledge Vault (Train)",
            selected = currentSection == WorkspaceSection.KNOWLEDGE_VAULT,
            tag = "nav_knowledge",
            onClick = { onNavigateSection(WorkspaceSection.KNOWLEDGE_VAULT) }
        )
        DrawerNavItem(
            icon = Icons.Outlined.Hub,
            label = "Local Agent & Tasks",
            selected = currentSection == WorkspaceSection.AGENT_WORKSPACE,
            tag = "nav_agents",
            onClick = { onNavigateSection(WorkspaceSection.AGENT_WORKSPACE) }
        )
        DrawerNavItem(
            icon = Icons.Outlined.Memory,
            label = "Model & Privacy Hub",
            selected = currentSection == WorkspaceSection.MODEL_HUB,
            tag = "nav_models",
            onClick = { onNavigateSection(WorkspaceSection.MODEL_HUB) }
        )

        Spacer(modifier = Modifier.height(10.dp))
        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(modifier = Modifier.height(10.dp))

        OutlinedTextField(
            value = searchQuery,
            onValueChange = onSearchChange,
            placeholder = { Text("Search chats…", style = MaterialTheme.typography.bodyMedium) },
            leadingIcon = {
                Icon(Icons.Outlined.Search, contentDescription = null, modifier = Modifier.size(18.dp))
            },
            singleLine = true,
            shape = RoundedCornerShape(14.dp),
            modifier = Modifier
                .fillMaxWidth()
                .testTag("drawer_search_input")
        )

        Spacer(modifier = Modifier.height(10.dp))

        val pinned = conversations.filter { it.isPinned }
        val todayStart = startOfDayMillis(0)
        val yesterdayStart = startOfDayMillis(-1)
        val unpinned = conversations.filterNot { it.isPinned }
        val today = unpinned.filter { it.updatedAt >= todayStart }
        val yesterday = unpinned.filter { it.updatedAt in yesterdayStart until todayStart }
        val earlier = unpinned.filter { it.updatedAt < yesterdayStart }

        LazyColumn(
            modifier = Modifier.weight(1f),
            verticalArrangement = Arrangement.spacedBy(4.dp)
        ) {
            if (conversations.isEmpty()) {
                item {
                    Text(
                        text = "Your private conversation history stored in Room will appear here.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        modifier = Modifier.padding(12.dp)
                    )
                }
            }
            if (pinned.isNotEmpty()) {
                item { GroupHeader("Pinned") }
                items(pinned, key = { it.id }) { conv ->
                    ConversationRow(
                        conversation = conv,
                        selected = conv.id == activeConversationId && currentSection == WorkspaceSection.CHAT,
                        onSelect = { onSelectConversation(conv.id) },
                        onPin = { onTogglePin(conv) },
                        onDelete = { onDeleteConversation(conv.id) }
                    )
                }
            }
            if (today.isNotEmpty()) {
                item { GroupHeader("Today") }
                items(today, key = { it.id }) { conv ->
                    ConversationRow(
                        conversation = conv,
                        selected = conv.id == activeConversationId && currentSection == WorkspaceSection.CHAT,
                        onSelect = { onSelectConversation(conv.id) },
                        onPin = { onTogglePin(conv) },
                        onDelete = { onDeleteConversation(conv.id) }
                    )
                }
            }
            if (yesterday.isNotEmpty()) {
                item { GroupHeader("Yesterday") }
                items(yesterday, key = { it.id }) { conv ->
                    ConversationRow(
                        conversation = conv,
                        selected = conv.id == activeConversationId && currentSection == WorkspaceSection.CHAT,
                        onSelect = { onSelectConversation(conv.id) },
                        onPin = { onTogglePin(conv) },
                        onDelete = { onDeleteConversation(conv.id) }
                    )
                }
            }
            if (earlier.isNotEmpty()) {
                item { GroupHeader("Earlier") }
                items(earlier, key = { it.id }) { conv ->
                    ConversationRow(
                        conversation = conv,
                        selected = conv.id == activeConversationId && currentSection == WorkspaceSection.CHAT,
                        onSelect = { onSelectConversation(conv.id) },
                        onPin = { onTogglePin(conv) },
                        onDelete = { onDeleteConversation(conv.id) }
                    )
                }
            }
        }

        HorizontalDivider(color = MaterialTheme.colorScheme.outlineVariant)
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = "Active: $activeModelLabel",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

@Composable
private fun DrawerNavItem(
    icon: ImageVector,
    label: String,
    selected: Boolean,
    tag: String,
    onClick: () -> Unit
) {
    NavigationDrawerItem(
        icon = { Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp)) },
        label = { Text(label, style = MaterialTheme.typography.labelLarge) },
        selected = selected,
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        colors = NavigationDrawerItemDefaults.colors(
            selectedContainerColor = MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.65f)
        ),
        modifier = Modifier
            .height(46.dp)
            .testTag(tag)
    )
}

@Composable
private fun GroupHeader(title: String) {
    Text(
        text = title,
        style = MaterialTheme.typography.labelSmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(horizontal = 8.dp, vertical = 6.dp)
    )
}

@Composable
private fun ConversationRow(
    conversation: ConversationEntity,
    selected: Boolean,
    onSelect: () -> Unit,
    onPin: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .background(
                if (selected) MaterialTheme.colorScheme.surfaceContainerHigh
                else MaterialTheme.colorScheme.surface
            )
            .clickable(onClick = onSelect)
            .padding(start = 10.dp, end = 4.dp, top = 4.dp, bottom = 4.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text = conversation.title,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onPin, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = if (conversation.isPinned) Icons.Filled.PushPin else Icons.Outlined.PushPin,
                contentDescription = "Pin chat",
                tint = if (conversation.isPinned) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
        }
        IconButton(onClick = onDelete, modifier = Modifier.size(36.dp)) {
            Icon(
                imageVector = Icons.Outlined.DeleteOutline,
                contentDescription = "Delete chat",
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(16.dp)
            )
        }
    }
}

private fun startOfDayMillis(offsetDays: Int): Long {
    val cal = Calendar.getInstance()
    cal.add(Calendar.DAY_OF_YEAR, offsetDays)
    cal.set(Calendar.HOUR_OF_DAY, 0)
    cal.set(Calendar.MINUTE, 0)
    cal.set(Calendar.SECOND, 0)
    cal.set(Calendar.MILLISECOND, 0)
    return cal.timeInMillis
}
