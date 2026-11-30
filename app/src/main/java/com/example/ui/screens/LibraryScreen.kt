package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MenuBook
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SwapVert
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.data.db.DocumentEntity
import com.example.data.model.LibrarySortOrder
import com.example.ui.components.FriendlyStateView
import com.example.ui.components.PagetalkBottomSheet
import com.example.ui.components.PagetalkPrimaryButton
import com.example.ui.theme.LocalPagetalkColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    documents: List<DocumentEntity>,
    searchQuery: String,
    sortOrder: LibrarySortOrder,
    isImporting: Boolean,
    onSearchQueryChange: (String) -> Unit,
    onSortOrderChange: (LibrarySortOrder) -> Unit,
    onAddPdfClick: () -> Unit,
    onOpenDocument: (DocumentEntity) -> Unit,
    onRenameDocument: (Long, String) -> Unit,
    onRemoveDocument: (DocumentEntity) -> Unit,
    onShareDocument: (DocumentEntity) -> Unit,
    modifier: Modifier = Modifier
) {
    val colors = LocalPagetalkColors.current
    var searchExpanded by remember { mutableStateOf(searchQuery.isNotEmpty()) }
    var sortMenuExpanded by remember { mutableStateOf(false) }
    var actionSheetDoc by remember { mutableStateOf<DocumentEntity?>(null) }
    var renameDoc by remember { mutableStateOf<DocumentEntity?>(null) }
    var removeConfirmDoc by remember { mutableStateOf<DocumentEntity?>(null) }

    Box(
        modifier = modifier
            .fillMaxSize()
            .background(colors.background),
        contentAlignment = Alignment.TopCenter
    ) {
        Column(
            modifier = Modifier
                .fillMaxSize()
                .widthIn(max = 680.dp)
                .padding(horizontal = 16.dp)
        ) {
            // Top bar
            Row(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(top = 12.dp, bottom = 10.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    text = stringResource(R.string.app_name),
                    style = MaterialTheme.typography.headlineMedium,
                    color = colors.mainText,
                    modifier = Modifier.weight(1f)
                )

                IconButton(
                    onClick = {
                        if (searchExpanded) {
                            onSearchQueryChange("")
                            searchExpanded = false
                        } else {
                            searchExpanded = true
                        }
                    },
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("library_search_button")
                ) {
                    Icon(
                        imageVector = if (searchExpanded) Icons.Rounded.Close else Icons.Rounded.Search,
                        contentDescription = if (searchExpanded) "Close search" else "Search PDFs",
                        tint = colors.mainText
                    )
                }

                Box {
                    IconButton(
                        onClick = { sortMenuExpanded = true },
                        modifier = Modifier
                            .size(48.dp)
                            .testTag("library_sort_button")
                    ) {
                        Icon(
                            imageVector = Icons.Rounded.SwapVert,
                            contentDescription = "Sort documents",
                            tint = colors.mainText
                        )
                    }

                    DropdownMenu(
                        expanded = sortMenuExpanded,
                        onDismissRequest = { sortMenuExpanded = false },
                        containerColor = colors.card
                    ) {
                        LibrarySortOrder.entries.forEach { order ->
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        text = order.label,
                                        color = if (order == sortOrder) colors.accent else colors.mainText,
                                        fontWeight = if (order == sortOrder) FontWeight.SemiBold else FontWeight.Normal
                                    )
                                },
                                onClick = {
                                    onSortOrderChange(order)
                                    sortMenuExpanded = false
                                }
                            )
                        }
                    }
                }
            }

            // Expandable search bar
            AnimatedVisibility(
                visible = searchExpanded,
                enter = fadeIn(tween(200)) + expandVertically(tween(200)),
                exit = fadeOut(tween(180)) + shrinkVertically(tween(180))
            ) {
                OutlinedTextField(
                    value = searchQuery,
                    onValueChange = onSearchQueryChange,
                    placeholder = { Text("Search your PDFs", color = colors.softText) },
                    singleLine = true,
                    shape = RoundedCornerShape(14.dp),
                    leadingIcon = {
                        Icon(
                            imageVector = Icons.Rounded.Search,
                            contentDescription = null,
                            tint = colors.softText
                        )
                    },
                    trailingIcon = {
                        if (searchQuery.isNotEmpty()) {
                            IconButton(onClick = { onSearchQueryChange("") }) {
                                Icon(
                                    imageVector = Icons.Rounded.Close,
                                    contentDescription = "Clear search",
                                    tint = colors.softText
                                )
                            }
                        }
                    },
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedContainerColor = colors.card,
                        unfocusedContainerColor = colors.card,
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.line,
                        focusedTextColor = colors.mainText,
                        unfocusedTextColor = colors.mainText
                    ),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                        .testTag("library_search_input")
                )
            }

            if (isImporting) {
                Surface(
                    shape = RoundedCornerShape(14.dp),
                    color = colors.card,
                    border = BorderStroke(1.dp, colors.line),
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 12.dp)
                ) {
                    Column(modifier = Modifier.padding(14.dp)) {
                        Text(
                            text = stringResource(R.string.getting_ready),
                            style = MaterialTheme.typography.bodyMedium,
                            color = colors.mainText
                        )
                        Spacer(modifier = Modifier.height(8.dp))
                        LinearProgressIndicator(
                            modifier = Modifier
                                .fillMaxWidth()
                                .height(4.dp)
                                .clip(RoundedCornerShape(2.dp)),
                            color = colors.accent,
                            trackColor = colors.line
                        )
                    }
                }
            }

            // Calm inline sort selector (Recent, Name, Added) when documents exist
            if (documents.isNotEmpty() || searchQuery.isNotBlank()) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(bottom = 10.dp),
                    horizontalArrangement = Arrangement.spacedBy(8.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    LibrarySortOrder.entries.forEach { order ->
                        val isSelected = order == sortOrder
                        Surface(
                            shape = RoundedCornerShape(12.dp),
                            color = if (isSelected) colors.sentenceHighlight else colors.card,
                            border = BorderStroke(
                                width = 1.dp,
                                color = if (isSelected) colors.accent else colors.line
                            ),
                            onClick = { onSortOrderChange(order) },
                            modifier = Modifier
                                .heightIn(min = 48.dp)
                                .semantics {
                                    role = Role.Tab
                                    selected = isSelected
                                    contentDescription = "Sort by ${order.label}"
                                }
                                .testTag("sort_chip_${order.name.lowercase()}")
                        ) {
                            Box(
                                contentAlignment = Alignment.Center,
                                modifier = Modifier.padding(horizontal = 16.dp, vertical = 12.dp)
                            ) {
                                Text(
                                    text = order.label,
                                    style = MaterialTheme.typography.labelMedium.copy(
                                        fontWeight = if (isSelected) FontWeight.SemiBold else FontWeight.Medium
                                    ),
                                    color = if (isSelected) colors.accent else colors.softText
                                )
                            }
                        }
                    }
                }
            }

            // Document list or empty state
            if (documents.isEmpty()) {
                Box(
                    modifier = Modifier
                        .weight(1f)
                        .fillMaxWidth(),
                    contentAlignment = Alignment.Center
                ) {
                    if (searchQuery.isNotBlank()) {
                        FriendlyStateView(
                            icon = Icons.Rounded.Search,
                            message = stringResource(R.string.no_results)
                        )
                    } else {
                        FriendlyStateView(
                            icon = Icons.Rounded.MenuBook,
                            message = stringResource(R.string.library_empty),
                            actionLabel = stringResource(R.string.add_pdf_button),
                            onAction = onAddPdfClick,
                            actionTestTag = "empty_add_pdf_button"
                        )
                    }
                }
            } else {
                LazyColumn(
                    modifier = Modifier.weight(1f),
                    contentPadding = PaddingValues(top = 4.dp, bottom = 16.dp),
                    verticalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    items(documents, key = { it.id }) { doc ->
                        DocumentCard(
                            doc = doc,
                            onClick = { onOpenDocument(doc) },
                            onLongClick = { actionSheetDoc = doc }
                        )
                    }
                }

                // Prominent "Add a PDF" primary action
                Box(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(vertical = 12.dp)
                ) {
                    PagetalkPrimaryButton(
                        text = stringResource(R.string.add_pdf_button),
                        onClick = onAddPdfClick,
                        icon = Icons.Rounded.Add,
                        modifier = Modifier.fillMaxWidth(),
                        testTag = "library_add_pdf_button"
                    )
                }
            }
        }
    }

    // Long-press document options sheet
    actionSheetDoc?.let { doc ->
        PagetalkBottomSheet(onDismiss = { actionSheetDoc = null }) {
            Text(
                text = doc.name,
                style = MaterialTheme.typography.titleLarge,
                color = colors.mainText,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(modifier = Modifier.height(16.dp))

            DocumentOptionRow(
                icon = Icons.Rounded.Edit,
                label = stringResource(R.string.action_rename),
                tint = colors.mainText,
                onClick = {
                    actionSheetDoc = null
                    renameDoc = doc
                },
                testTag = "doc_option_rename"
            )
            HorizontalDivider(color = colors.line)
            DocumentOptionRow(
                icon = Icons.Rounded.Share,
                label = stringResource(R.string.action_share),
                tint = colors.mainText,
                onClick = {
                    actionSheetDoc = null
                    onShareDocument(doc)
                },
                testTag = "doc_option_share"
            )
            HorizontalDivider(color = colors.line)
            DocumentOptionRow(
                icon = Icons.Rounded.DeleteOutline,
                label = stringResource(R.string.action_remove),
                tint = colors.error,
                onClick = {
                    actionSheetDoc = null
                    removeConfirmDoc = doc
                },
                testTag = "doc_option_remove"
            )
        }
    }

    // Rename dialog
    renameDoc?.let { doc ->
        var text by remember(doc.id) { mutableStateOf(doc.name) }
        AlertDialog(
            onDismissRequest = { renameDoc = null },
            containerColor = colors.card,
            shape = RoundedCornerShape(16.dp),
            title = {
                Text(
                    text = stringResource(R.string.action_rename),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.mainText
                )
            },
            text = {
                OutlinedTextField(
                    value = text,
                    onValueChange = { text = it },
                    singleLine = true,
                    colors = OutlinedTextFieldDefaults.colors(
                        focusedBorderColor = colors.accent,
                        unfocusedBorderColor = colors.line,
                        focusedTextColor = colors.mainText,
                        unfocusedTextColor = colors.mainText
                    ),
                    modifier = Modifier.fillMaxWidth()
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRenameDocument(doc.id, text)
                        renameDoc = null
                    },
                    enabled = text.isNotBlank()
                ) {
                    Text(stringResource(R.string.action_save), color = colors.accent)
                }
            },
            dismissButton = {
                TextButton(onClick = { renameDoc = null }) {
                    Text(stringResource(R.string.action_cancel), color = colors.softText)
                }
            }
        )
    }

    // Mandatory Remove confirmation dialog
    removeConfirmDoc?.let { doc ->
        AlertDialog(
            onDismissRequest = { removeConfirmDoc = null },
            containerColor = colors.card,
            shape = RoundedCornerShape(16.dp),
            title = {
                Text(
                    text = stringResource(R.string.remove_confirm_title),
                    style = MaterialTheme.typography.titleLarge,
                    color = colors.mainText
                )
            },
            text = {
                Text(
                    text = doc.name,
                    style = MaterialTheme.typography.bodyMedium,
                    color = colors.softText
                )
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        onRemoveDocument(doc)
                        removeConfirmDoc = null
                    },
                    modifier = Modifier.testTag("confirm_remove_pdf_button")
                ) {
                    Text(stringResource(R.string.action_remove), color = colors.error)
                }
            },
            dismissButton = {
                TextButton(onClick = { removeConfirmDoc = null }) {
                    Text(stringResource(R.string.action_cancel), color = colors.softText)
                }
            }
        )
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DocumentCard(
    doc: DocumentEntity,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val colors = LocalPagetalkColors.current
    val thumbnail by produceState<Bitmap?>(initialValue = null, key1 = doc.thumbnailPath) {
        value = withContext(Dispatchers.IO) {
            doc.thumbnailPath?.let { path ->
                runCatching { BitmapFactory.decodeFile(path) }.getOrNull()
            }
        }
    }

    val progressPct = (doc.progressFraction.coerceIn(0f, 1f) * 100).toInt()
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = colors.card,
        border = BorderStroke(1.dp, colors.line),
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .combinedClickable(
                onClickLabel = "Open ${doc.name}",
                onLongClickLabel = "Options for ${doc.name}",
                onClick = onClick,
                onLongClick = onLongClick
            )
            .semantics {
                contentDescription = "${doc.name}, ${doc.pageCount} pages, $progressPct percent read"
            }
            .testTag("document_card_${doc.id}")
    ) {
        Column(modifier = Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                // First-page thumbnail
                Box(
                    modifier = Modifier
                        .size(width = 48.dp, height = 64.dp)
                        .clip(RoundedCornerShape(8.dp))
                        .background(colors.elevatedCard),
                    contentAlignment = Alignment.Center
                ) {
                    if (thumbnail != null) {
                        Image(
                            bitmap = thumbnail!!.asImageBitmap(),
                            contentDescription = "First page preview of ${doc.name}",
                            contentScale = ContentScale.Crop,
                            modifier = Modifier.fillMaxSize()
                        )
                    } else {
                        Icon(
                            imageVector = if (doc.isPasswordProtected) Icons.Rounded.Lock else Icons.Rounded.Description,
                            contentDescription = null,
                            tint = colors.softText,
                            modifier = Modifier.size(22.dp)
                        )
                    }
                }

                Spacer(modifier = Modifier.width(14.dp))

                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        text = doc.name,
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = colors.mainText,
                        maxLines = 2,
                        overflow = TextOverflow.Ellipsis
                    )
                    Spacer(modifier = Modifier.height(6.dp))

                    val metaText = buildString {
                        if (doc.isPasswordProtected && doc.pageCount == 0) {
                            append("Locked PDF")
                        } else if (doc.pageCount > 0) {
                            append(if (doc.pageCount == 1) "1 page" else "${doc.pageCount} pages")
                            if (doc.lastPage > 0) {
                                append("  •  Page ${doc.lastPage + 1}")
                            }
                        }
                    }
                    if (metaText.isNotEmpty()) {
                        Text(
                            text = metaText,
                            style = MaterialTheme.typography.labelMedium,
                            color = colors.softText
                        )
                    }
                }

                IconButton(
                    onClick = onLongClick,
                    modifier = Modifier
                        .size(48.dp)
                        .testTag("document_more_${doc.id}")
                ) {
                    Icon(
                        imageVector = Icons.Rounded.MoreVert,
                        contentDescription = "Options for ${doc.name}",
                        tint = colors.softText
                    )
                }
            }

            Spacer(modifier = Modifier.height(12.dp))

            // Thin reading/listening progress bar
            LinearProgressIndicator(
                progress = { doc.progressFraction.coerceIn(0f, 1f) },
                modifier = Modifier
                    .fillMaxWidth()
                    .height(3.dp)
                    .clip(RoundedCornerShape(2.dp)),
                color = colors.accent,
                trackColor = colors.line
            )
        }
    }
}

@OptIn(ExperimentalFoundationApi::class)
@Composable
private fun DocumentOptionRow(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    tint: androidx.compose.ui.graphics.Color,
    onClick: () -> Unit,
    testTag: String
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .height(54.dp)
            .clip(RoundedCornerShape(10.dp))
            .combinedClickable(onClick = onClick)
            .padding(horizontal = 4.dp)
            .testTag(testTag),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(
            imageVector = icon,
            contentDescription = null,
            tint = tint,
            modifier = Modifier.size(22.dp)
        )
        Spacer(modifier = Modifier.width(14.dp))
        Text(
            text = label,
            style = MaterialTheme.typography.bodyLarge,
            color = tint
        )
    }
}
