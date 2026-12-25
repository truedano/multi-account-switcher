package com.yang.multiaccountswitcher.ui.screens

import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.detectDragGesturesAfterLongPress
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.KeyboardArrowDown
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.FloatingActionButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SwipeToDismissBox
import androidx.compose.material3.SwipeToDismissBoxValue
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.rememberSwipeToDismissBoxState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.zIndex
import com.yang.multiaccountswitcher.BuildConfig
import com.yang.multiaccountswitcher.R
import com.yang.multiaccountswitcher.data.Account
import com.yang.multiaccountswitcher.data.AppSettings
import com.yang.multiaccountswitcher.domain.AccountGrouping
import com.yang.multiaccountswitcher.domain.AccountGroupingMode
import com.yang.multiaccountswitcher.ui.UiText
import com.yang.multiaccountswitcher.ui.theme.AppTheme
import com.yang.multiaccountswitcher.ui.theme.WarmGreen
import com.yang.multiaccountswitcher.ui.theme.accountBadgeColor
import com.yang.multiaccountswitcher.ui.theme.compactUrlLabel

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun AccountListScreen(
    settings: AppSettings,
    warmAccountIds: Set<String> = emptySet(),
    onOpenAccount: (String) -> Unit,
    onOpenSettings: () -> Unit,
    onOpenDownloads: () -> Unit = {},
    activeDownloadCount: Int = 0,
    onReorderAccounts: (List<String>) -> Unit = {},
    onEditAccount: (
        accountId: String,
        newName: String,
        startUrlOverride: String?,
        group: String?,
        note: String?,
    ) -> UiText?,
    onAddAccount: (
        name: String?,
        startUrlOverride: String?,
        group: String?,
        note: String?,
    ) -> UiText? = { _, _, _, _ -> null },
    onClearAccountData: (accountId: String) -> Unit = {},
    onDeleteAccount: (accountId: String) -> Unit = {},
    modifier: Modifier = Modifier,
) {
    var editingAccount by remember { mutableStateOf<Account?>(null) }
    var clearingAccount by remember { mutableStateOf<Account?>(null) }
    var deletingAccount by remember { mutableStateOf<Account?>(null) }
    var showAddDialog by remember { mutableStateOf(false) }
    var selectedGroup by remember { mutableStateOf<String?>(null) }
    var searchExpanded by remember { mutableStateOf(false) }
    var searchQuery by remember { mutableStateOf("") }
    var groupingMode by remember { mutableStateOf(AccountGroupingMode.NONE) }
    var collapsedSections by remember(groupingMode) { mutableStateOf(emptySet<String>()) }
    val searchFocusRequester = remember { FocusRequester() }

    LaunchedEffect(searchExpanded) {
        if (searchExpanded) {
            searchFocusRequester.requestFocus()
        }
    }

    val availableGroups = remember(settings.accounts) {
        settings.accounts.mapNotNull { it.group?.trim()?.takeIf { g -> g.isNotEmpty() } }
            .distinct()
            .sorted()
    }
    val effectiveSelectedGroup = selectedGroup?.takeIf { it in availableGroups }
    val normalizedQuery = searchQuery.trim()
    val filteredAccounts = remember(settings.accounts, effectiveSelectedGroup, normalizedQuery) {
        settings.accounts.filter { account ->
            val groupMatch = effectiveSelectedGroup == null || account.group?.trim() == effectiveSelectedGroup
            val queryMatch = normalizedQuery.isEmpty() ||
                account.displayName.contains(normalizedQuery, ignoreCase = true) ||
                account.group.orEmpty().contains(normalizedQuery, ignoreCase = true) ||
                account.startUrl.orEmpty().contains(normalizedQuery, ignoreCase = true) ||
                account.lastUrl.orEmpty().contains(normalizedQuery, ignoreCase = true) ||
                account.note.orEmpty().contains(normalizedQuery, ignoreCase = true)
            groupMatch && queryMatch
        }
    }
    val sections = remember(filteredAccounts, settings.globalStartUrl, groupingMode) {
        AccountGrouping.buildSections(filteredAccounts, settings.globalStartUrl, groupingMode)
    }

    val listState = rememberLazyListState()
    val haptics = LocalHapticFeedback.current

    var draggingId by remember { mutableStateOf<String?>(null) }
    var dragInitialItemOffset by remember { mutableFloatStateOf(0f) }
    var dragTotalDeltaY by remember { mutableFloatStateOf(0f) }
    var workingList by remember { mutableStateOf(filteredAccounts) }

    LaunchedEffect(filteredAccounts, draggingId) {
        if (draggingId == null) {
            workingList = filteredAccounts
        }
    }

    val latestAllAccounts by rememberUpdatedState(settings.accounts)
    val latestFilteredAccounts by rememberUpdatedState(filteredAccounts)
    val latestSelectedGroup by rememberUpdatedState(effectiveSelectedGroup)
    val latestOnReorder by rememberUpdatedState(onReorderAccounts)

    fun commitReorder() {
        val currentWorking = workingList
        val selected = latestSelectedGroup
        val finalIds = if (selected == null) {
            currentWorking.map { it.id }
        } else {
            val queue = ArrayDeque(currentWorking.map { it.id })
            val visibleSet = queue.toSet()
            latestAllAccounts.map { account ->
                if (account.id in visibleSet) queue.removeFirst() else account.id
            }
        }
        latestOnReorder(finalIds)
    }

    fun trySwapDraggedItem(accountId: String) {
        val visibleItems = listState.layoutInfo.visibleItemsInfo
        val draggedInfo = visibleItems.firstOrNull { it.key == accountId } ?: return
        val draggedCenter = dragInitialItemOffset + dragTotalDeltaY + draggedInfo.size / 2f

        val targetInfo = visibleItems.firstOrNull { other ->
            other.key != accountId &&
                other.key is String &&
                workingList.any { it.id == other.key } &&
                draggedCenter in other.offset.toFloat()..(other.offset + other.size).toFloat()
        } ?: return

        val fromIndex = workingList.indexOfFirst { it.id == accountId }
        val toIndex = workingList.indexOfFirst { it.id == targetInfo.key }
        if (fromIndex == -1 || toIndex == -1 || fromIndex == toIndex) return

        val mutable = workingList.toMutableList()
        val item = mutable.removeAt(fromIndex)
        mutable.add(toIndex, item)
        workingList = mutable
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
    }

    Scaffold(
        modifier = modifier.fillMaxSize(),
        containerColor = MaterialTheme.colorScheme.background,
        topBar = {
            TopAppBar(
                title = {
                    Column {
                        Row(
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            val isDark = isSystemInDarkTheme()
                            val titleBrush = remember(isDark) {
                                Brush.linearGradient(
                                    colors = if (isDark) {
                                        listOf(Color(0xFFA78BFA), Color(0xFFFBBF24))
                                    } else {
                                        listOf(Color(0xFF7C3AED), Color(0xFFD97706))
                                    },
                                )
                            }
                            Text(
                                text = stringResource(R.string.app_name),
                                style = MaterialTheme.typography.titleLarge.copy(brush = titleBrush),
                                fontWeight = FontWeight.Bold,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                            )
                            Text(
                                text = "v${BuildConfig.VERSION_NAME}",
                                style = MaterialTheme.typography.labelSmall.copy(fontFamily = FontFamily.Monospace),
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceContainer)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                        Text(
                            text = stringResource(
                                R.string.account_list_subtitle,
                                settings.accounts.size,
                                warmAccountIds.size,
                            ),
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(
                    containerColor = MaterialTheme.colorScheme.background,
                ),
                actions = {
                    TextButton(onClick = onOpenDownloads) {
                        Text(
                            if (activeDownloadCount > 0) {
                                stringResource(R.string.account_downloads_active, activeDownloadCount)
                            } else {
                                stringResource(R.string.downloads_title)
                            },
                        )
                    }
                    IconButton(
                        onClick = {
                            if (searchExpanded) {
                                searchQuery = ""
                            }
                            searchExpanded = !searchExpanded
                        },
                    ) {
                        Icon(
                            if (searchExpanded) Icons.Default.Close else Icons.Default.Search,
                            contentDescription = stringResource(R.string.account_search_cd),
                        )
                    }
                    IconButton(
                        onClick = onOpenSettings,
                        modifier = Modifier.testTag("settings_button"),
                    ) {
                        Icon(Icons.Default.Settings, contentDescription = stringResource(R.string.common_settings))
                    }
                },
            )
        },
        floatingActionButton = {
            FloatingActionButton(
                onClick = { showAddDialog = true },
                shape = RoundedCornerShape(16.dp),
                containerColor = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary,
            ) {
                Icon(Icons.Default.Add, contentDescription = stringResource(R.string.account_add_cd))
            }
        },
    ) { padding ->
        Column(
            modifier = Modifier
                .fillMaxSize()
                .padding(padding),
        ) {
            if (searchExpanded) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = { searchQuery = it },
                    placeholder = { Text(stringResource(R.string.account_search_placeholder)) },
                    leadingIcon = { Icon(Icons.Default.Search, contentDescription = null) },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { searchQuery = "" }) {
                                Icon(
                                    Icons.Default.Close,
                                    contentDescription = stringResource(R.string.account_search_clear_cd),
                                )
                            }
                        }
                    },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 8.dp)
                        .focusRequester(searchFocusRequester),
                )
            }

            LazyColumn(
                state = listState,
                userScrollEnabled = draggingId == null,
                modifier = Modifier
                    .fillMaxWidth()
                    .weight(1f),
                contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 8.dp, bottom = 88.dp),
                verticalArrangement = Arrangement.spacedBy(10.dp),
            ) {
                if (settings.globalStartUrl.isNullOrBlank()) {
                item(key = "missing_url_banner") {
                    Card(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable(onClick = onOpenSettings),
                        shape = RoundedCornerShape(16.dp),
                        colors = CardDefaults.cardColors(
                            containerColor = MaterialTheme.colorScheme.secondaryContainer,
                        ),
                    ) {
                        Column(modifier = Modifier.padding(16.dp)) {
                            Text(
                                text = stringResource(R.string.account_banner_missing_url_title),
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.Medium,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                            Text(
                                text = stringResource(R.string.account_banner_missing_url_body),
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSecondaryContainer,
                            )
                        }
                    }
                }
            }

            item(key = "grouping_mode_bar") {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .horizontalScroll(rememberScrollState()),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                ) {
                    listOf(
                        AccountGroupingMode.NONE to R.string.account_grouping_flat,
                        AccountGroupingMode.BY_GROUP to R.string.account_grouping_by_group,
                        AccountGroupingMode.BY_SERVICE to R.string.account_grouping_by_service,
                    ).forEach { (mode, labelRes) ->
                        val isSelected = groupingMode == mode
                        FilterChip(
                            selected = isSelected,
                            onClick = {
                                groupingMode = mode
                                if (mode != AccountGroupingMode.NONE) {
                                    selectedGroup = null
                                }
                            },
                            shape = CircleShape,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.secondaryContainer,
                                selectedLabelColor = MaterialTheme.colorScheme.onSecondaryContainer,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = isSelected,
                                borderColor = MaterialTheme.colorScheme.outlineVariant,
                                selectedBorderColor = Color.Transparent,
                            ),
                            label = { Text(stringResource(labelRes)) },
                        )
                    }
                }
            }

            if (groupingMode == AccountGroupingMode.NONE && availableGroups.isNotEmpty()) {
                item(key = "group_filter_bar") {
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .horizontalScroll(rememberScrollState()),
                        horizontalArrangement = Arrangement.spacedBy(8.dp),
                    ) {
                        FilterChip(
                            selected = effectiveSelectedGroup == null,
                            onClick = { selectedGroup = null },
                            shape = CircleShape,
                            colors = FilterChipDefaults.filterChipColors(
                                selectedContainerColor = MaterialTheme.colorScheme.primary,
                                selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                            ),
                            border = FilterChipDefaults.filterChipBorder(
                                enabled = true,
                                selected = effectiveSelectedGroup == null,
                                borderColor = MaterialTheme.colorScheme.outlineVariant,
                                selectedBorderColor = Color.Transparent,
                            ),
                            label = { Text(stringResource(R.string.account_filter_all, settings.accounts.size)) },
                        )
                        availableGroups.forEach { groupName ->
                            val count = settings.accounts.count { it.group?.trim() == groupName }
                            val isSelected = effectiveSelectedGroup == groupName
                            FilterChip(
                                selected = isSelected,
                                onClick = { selectedGroup = groupName },
                                shape = CircleShape,
                                colors = FilterChipDefaults.filterChipColors(
                                    selectedContainerColor = MaterialTheme.colorScheme.primary,
                                    selectedLabelColor = MaterialTheme.colorScheme.onPrimary,
                                    containerColor = MaterialTheme.colorScheme.surfaceContainerLowest,
                                    labelColor = MaterialTheme.colorScheme.onSurfaceVariant,
                                ),
                                border = FilterChipDefaults.filterChipBorder(
                                    enabled = true,
                                    selected = isSelected,
                                    borderColor = MaterialTheme.colorScheme.outlineVariant,
                                    selectedBorderColor = Color.Transparent,
                                ),
                                label = { Text(stringResource(R.string.account_filter_group, groupName, count)) },
                            )
                        }
                    }
                }
            }

            val displayItems = if (groupingMode == AccountGroupingMode.NONE) {
                listOf(null to workingList)
            } else {
                sections.map { section ->
                    val isCollapsed = normalizedQuery.isEmpty() && section.key in collapsedSections
                    section to if (isCollapsed) emptyList() else section.accounts
                }
            }

            displayItems.forEach { (section, sectionAccounts) ->
                if (section != null) {
                    val isCollapsed = normalizedQuery.isEmpty() && section.key in collapsedSections
                    item(key = "section:${section.key}") {
                        val fallbackLabel = stringResource(
                            if (groupingMode == AccountGroupingMode.BY_SERVICE) {
                                R.string.account_section_no_url
                            } else {
                                R.string.account_section_ungrouped
                            },
                        )
                        val title = section.label ?: fallbackLabel
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .clip(RoundedCornerShape(12.dp))
                                .background(MaterialTheme.colorScheme.surfaceContainerLow)
                                .clickable(enabled = normalizedQuery.isEmpty()) {
                                    collapsedSections = if (section.key in collapsedSections) {
                                        collapsedSections - section.key
                                    } else {
                                        collapsedSections + section.key
                                    }
                                }
                                .padding(horizontal = 12.dp, vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically,
                            horizontalArrangement = Arrangement.spacedBy(8.dp),
                        ) {
                            Icon(
                                Icons.Default.KeyboardArrowDown,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.graphicsLayer {
                                    rotationZ = if (isCollapsed) -90f else 0f
                                },
                            )
                            Text(
                                text = title,
                                style = MaterialTheme.typography.titleSmall,
                                fontWeight = FontWeight.SemiBold,
                                color = MaterialTheme.colorScheme.onSurface,
                                maxLines = 1,
                                overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.weight(1f),
                            )
                            Text(
                                text = section.accounts.size.toString(),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier
                                    .clip(CircleShape)
                                    .background(MaterialTheme.colorScheme.surfaceContainerHighest)
                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                            )
                        }
                    }
                }

                items(
                    items = sectionAccounts,
                    key = { account -> account.id },
                ) { account ->
                val isDragging = draggingId == account.id
                val currentLayoutOffset = listState.layoutInfo.visibleItemsInfo
                    .firstOrNull { it.key == account.id }?.offset?.toFloat() ?: 0f
                val effectiveTranslationY = if (isDragging) {
                    (dragInitialItemOffset + dragTotalDeltaY) - currentLayoutOffset
                } else {
                    0f
                }

                val effectiveUrl = account.startUrl?.takeIf { it.isNotBlank() }
                    ?: settings.globalStartUrl
                val urlPart = compactUrlLabel(
                    account.lastUrl?.takeIf { it.isNotBlank() } ?: effectiveUrl,
                    fallback = stringResource(R.string.common_url_not_set),
                )
                val subtitle = if (!account.group.isNullOrBlank() && effectiveSelectedGroup == null) {
                    "${account.group} · $urlPart"
                } else {
                    urlPart
                }
                val isWarm = account.id in warmAccountIds
                val badgeColor = accountBadgeColor(account.id)
                val badgeText = account.displayName.trim().take(1).ifEmpty { "#" }
                var menuExpanded by remember { mutableStateOf(false) }

                val dismissState = rememberSwipeToDismissBoxState(
                    confirmValueChange = { value ->
                        when (value) {
                            SwipeToDismissBoxValue.StartToEnd -> {
                                editingAccount = account
                                false
                            }
                            SwipeToDismissBoxValue.EndToStart -> {
                                deletingAccount = account
                                false
                            }
                            SwipeToDismissBoxValue.Settled -> false
                        }
                    },
                    positionalThreshold = { totalDistance -> totalDistance * 0.28f },
                )

                val placementModifier = if (isDragging) Modifier else Modifier.animateItem()

                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .then(placementModifier)
                        .zIndex(if (isDragging) 10f else 0f)
                        .graphicsLayer {
                            translationY = effectiveTranslationY
                            scaleX = if (isDragging) 1.03f else 1f
                            scaleY = if (isDragging) 1.03f else 1f
                            shadowElevation = if (isDragging) 16f else 0f
                        },
                ) {
                    SwipeToDismissBox(
                        state = dismissState,
                        enableDismissFromStartToEnd = draggingId == null,
                        enableDismissFromEndToStart = draggingId == null,
                        backgroundContent = {
                            val direction = dismissState.dismissDirection
                            val bgColor = when (direction) {
                                SwipeToDismissBoxValue.StartToEnd -> MaterialTheme.colorScheme.primary
                                SwipeToDismissBoxValue.EndToStart -> MaterialTheme.colorScheme.error
                                SwipeToDismissBoxValue.Settled -> Color.Transparent
                            }
                            val alignment = when (direction) {
                                SwipeToDismissBoxValue.StartToEnd -> Alignment.CenterStart
                                else -> Alignment.CenterEnd
                            }
                            Box(
                                modifier = Modifier
                                    .fillMaxSize()
                                    .clip(RoundedCornerShape(16.dp))
                                    .background(bgColor)
                                    .padding(horizontal = 20.dp),
                                contentAlignment = alignment,
                            ) {
                                when (direction) {
                                    SwipeToDismissBoxValue.StartToEnd -> {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Icon(
                                                Icons.Default.Edit,
                                                contentDescription = null,
                                                tint = Color.White,
                                            )
                                            Text(
                                                text = stringResource(R.string.common_edit),
                                                color = Color.White,
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Medium,
                                            )
                                        }
                                    }
                                    SwipeToDismissBoxValue.EndToStart -> {
                                        Row(
                                            verticalAlignment = Alignment.CenterVertically,
                                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                                        ) {
                                            Text(
                                                text = stringResource(R.string.common_delete),
                                                color = Color.White,
                                                style = MaterialTheme.typography.labelLarge,
                                                fontWeight = FontWeight.Medium,
                                            )
                                            Icon(
                                                Icons.Default.Delete,
                                                contentDescription = null,
                                                tint = Color.White,
                                            )
                                        }
                                    }
                                    SwipeToDismissBoxValue.Settled -> Unit
                                }
                            }
                        },
                    ) {
                        Card(
                            modifier = Modifier
                                .fillMaxWidth()
                                .testTag("account_card_${account.id}")
                                .pointerInput(account.id, groupingMode) {
                                    if (groupingMode != AccountGroupingMode.NONE) return@pointerInput
                                    detectDragGesturesAfterLongPress(
                                        onDragStart = {
                                            val info = listState.layoutInfo.visibleItemsInfo
                                                .firstOrNull { it.key == account.id }
                                            dragInitialItemOffset = info?.offset?.toFloat() ?: 0f
                                            dragTotalDeltaY = 0f
                                            draggingId = account.id
                                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                                        },
                                        onDragEnd = {
                                            if (draggingId == account.id) {
                                                commitReorder()
                                                draggingId = null
                                                dragTotalDeltaY = 0f
                                            }
                                        },
                                        onDragCancel = {
                                            if (draggingId == account.id) {
                                                workingList = latestFilteredAccounts
                                                draggingId = null
                                                dragTotalDeltaY = 0f
                                            }
                                        },
                                        onDrag = { change, dragAmount ->
                                            change.consume()
                                            dragTotalDeltaY += dragAmount.y
                                            trySwapDraggedItem(account.id)
                                        },
                                    )
                                }
                                .clickable(enabled = draggingId == null) { onOpenAccount(account.id) },
                            shape = RoundedCornerShape(16.dp),
                            border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
                            colors = CardDefaults.cardColors(
                                containerColor = if (isDragging) {
                                    MaterialTheme.colorScheme.surfaceContainerLow
                                } else {
                                    MaterialTheme.colorScheme.surfaceContainerLowest
                                },
                            ),
                            elevation = CardDefaults.cardElevation(
                                defaultElevation = if (isDragging) 8.dp else 0.5.dp,
                            ),
                        ) {
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(start = 14.dp, end = 4.dp, top = 12.dp, bottom = 12.dp),
                                verticalAlignment = Alignment.CenterVertically,
                            ) {
                                Box(
                                    modifier = Modifier.size(42.dp),
                                    contentAlignment = Alignment.Center,
                                ) {
                                    Box(
                                        modifier = Modifier
                                            .size(40.dp)
                                            .clip(CircleShape)
                                            .background(badgeColor),
                                        contentAlignment = Alignment.Center,
                                    ) {
                                        Text(
                                            text = badgeText,
                                            color = Color.White,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.SemiBold,
                                        )
                                    }
                                    if (isWarm) {
                                        Box(
                                            modifier = Modifier
                                                .size(12.dp)
                                                .align(Alignment.BottomEnd)
                                                .clip(CircleShape)
                                                .background(MaterialTheme.colorScheme.surface)
                                                .padding(2.dp)
                                                .clip(CircleShape)
                                                .background(WarmGreen),
                                        )
                                    }
                                }

                                Spacer(modifier = Modifier.width(12.dp))

                                Column(modifier = Modifier.weight(1f)) {
                                    Row(
                                        verticalAlignment = Alignment.CenterVertically,
                                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                                    ) {
                                        Text(
                                            text = account.displayName,
                                            style = MaterialTheme.typography.titleMedium,
                                            fontWeight = FontWeight.Medium,
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                            modifier = Modifier.weight(1f, fill = false),
                                        )
                                        if (isWarm) {
                                            Text(
                                                text = stringResource(R.string.common_warm_badge),
                                                style = MaterialTheme.typography.labelSmall,
                                                color = AppTheme.extraColors.onCachedContainer,
                                                fontWeight = FontWeight.SemiBold,
                                                modifier = Modifier
                                                    .clip(CircleShape)
                                                    .background(AppTheme.extraColors.cachedContainer)
                                                    .padding(horizontal = 8.dp, vertical = 2.dp),
                                            )
                                        }
                                    }
                                    Text(
                                        text = subtitle,
                                        style = MaterialTheme.typography.bodySmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1,
                                        overflow = TextOverflow.Ellipsis,
                                    )
                                    val accountNote = account.note?.trim()
                                    if (!accountNote.isNullOrEmpty()) {
                                        Text(
                                            text = accountNote,
                                            style = MaterialTheme.typography.labelSmall,
                                            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.85f),
                                            maxLines = 1,
                                            overflow = TextOverflow.Ellipsis,
                                        )
                                    }
                                }

                                Box {
                                    IconButton(
                                        onClick = { menuExpanded = true },
                                    ) {
                                        Icon(
                                            Icons.Default.MoreVert,
                                            contentDescription = stringResource(R.string.account_more_actions_cd, account.displayName),
                                        )
                                    }
                                    DropdownMenu(
                                        expanded = menuExpanded,
                                        onDismissRequest = { menuExpanded = false },
                                    ) {
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.account_menu_edit)) },
                                            onClick = {
                                                menuExpanded = false
                                                editingAccount = account
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = { Text(stringResource(R.string.account_menu_clear)) },
                                            onClick = {
                                                menuExpanded = false
                                                clearingAccount = account
                                            },
                                        )
                                        DropdownMenuItem(
                                            text = {
                                                Text(
                                                    stringResource(R.string.account_menu_delete),
                                                    color = MaterialTheme.colorScheme.error,
                                                )
                                            },
                                            onClick = {
                                                menuExpanded = false
                                                deletingAccount = account
                                            },
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
            }
        }
        }
    }

    if (showAddDialog) {
        AccountAddDialog(
            nextLabel = stringResource(R.string.account_default_name, settings.accounts.size + 1),
            savedStartUrls = settings.savedStartUrls,
            existingGroups = availableGroups,
            onDismiss = { showAddDialog = false },
            onAdd = { name, url, group, note ->
                val error = onAddAccount(name, url, group, note)
                if (error == null) showAddDialog = false
                error
            },
        )
    }

    editingAccount?.let { account ->
        AccountEditDialog(
            account = account,
            savedStartUrls = settings.savedStartUrls,
            existingGroups = availableGroups,
            onDismiss = { editingAccount = null },
            onSave = { newName, urlOverride, group, note ->
                val error = onEditAccount(account.id, newName, urlOverride, group, note)
                if (error == null) {
                    editingAccount = null
                }
                error
            },
        )
    }

    clearingAccount?.let { account ->
        ClearAccountDialog(
            accountName = account.displayName,
            onDismiss = { clearingAccount = null },
            onConfirm = {
                clearingAccount = null
                onClearAccountData(account.id)
            },
        )
    }

    deletingAccount?.let { account ->
        AlertDialog(
            onDismissRequest = { deletingAccount = null },
            title = { Text(stringResource(R.string.account_dialog_delete_title)) },
            text = {
                Text(stringResource(R.string.account_dialog_delete_body, account.displayName))
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        deletingAccount = null
                        onDeleteAccount(account.id)
                    },
                ) {
                    Text(stringResource(R.string.account_dialog_delete_confirm), color = MaterialTheme.colorScheme.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { deletingAccount = null }) {
                    Text(stringResource(R.string.common_cancel))
                }
            },
        )
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountAddDialog(
    nextLabel: String,
    savedStartUrls: List<String>,
    existingGroups: List<String>,
    onDismiss: () -> Unit,
    onAdd: (name: String?, urlOverride: String?, group: String?, note: String?) -> UiText?,
) {
    var nameText by remember { mutableStateOf("") }
    var urlText by remember { mutableStateOf("") }
    var groupText by remember { mutableStateOf("") }
    var noteText by remember { mutableStateOf("") }
    var errorText by remember { mutableStateOf<UiText?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.account_dialog_add_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = nameText,
                    onValueChange = {
                        nameText = it
                        errorText = null
                    },
                    label = { Text(stringResource(R.string.account_dialog_name_optional_label)) },
                    placeholder = { Text(stringResource(R.string.account_dialog_name_placeholder, nextLabel)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = groupText,
                    onValueChange = {
                        groupText = it
                        errorText = null
                    },
                    label = { Text(stringResource(R.string.account_dialog_group_label)) },
                    placeholder = { Text(stringResource(R.string.account_dialog_group_placeholder)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (existingGroups.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        existingGroups.forEach { preset ->
                            FilterChip(
                                selected = groupText == preset,
                                onClick = { groupText = if (groupText == preset) "" else preset },
                                label = { Text(preset, maxLines = 1) },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = urlText,
                    onValueChange = {
                        urlText = it
                        errorText = null
                    },
                    label = { Text(stringResource(R.string.account_dialog_url_label)) },
                    placeholder = { Text(stringResource(R.string.account_dialog_url_placeholder)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (savedStartUrls.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        savedStartUrls.forEach { preset ->
                            FilterChip(
                                selected = urlText == preset,
                                onClick = {
                                    urlText = if (urlText == preset) "" else preset
                                    errorText = null
                                },
                                label = { Text(compactUrlLabel(preset), maxLines = 1) },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text(stringResource(R.string.account_dialog_note_label)) },
                    placeholder = { Text(stringResource(R.string.account_dialog_note_placeholder)) },
                    supportingText = { Text(stringResource(R.string.account_dialog_note_helper)) },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (errorText != null) {
                    Text(
                        text = errorText!!.asString(),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    errorText = onAdd(
                        nameText.ifBlank { null },
                        urlText.ifBlank { null },
                        groupText.ifBlank { null },
                        noteText.ifBlank { null },
                    )
                },
            ) {
                Text(stringResource(R.string.common_add))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun AccountEditDialog(
    account: Account,
    savedStartUrls: List<String>,
    existingGroups: List<String>,
    onDismiss: () -> Unit,
    onSave: (name: String, urlOverride: String?, group: String?, note: String?) -> UiText?,
) {
    var nameText by remember(account.id) { mutableStateOf(account.displayName) }
    var urlText by remember(account.id) { mutableStateOf(account.startUrl.orEmpty()) }
    var groupText by remember(account.id) { mutableStateOf(account.group.orEmpty()) }
    var noteText by remember(account.id) { mutableStateOf(account.note.orEmpty()) }
    var errorText by remember(account.id) { mutableStateOf<UiText?>(null) }

    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.account_dialog_edit_title)) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                OutlinedTextField(
                    value = nameText,
                    onValueChange = {
                        nameText = it
                        errorText = null
                    },
                    label = { Text(stringResource(R.string.account_dialog_name_label)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                OutlinedTextField(
                    value = groupText,
                    onValueChange = {
                        groupText = it
                        errorText = null
                    },
                    label = { Text(stringResource(R.string.account_dialog_group_label)) },
                    placeholder = { Text(stringResource(R.string.account_dialog_group_placeholder)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (existingGroups.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        existingGroups.forEach { preset ->
                            FilterChip(
                                selected = groupText == preset,
                                onClick = { groupText = if (groupText == preset) "" else preset },
                                label = { Text(preset, maxLines = 1) },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = urlText,
                    onValueChange = {
                        urlText = it
                        errorText = null
                    },
                    label = { Text(stringResource(R.string.account_dialog_url_label)) },
                    placeholder = { Text(stringResource(R.string.account_dialog_url_placeholder)) },
                    singleLine = true,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (savedStartUrls.isNotEmpty()) {
                    FlowRow(
                        horizontalArrangement = Arrangement.spacedBy(6.dp),
                        verticalArrangement = Arrangement.spacedBy(4.dp),
                    ) {
                        savedStartUrls.forEach { preset ->
                            FilterChip(
                                selected = urlText == preset,
                                onClick = {
                                    urlText = if (urlText == preset) "" else preset
                                    errorText = null
                                },
                                label = { Text(compactUrlLabel(preset), maxLines = 1) },
                            )
                        }
                    }
                }
                OutlinedTextField(
                    value = noteText,
                    onValueChange = { noteText = it },
                    label = { Text(stringResource(R.string.account_dialog_note_label)) },
                    placeholder = { Text(stringResource(R.string.account_dialog_note_placeholder)) },
                    supportingText = { Text(stringResource(R.string.account_dialog_note_helper)) },
                    maxLines = 3,
                    modifier = Modifier.fillMaxWidth(),
                )
                if (errorText != null) {
                    Text(
                        text = errorText!!.asString(),
                        color = MaterialTheme.colorScheme.error,
                        style = MaterialTheme.typography.bodySmall,
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                onClick = {
                    errorText = onSave(
                        nameText,
                        urlText.ifBlank { null },
                        groupText.ifBlank { null },
                        noteText.ifBlank { null },
                    )
                },
            ) {
                Text(stringResource(R.string.common_save))
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) {
                Text(stringResource(R.string.common_cancel))
            }
        },
    )
}
