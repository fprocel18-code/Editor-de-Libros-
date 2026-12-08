package com.example.ui.screens

import android.text.format.DateFormat
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.MenuBook
import androidx.compose.material.icons.automirrored.filled.Sort
import androidx.compose.material.icons.automirrored.filled.ViewList
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.CreateNewFolder
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.DriveFileRenameOutline
import androidx.compose.material.icons.filled.FileCopy
import androidx.compose.material.icons.filled.Folder
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.GridView
import androidx.compose.material.icons.filled.LinkOff
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material.icons.filled.WarningAmber
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Scaffold
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.TopAppBar
import androidx.compose.material3.TopAppBarDefaults
import androidx.compose.material3.minimumInteractiveComponentSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.example.R
import com.example.model.BookLibraryItem
import com.example.model.LibrarySortOption
import com.example.model.LibraryViewMode
import com.example.ui.BookUiState
import com.example.ui.components.ConfirmDeleteDialog
import com.example.ui.components.TextPromptDialog
import com.example.ui.theme.BookPalette
import com.example.ui.theme.PlusJakartaSansFamily
import com.example.util.rememberDataUriImageBitmap
import java.util.Date

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun LibraryScreen(
    state: BookUiState,
    snackbarHostState: SnackbarHostState,
    onLinkFolderClick: () -> Unit,
    onUnlinkFolderClick: () -> Unit,
    onRefreshClick: () -> Unit,
    onOpenStandaloneJsonClick: () -> Unit,
    onSearchQueryChange: (String) -> Unit,
    onSortOptionChange: (LibrarySortOption) -> Unit,
    onToggleViewMode: () -> Unit,
    onCreateBookConfirm: (String) -> Unit,
    onOpenBookClick: (BookLibraryItem) -> Unit,
    onRenameBookConfirm: (BookLibraryItem, String) -> Unit,
    onDuplicateBookClick: (BookLibraryItem) -> Unit,
    onDeleteBookConfirm: (BookLibraryItem) -> Unit
) {
    var showNewBookDialog by remember { mutableStateOf(false) }
    var renameTarget by remember { mutableStateOf<BookLibraryItem?>(null) }
    var deleteTarget by remember { mutableStateOf<BookLibraryItem?>(null) }
    var showFolderMenu by remember { mutableStateOf(false) }
    var showSortMenu by remember { mutableStateOf(false) }

    val filteredBooks = remember(state.libraryBooks, state.librarySearchQuery, state.librarySortOption) {
        val query = state.librarySearchQuery.trim().lowercase()
        val matched = if (query.isEmpty()) {
            state.libraryBooks
        } else {
            state.libraryBooks.filter {
                it.displayTitle.lowercase().contains(query) || it.fileName.lowercase().contains(query)
            }
        }
        when (state.librarySortOption) {
            LibrarySortOption.RECENT -> matched.sortedByDescending { it.lastModifiedMillis }
            LibrarySortOption.NAME_ASC -> matched.sortedBy { it.displayTitle.lowercase() }
            LibrarySortOption.CHAPTERS_DESC -> matched.sortedByDescending { it.chapterCount }
        }
    }

    Scaffold(
        containerColor = BookPalette.Background,
        contentWindowInsets = WindowInsets.safeDrawing,
        snackbarHost = { SnackbarHost(hostState = snackbarHostState) },
        topBar = {
            TopAppBar(
                title = {
                    Text(
                        text = stringResource(R.string.library_title),
                        style = MaterialTheme.typography.headlineMedium,
                        color = BookPalette.InkPrimary
                    )
                },
                actions = {
                    if (state.isFolderLinked) {
                        IconButton(
                            onClick = onRefreshClick,
                            modifier = Modifier.testTag("library_refresh_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.Refresh,
                                contentDescription = stringResource(R.string.library_refresh),
                                tint = BookPalette.SlateText
                            )
                        }
                    }
                    Box {
                        IconButton(
                            onClick = { showFolderMenu = true },
                            modifier = Modifier.testTag("library_more_button")
                        ) {
                            Icon(
                                imageVector = Icons.Filled.MoreVert,
                                contentDescription = stringResource(R.string.cd_more_options),
                                tint = BookPalette.SlateText
                            )
                        }
                        DropdownMenu(
                            expanded = showFolderMenu,
                            onDismissRequest = { showFolderMenu = false }
                        ) {
                            DropdownMenuItem(
                                text = {
                                    Text(
                                        if (state.isFolderLinked) {
                                            stringResource(R.string.library_change_folder)
                                        } else {
                                            stringResource(R.string.library_link_folder)
                                        }
                                    )
                                },
                                leadingIcon = { Icon(Icons.Filled.CreateNewFolder, contentDescription = null) },
                                onClick = {
                                    showFolderMenu = false
                                    onLinkFolderClick()
                                }
                            )
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.library_open_file)) },
                                leadingIcon = { Icon(Icons.Filled.FolderOpen, contentDescription = null) },
                                onClick = {
                                    showFolderMenu = false
                                    onOpenStandaloneJsonClick()
                                }
                            )
                            if (state.isFolderLinked || state.folderPermissionLost) {
                                HorizontalDivider()
                                DropdownMenuItem(
                                    text = { Text(stringResource(R.string.library_unlink_folder)) },
                                    leadingIcon = { Icon(Icons.Filled.LinkOff, contentDescription = null) },
                                    onClick = {
                                        showFolderMenu = false
                                        onUnlinkFolderClick()
                                    }
                                )
                            }
                        }
                    }
                },
                colors = TopAppBarDefaults.topAppBarColors(containerColor = BookPalette.Background)
            )
        },
        floatingActionButton = {
            if (state.isFolderLinked) {
                ExtendedFloatingActionButton(
                    onClick = { showNewBookDialog = true },
                    containerColor = BookPalette.InkPrimary,
                    contentColor = Color.White,
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.library_new_book), fontWeight = FontWeight.SemiBold) },
                    modifier = Modifier.testTag("library_new_book_fab")
                )
            }
        }
    ) { innerPadding ->
        Box(
            modifier = Modifier
                .fillMaxSize()
                .padding(innerPadding),
            contentAlignment = Alignment.TopCenter
        ) {
            Column(
                modifier = Modifier
                    .fillMaxSize()
                    .widthIn(max = 860.dp)
            ) {
                if (state.folderPermissionLost) {
                    PermissionLostCard(
                        folderName = state.linkedFolderName,
                        onRelinkClick = onLinkFolderClick,
                        onUnlinkClick = onUnlinkFolderClick,
                        modifier = Modifier.padding(16.dp)
                    )
                } else if (!state.isFolderLinked) {
                    CleanHomeCreateState(
                        onCreateBookClick = { showNewBookDialog = true },
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp)
                    )
                } else {
                    LinkedLibraryControls(
                        folderName = state.linkedFolderName ?: "Carpeta vinculada",
                        searchQuery = state.librarySearchQuery,
                        viewMode = state.libraryViewMode,
                        showSortMenu = showSortMenu,
                        onSearchQueryChange = onSearchQueryChange,
                        onToggleSortMenu = { showSortMenu = it },
                        onSortSelected = {
                            showSortMenu = false
                            onSortOptionChange(it)
                        },
                        onToggleViewMode = onToggleViewMode
                    )

                    if (state.isLoadingLibrary) {
                        Box(
                            modifier = Modifier
                                .fillMaxSize()
                                .weight(1f),
                            contentAlignment = Alignment.Center
                        ) {
                            CircularProgressIndicator(color = BookPalette.HeaderNavy)
                        }
                    } else if (filteredBooks.isEmpty()) {
                        EmptyFolderBooksState(
                            hasQuery = state.librarySearchQuery.isNotBlank(),
                            onCreateBookClick = { showNewBookDialog = true },
                            modifier = Modifier
                                .fillMaxSize()
                                .weight(1f)
                                .padding(24.dp)
                        )
                    } else if (state.libraryViewMode == LibraryViewMode.GRID) {
                        LazyVerticalGrid(
                            columns = GridCells.Adaptive(minSize = 148.dp),
                            modifier = Modifier
                                .fillMaxSize()
                                .weight(1f),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 8.dp,
                                bottom = 96.dp
                            ),
                            horizontalArrangement = Arrangement.spacedBy(12.dp),
                            verticalArrangement = Arrangement.spacedBy(14.dp)
                        ) {
                            items(
                                items = filteredBooks,
                                key = { it.documentUriString },
                                contentType = { "library_book_grid" }
                            ) { item ->
                                BookLibraryGridCard(
                                    item = item,
                                    onOpenClick = { onOpenBookClick(item) },
                                    onRenameClick = { renameTarget = item },
                                    onDuplicateClick = { onDuplicateBookClick(item) },
                                    onDeleteClick = { deleteTarget = item }
                                )
                            }
                        }
                    } else {
                        LazyColumn(
                            modifier = Modifier
                                .fillMaxSize()
                                .weight(1f),
                            contentPadding = PaddingValues(
                                start = 16.dp,
                                end = 16.dp,
                                top = 8.dp,
                                bottom = 96.dp
                            ),
                            verticalArrangement = Arrangement.spacedBy(10.dp)
                        ) {
                            items(
                                items = filteredBooks,
                                key = { it.documentUriString },
                                contentType = { "library_book_row" }
                            ) { item ->
                                BookLibraryRow(
                                    item = item,
                                    onOpenClick = { onOpenBookClick(item) },
                                    onRenameClick = { renameTarget = item },
                                    onDuplicateClick = { onDuplicateBookClick(item) },
                                    onDeleteClick = { deleteTarget = item }
                                )
                            }
                        }
                    }
                }
            }
        }
    }

    if (showNewBookDialog) {
        TextPromptDialog(
            title = stringResource(R.string.library_create_new_book),
            label = stringResource(R.string.hint_book_title),
            initialValue = "",
            confirmText = stringResource(R.string.action_confirm),
            onConfirm = { title ->
                showNewBookDialog = false
                onCreateBookConfirm(title)
            },
            onDismiss = { showNewBookDialog = false }
        )
    }

    val renaming = renameTarget
    if (renaming != null) {
        TextPromptDialog(
            title = stringResource(R.string.library_book_rename),
            label = stringResource(R.string.hint_book_title),
            initialValue = renaming.displayTitle,
            confirmText = stringResource(R.string.action_confirm),
            onConfirm = { newTitle ->
                renameTarget = null
                onRenameBookConfirm(renaming, newTitle)
            },
            onDismiss = { renameTarget = null }
        )
    }

    val deleting = deleteTarget
    if (deleting != null) {
        ConfirmDeleteDialog(
            title = stringResource(R.string.library_delete_confirm_title),
            message = "${stringResource(R.string.library_delete_confirm_msg)}\n\n«${deleting.displayTitle}»",
            onConfirm = {
                deleteTarget = null
                onDeleteBookConfirm(deleting)
            },
            onDismiss = { deleteTarget = null }
        )
    }
}

@Composable
private fun CleanHomeCreateState(
    onCreateBookClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Box(
            modifier = Modifier
                .size(76.dp)
                .background(BookPalette.TonalSurface, RoundedCornerShape(20.dp))
                .border(1.dp, BookPalette.SubtleBorder, RoundedCornerShape(20.dp)),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                imageVector = Icons.AutoMirrored.Filled.MenuBook,
                contentDescription = null,
                tint = BookPalette.HeaderNavy,
                modifier = Modifier.size(36.dp)
            )
        }
        Spacer(modifier = Modifier.height(20.dp))
        Text(
            text = stringResource(R.string.library_empty_title),
            style = MaterialTheme.typography.titleLarge,
            color = BookPalette.InkPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(8.dp))
        Text(
            text = stringResource(R.string.library_empty_subtitle),
            style = MaterialTheme.typography.bodyMedium,
            color = BookPalette.MutedText,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(24.dp))
        Button(
            onClick = onCreateBookClick,
            colors = ButtonDefaults.buttonColors(containerColor = BookPalette.InkPrimary),
            shape = RoundedCornerShape(12.dp),
            modifier = Modifier
                .widthIn(min = 220.dp, max = 300.dp)
                .fillMaxWidth()
                .height(52.dp)
                .testTag("create_new_book_button")
        ) {
            Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(20.dp))
            Spacer(modifier = Modifier.width(8.dp))
            Text(
                text = stringResource(R.string.library_create_new_book),
                fontWeight = FontWeight.SemiBold,
                fontSize = 15.sp
            )
        }
    }
}

@Composable
private fun LinkedLibraryControls(
    folderName: String,
    searchQuery: String,
    viewMode: LibraryViewMode,
    showSortMenu: Boolean,
    onSearchQueryChange: (String) -> Unit,
    onToggleSortMenu: (Boolean) -> Unit,
    onSortSelected: (LibrarySortOption) -> Unit,
    onToggleViewMode: () -> Unit
) {
    Column(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 16.dp, vertical = 4.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(6.dp)
        ) {
            Icon(
                imageVector = Icons.Filled.Folder,
                contentDescription = null,
                tint = BookPalette.MutedText,
                modifier = Modifier.size(15.dp)
            )
            Text(
                text = folderName,
                style = MaterialTheme.typography.bodySmall,
                color = BookPalette.MutedText,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }

        Row(
            modifier = Modifier.fillMaxWidth(),
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Row(
                modifier = Modifier
                    .weight(1f)
                    .height(46.dp)
                    .background(BookPalette.CardSurface, RoundedCornerShape(10.dp))
                    .border(1.dp, BookPalette.SubtleBorder, RoundedCornerShape(10.dp))
                    .padding(horizontal = 12.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Icon(
                    imageVector = Icons.Filled.Search,
                    contentDescription = null,
                    tint = BookPalette.SubtleInk,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(modifier = Modifier.width(8.dp))
                Box(modifier = Modifier.weight(1f), contentAlignment = Alignment.CenterStart) {
                    if (searchQuery.isEmpty()) {
                        Text(
                            text = stringResource(R.string.library_search_hint),
                            style = TextStyle(
                                fontFamily = PlusJakartaSansFamily,
                                fontSize = 14.sp,
                                color = BookPalette.SubtleInk
                            ),
                            maxLines = 1
                        )
                    }
                    BasicTextField(
                        value = searchQuery,
                        onValueChange = onSearchQueryChange,
                        singleLine = true,
                        textStyle = TextStyle(
                            fontFamily = PlusJakartaSansFamily,
                            fontSize = 14.sp,
                            color = BookPalette.InkPrimary
                        ),
                        cursorBrush = SolidColor(BookPalette.HeaderNavy),
                        modifier = Modifier
                            .fillMaxWidth()
                            .testTag("library_search_input")
                    )
                }
                if (searchQuery.isNotEmpty()) {
                    IconButton(
                        onClick = { onSearchQueryChange("") },
                        modifier = Modifier.size(32.dp)
                    ) {
                        Icon(
                            imageVector = Icons.Filled.Close,
                            contentDescription = "Limpiar búsqueda",
                            tint = BookPalette.MutedText,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
            }

            Surface(
                modifier = Modifier
                    .size(46.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(onClick = onToggleViewMode)
                    .testTag("library_view_mode_button"),
                shape = RoundedCornerShape(10.dp),
                color = BookPalette.CardSurface,
                border = BorderStroke(1.dp, BookPalette.SubtleBorder)
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        imageVector = if (viewMode == LibraryViewMode.GRID) {
                            Icons.AutoMirrored.Filled.ViewList
                        } else {
                            Icons.Filled.GridView
                        },
                        contentDescription = if (viewMode == LibraryViewMode.GRID) {
                            stringResource(R.string.library_view_list)
                        } else {
                            stringResource(R.string.library_view_grid)
                        },
                        tint = BookPalette.SlateText,
                        modifier = Modifier.size(20.dp)
                    )
                }
            }

            Box {
                Surface(
                    modifier = Modifier
                        .size(46.dp)
                        .clip(RoundedCornerShape(10.dp))
                        .clickable { onToggleSortMenu(true) },
                    shape = RoundedCornerShape(10.dp),
                    color = BookPalette.CardSurface,
                    border = BorderStroke(1.dp, BookPalette.SubtleBorder)
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            imageVector = Icons.AutoMirrored.Filled.Sort,
                            contentDescription = "Ordenar",
                            tint = BookPalette.SlateText,
                            modifier = Modifier.size(20.dp)
                        )
                    }
                }
                DropdownMenu(
                    expanded = showSortMenu,
                    onDismissRequest = { onToggleSortMenu(false) }
                ) {
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.library_sort_recent)) },
                        onClick = { onSortSelected(LibrarySortOption.RECENT) }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.library_sort_name)) },
                        onClick = { onSortSelected(LibrarySortOption.NAME_ASC) }
                    )
                    DropdownMenuItem(
                        text = { Text(stringResource(R.string.library_sort_chapters)) },
                        onClick = { onSortSelected(LibrarySortOption.CHAPTERS_DESC) }
                    )
                }
            }
        }
    }
}

@Composable
private fun BookLibraryGridCard(
    item: BookLibraryItem,
    onOpenClick: () -> Unit,
    onRenameClick: () -> Unit,
    onDuplicateClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val coverBmp = if (item.coverDataUri != null) {
        rememberDataUriImageBitmap(dataUri = item.coverDataUri, maxSizePx = 360)
    } else {
        null
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onOpenClick)
            .testTag("library_book_grid_${item.fileName}"),
        shape = RoundedCornerShape(12.dp),
        color = BookPalette.CardSurface,
        border = BorderStroke(1.dp, BookPalette.SubtleBorder)
    ) {
        Column(modifier = Modifier.fillMaxWidth()) {
            Box(
                modifier = Modifier
                    .fillMaxWidth()
                    .aspectRatio(0.70f)
                    .background(BookPalette.TonalSurface)
            ) {
                if (coverBmp != null) {
                    Image(
                        bitmap = coverBmp,
                        contentDescription = item.displayTitle,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    // Clean hardcover book placeholder with spine strip and centered title
                    Row(
                        modifier = Modifier
                            .fillMaxSize()
                            .background(Color(0xFF1E293B))
                    ) {
                        Box(
                            modifier = Modifier
                                .width(10.dp)
                                .fillMaxHeight()
                                .background(Color(0xFF0F172A))
                        )
                        Column(
                            modifier = Modifier
                                .fillMaxSize()
                                .padding(horizontal = 12.dp, vertical = 16.dp),
                            verticalArrangement = Arrangement.SpaceBetween,
                            horizontalAlignment = Alignment.CenterHorizontally
                        ) {
                            Icon(
                                imageVector = Icons.AutoMirrored.Filled.MenuBook,
                                contentDescription = null,
                                tint = Color.White.copy(alpha = 0.55f),
                                modifier = Modifier.size(22.dp)
                            )
                            Text(
                                text = item.displayTitle,
                                style = MaterialTheme.typography.titleMedium,
                                color = Color.White,
                                textAlign = TextAlign.Center,
                                maxLines = 4,
                                overflow = TextOverflow.Ellipsis
                            )
                            Box(
                                modifier = Modifier
                                    .width(36.dp)
                                    .height(2.dp)
                                    .background(Color.White.copy(alpha = 0.35f))
                            )
                        }
                    }
                }

                Box(
                    modifier = Modifier
                        .align(Alignment.TopEnd)
                        .padding(6.dp)
                ) {
                    Box(
                        modifier = Modifier
                            .size(32.dp)
                            .clip(CircleShape)
                            .background(Color.Black.copy(alpha = 0.48f))
                            .clickable { menuExpanded = true },
                        contentAlignment = Alignment.Center
                    ) {
                        Icon(
                            imageVector = Icons.Filled.MoreVert,
                            contentDescription = stringResource(R.string.cd_more_options),
                            tint = Color.White,
                            modifier = Modifier.size(18.dp)
                        )
                    }
                    BookItemOverflowMenu(
                        expanded = menuExpanded,
                        onDismiss = { menuExpanded = false },
                        onOpenClick = onOpenClick,
                        onRenameClick = onRenameClick,
                        onDuplicateClick = onDuplicateClick,
                        onDeleteClick = onDeleteClick
                    )
                }
            }

            Column(
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 10.dp, vertical = 10.dp)
            ) {
                Text(
                    text = item.displayTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = BookPalette.InkPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(3.dp))
                val chaptersLabel = if (item.chapterCount == 1) "1 capítulo" else "${item.chapterCount} capítulos"
                Text(
                    text = chaptersLabel,
                    style = MaterialTheme.typography.bodySmall,
                    color = BookPalette.MutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

@Composable
private fun BookLibraryRow(
    item: BookLibraryItem,
    onOpenClick: () -> Unit,
    onRenameClick: () -> Unit,
    onDuplicateClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    var menuExpanded by remember { mutableStateOf(false) }
    val coverBmp = if (item.coverDataUri != null) {
        rememberDataUriImageBitmap(dataUri = item.coverDataUri, maxSizePx = 160)
    } else {
        null
    }
    val formattedDate = remember(item.lastModifiedMillis) {
        if (item.lastModifiedMillis > 0L) {
            DateFormat.format("dd MMM yyyy", Date(item.lastModifiedMillis)).toString()
        } else {
            ""
        }
    }

    Surface(
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = onOpenClick)
            .testTag("library_book_${item.fileName}"),
        shape = RoundedCornerShape(12.dp),
        color = BookPalette.CardSurface,
        border = BorderStroke(1.dp, BookPalette.SubtleBorder)
    ) {
        Row(
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 12.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            if (coverBmp != null) {
                Image(
                    bitmap = coverBmp,
                    contentDescription = item.displayTitle,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier
                        .size(width = 48.dp, height = 68.dp)
                        .clip(RoundedCornerShape(6.dp))
                        .border(1.dp, BookPalette.SubtleBorder, RoundedCornerShape(6.dp))
                )
            } else {
                Box(
                    modifier = Modifier
                        .size(width = 48.dp, height = 68.dp)
                        .background(Color(0xFF1E293B), RoundedCornerShape(6.dp)),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        imageVector = Icons.AutoMirrored.Filled.MenuBook,
                        contentDescription = null,
                        tint = Color.White.copy(alpha = 0.8f),
                        modifier = Modifier.size(22.dp)
                    )
                }
            }

            Spacer(modifier = Modifier.width(14.dp))

            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = item.displayTitle,
                    style = MaterialTheme.typography.titleMedium,
                    color = BookPalette.InkPrimary,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(modifier = Modifier.height(4.dp))
                val chaptersLabel = if (item.chapterCount == 1) "1 capítulo" else "${item.chapterCount} capítulos"
                val meta = if (formattedDate.isNotEmpty()) "$chaptersLabel · $formattedDate" else chaptersLabel
                Text(
                    text = meta,
                    style = MaterialTheme.typography.bodySmall,
                    color = BookPalette.MutedText,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }

            Box {
                IconButton(
                    onClick = { menuExpanded = true },
                    modifier = Modifier.minimumInteractiveComponentSize()
                ) {
                    Icon(
                        imageVector = Icons.Filled.MoreVert,
                        contentDescription = stringResource(R.string.cd_more_options),
                        tint = BookPalette.MutedText
                    )
                }
                BookItemOverflowMenu(
                    expanded = menuExpanded,
                    onDismiss = { menuExpanded = false },
                    onOpenClick = onOpenClick,
                    onRenameClick = onRenameClick,
                    onDuplicateClick = onDuplicateClick,
                    onDeleteClick = onDeleteClick
                )
            }
        }
    }
}

@Composable
private fun BookItemOverflowMenu(
    expanded: Boolean,
    onDismiss: () -> Unit,
    onOpenClick: () -> Unit,
    onRenameClick: () -> Unit,
    onDuplicateClick: () -> Unit,
    onDeleteClick: () -> Unit
) {
    DropdownMenu(
        expanded = expanded,
        onDismissRequest = onDismiss
    ) {
        DropdownMenuItem(
            text = { Text(stringResource(R.string.library_book_open)) },
            leadingIcon = { Icon(Icons.AutoMirrored.Filled.MenuBook, contentDescription = null) },
            onClick = {
                onDismiss()
                onOpenClick()
            }
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.library_book_rename)) },
            leadingIcon = { Icon(Icons.Filled.DriveFileRenameOutline, contentDescription = null) },
            onClick = {
                onDismiss()
                onRenameClick()
            }
        )
        DropdownMenuItem(
            text = { Text(stringResource(R.string.library_book_duplicate)) },
            leadingIcon = { Icon(Icons.Filled.FileCopy, contentDescription = null) },
            onClick = {
                onDismiss()
                onDuplicateClick()
            }
        )
        HorizontalDivider()
        DropdownMenuItem(
            text = { Text(stringResource(R.string.library_book_delete), color = BookPalette.ExportRed) },
            leadingIcon = {
                Icon(Icons.Filled.Delete, contentDescription = null, tint = BookPalette.ExportRed)
            },
            onClick = {
                onDismiss()
                onDeleteClick()
            }
        )
    }
}

@Composable
private fun EmptyFolderBooksState(
    hasQuery: Boolean,
    onCreateBookClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Column(
        modifier = modifier,
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Icon(
            imageVector = Icons.AutoMirrored.Filled.MenuBook,
            contentDescription = null,
            tint = BookPalette.SubtleInk,
            modifier = Modifier.size(48.dp)
        )
        Spacer(modifier = Modifier.height(12.dp))
        Text(
            text = if (hasQuery) "Sin coincidencias" else stringResource(R.string.library_no_books_title),
            style = MaterialTheme.typography.titleMedium,
            color = BookPalette.InkPrimary,
            textAlign = TextAlign.Center
        )
        Spacer(modifier = Modifier.height(6.dp))
        Text(
            text = if (hasQuery) {
                "Prueba con otro término de búsqueda."
            } else {
                stringResource(R.string.library_no_books_subtitle)
            },
            style = MaterialTheme.typography.bodySmall,
            color = BookPalette.MutedText,
            textAlign = TextAlign.Center
        )
        if (!hasQuery) {
            Spacer(modifier = Modifier.height(16.dp))
            OutlinedButton(onClick = onCreateBookClick) {
                Icon(Icons.Filled.Add, contentDescription = null, modifier = Modifier.size(16.dp))
                Spacer(modifier = Modifier.width(6.dp))
                Text(stringResource(R.string.library_create_new_book))
            }
        }
    }
}

@Composable
private fun PermissionLostCard(
    folderName: String?,
    onRelinkClick: () -> Unit,
    onUnlinkClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier.fillMaxWidth(),
        shape = RoundedCornerShape(12.dp),
        color = BookPalette.AccentAmberSoft,
        border = BorderStroke(1.dp, BookPalette.AccentAmberText.copy(alpha = 0.25f))
    ) {
        Column(modifier = Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    imageVector = Icons.Filled.WarningAmber,
                    contentDescription = null,
                    tint = BookPalette.AccentAmberText
                )
                Spacer(modifier = Modifier.width(8.dp))
                Text(
                    text = stringResource(R.string.library_permission_lost_title),
                    style = MaterialTheme.typography.titleMedium,
                    color = BookPalette.AccentAmberText
                )
            }
            if (!folderName.isNullOrBlank()) {
                Spacer(modifier = Modifier.height(4.dp))
                Text(
                    text = folderName,
                    style = MaterialTheme.typography.bodySmall,
                    fontWeight = FontWeight.SemiBold,
                    color = BookPalette.InkPrimary
                )
            }
            Spacer(modifier = Modifier.height(6.dp))
            Text(
                text = stringResource(R.string.library_permission_lost_desc),
                style = MaterialTheme.typography.bodySmall,
                color = BookPalette.SlateText
            )
            Spacer(modifier = Modifier.height(12.dp))
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Button(
                    onClick = onRelinkClick,
                    colors = ButtonDefaults.buttonColors(containerColor = BookPalette.InkPrimary)
                ) {
                    Text(stringResource(R.string.library_relink_folder))
                }
                TextButton(onClick = onUnlinkClick) {
                    Text(stringResource(R.string.library_unlink_folder), color = BookPalette.SlateText)
                }
            }
        }
    }
}
