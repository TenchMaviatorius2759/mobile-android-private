package org.mozilla.fenix.bookmarks

import androidx.navigation.NavController
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.launchIn
import kotlinx.coroutines.flow.onEach
import kotlinx.coroutines.launch
import mozilla.appservices.places.BookmarkRoot
import mozilla.components.concept.engine.EngineSession
import mozilla.components.concept.storage.BookmarkInfo
import mozilla.components.concept.storage.BookmarkNode
import mozilla.components.concept.storage.BookmarkNodeType
import mozilla.components.concept.storage.BookmarksStorage
import mozilla.components.feature.tabs.TabsUseCases
import mozilla.components.lib.state.Middleware
import mozilla.components.lib.state.Store
import org.mozilla.fenix.bookmarks.importer.FenixImporterEvent
import org.mozilla.fenix.browser.browsingmode.BrowsingMode
import org.mozilla.fenix.components.bookmarks.BookmarksUseCase
import org.mozilla.fenix.components.usecases.FenixBrowserUseCases

private const val WARN_OPEN_ALL_SIZE = 15

private const val SEARCH_LIMIT = 75

private const val SEARCH_DELAY_MS = 250L

@Suppress("LongParameterList", "LargeClass")
internal class BookmarksMiddleware(
    private val bookmarksStorage: BookmarksStorage,
    private val addNewTabUseCase: TabsUseCases.AddNewTabUseCase,
    private val fenixBrowserUseCases: FenixBrowserUseCases,
    private val openBookmarksInNewTab: Boolean,
    private val getNavController: () -> NavController,
    private val exitBookmarks: () -> Unit,
    private val navigateToBrowser: () -> Unit,
    private val navigateToSignIntoSync: () -> Unit,
    private val navigateToImportDialog: () -> Unit,
    private val exportBookmarks: () -> Unit = {},
    private val shareBookmarks: (List<BookmarkItem.Bookmark>) -> Unit = {},
    private val showTabsTray: (isPrivateMode: Boolean) -> Unit,
    private val resolveFolderTitle: (BookmarkNode) -> String,
    private val getBrowsingMode: () -> BrowsingMode,
    private val saveBookmarkSortOrder: suspend (BookmarksListSortOrder) -> Unit,
    private val editBookmarkUseCase: BookmarksUseCase.EditBookmarkUseCase,
    private val reportResultGlobally: (BookmarksGlobalResultReport) -> Unit,
    private val importEvents: () -> Flow<FenixImporterEvent>,
    private val lifecycleScope: CoroutineScope,
) : Middleware<BookmarksState, BookmarksAction> {

    private var searchJob: Job? = null

    @Suppress("LongMethod", "CognitiveComplexMethod", "CyclomaticComplexMethod")
    override fun invoke(
        store: Store<BookmarksState, BookmarksAction>,
        next: (BookmarksAction) -> Unit,
        action: BookmarksAction,
    ) {
        val preReductionState = store.state
        next(action)

        val dialogState = store.state.bookmarksDeletionDialogState
        if (dialogState is DeletionDialogState.LoadingCount) {
            lifecycleScope.launch {
                val count = bookmarksStorage.countBookmarksInTrees(dialogState.guidsToDelete)
                store.dispatch(DeletionDialogAction.CountLoaded(count.toInt()))
            }
        }

        when (action) {
            is ViewAppeared -> {
                if (action.bookmarkToLoad == null) {
                    store.tryDispatchLoadFor(BookmarkRoot.Mobile.id)
                    importEvents()
                        .onEach { result ->
                            when (result) {
                                FenixImporterEvent.Started -> store.dispatch(ImportAction.ImportStarted)
                                FenixImporterEvent.Canceled -> store.dispatch(ImportAction.ImportCancelled)
                                is FenixImporterEvent.Failure ->
                                    store.dispatch(ImportAction.ImportFailed(error = result.error))
                                is FenixImporterEvent.Success ->
                                    store.dispatch(action = ImportAction.ImportSucceeded(result.importCount))
                            }
                        }
                        .launchIn(lifecycleScope)
                } else {
                    lifecycleScope.launch {
                        Result.runCatching {
                                val bookmarkNode = bookmarksStorage.getBookmark(action.bookmarkToLoad).getOrNull()
                                val bookmark = bookmarkNode?.let {
                                    BookmarkItem.Bookmark(it.url!!, it.title ?: "", it.url!!, it.guid, it.position)
                                }
                                val folder =
                                    bookmarkNode
                                        ?.parentGuid
                                        ?.let { bookmarksStorage.getBookmark(it).getOrNull() }
                                        ?.let {
                                            BookmarkItem.Folder(
                                                guid = it.guid,
                                                title = resolveFolderTitle(it),
                                                position = it.position,
                                            )
                                        }

                                BookmarkToEditLoaded(bookmark = bookmark!!, folder = folder!!)
                            }
                            .getOrNull()
                            ?.also {
                                store.dispatch(it)
                            }
                    }
                }
            }

            is BookmarkClicked -> {
                if (preReductionState.selectedItems.isNotEmpty()) {
                    store.tryDispatchReceivedRecursiveCountUpdate()
                    return
                }

                fenixBrowserUseCases.loadUrlOrSearch(
                    searchTermOrURL = action.item.url,
                    newTab = openBookmarksInNewTab,
                    private = getBrowsingMode().isPrivate,
                    flags = EngineSession.LoadUrlFlags.select(EngineSession.LoadUrlFlags.ALLOW_JAVASCRIPT_URL),
                )
                navigateToBrowser()
            }

            is FolderClicked -> {
                if (preReductionState.selectedItems.isNotEmpty()) {
                    store.tryDispatchReceivedRecursiveCountUpdate()
                    return
                }
                store.tryDispatchLoadFor(action.item.guid)
            }
            is BookmarkLongClicked,
            is FolderLongClicked -> {
                store.tryDispatchReceivedRecursiveCountUpdate()
            }
            AddFolderClicked -> getNavController().navigate(BookmarksDestinations.ADD_FOLDER)
            CloseClicked -> exitBookmarks()
            SignIntoSyncClicked -> navigateToSignIntoSync()
            is EditBookmarkClicked -> getNavController().navigate(BookmarksDestinations.EDIT_BOOKMARK)
            BackClicked -> {
                when {
                    preReductionState.bookmarksAddFolderState != null &&
                        store.state.bookmarksAddFolderState == null -> {
                        lifecycleScope.launch {
                            val newFolderTitle = preReductionState.bookmarksAddFolderState.folderBeingAddedTitle
                            val parentGuid = preReductionState.bookmarksAddFolderState.parent.guid
                            if (newFolderTitle.isNotEmpty()) {
                                val guid =
                                    bookmarksStorage
                                        .addFolder(
                                            parentGuid = parentGuid,
                                            title = newFolderTitle,
                                        )
                                        .getOrElse {
                                            reportResultGlobally(BookmarksGlobalResultReport.AddFolderFailed)
                                            return@launch
                                        }

                                val position = bookmarksStorage.getBookmark(guid).getOrNull()?.position
                                val folder =
                                    BookmarkItem.Folder(
                                        guid = guid,
                                        title = newFolderTitle,
                                        position = position,
                                    )

                                preReductionState.createMovePairs()?.forEach {
                                    val result =
                                        bookmarksStorage.updateNode(
                                            it.first,
                                            it.second.copy(parentGuid = guid),
                                        )
                                    if (result.isFailure) {
                                        reportResultGlobally(BookmarksGlobalResultReport.SelectFolderFailed)
                                    }
                                }

                                store.dispatch(AddFolderAction.FolderCreated(folder))

                                if (preReductionState.bookmarksEditBookmarkState != null) {
                                    getNavController()
                                        .popBackStack(
                                            BookmarksDestinations.EDIT_BOOKMARK,
                                            inclusive = false,
                                        )
                                } else if (preReductionState.bookmarksSelectFolderState != null) {
                                    getNavController()
                                        .popBackStack(
                                            BookmarksDestinations.LIST,
                                            false,
                                        )
                                } else {
                                    getNavController().popBackStack()
                                }
                            } else {
                                getNavController().popBackStack()
                            }
                            store.tryDispatchLoadFor(preReductionState.currentFolder.guid)
                        }
                    }

                    preReductionState.bookmarksSelectFolderState != null -> {
                        getNavController().popBackStack()
                        preReductionState.bookmarksMultiselectMoveState?.also {
                            if (it.destination == preReductionState.currentFolder.guid) {
                                return@also
                            }
                            lifecycleScope.launch {
                                val successes =
                                    preReductionState.createMovePairs()?.mapNotNull { item ->
                                        bookmarksStorage.updateNode(item.first, item.second).takeIf { result ->
                                            result.isSuccess
                                        }
                                    }
                                if (successes.isNullOrEmpty()) {
                                    store.dispatch(SnackbarAction.SelectFolderFailed)
                                }
                                store.tryDispatchLoadFor(preReductionState.currentFolder.guid)
                            }
                        }
                    }

                    preReductionState.bookmarksEditFolderState != null -> {
                        val editState = preReductionState.bookmarksEditFolderState
                        getNavController().popBackStack()
                        lifecycleScope.launch {
                            preReductionState.createBookmarkInfo()?.also {
                                val result = bookmarksStorage.updateNode(editState.folder.guid, it)
                                if (result.isFailure) {
                                    reportResultGlobally(BookmarksGlobalResultReport.EditFolderFailed)
                                }
                            }
                            store.tryDispatchLoadFor(preReductionState.currentFolder.guid)
                        }
                    }

                    preReductionState.bookmarksEditBookmarkState != null -> {
                        val popped = getNavController().popBackStack()
                        lifecycleScope.launch {
                            preReductionState.createBookmarkInfo()?.also {
                                val success =
                                    editBookmarkUseCase(
                                        guid = preReductionState.bookmarksEditBookmarkState.bookmark.guid,
                                        info = it,
                                        edited = preReductionState.bookmarksEditBookmarkState.edited,
                                    )
                                if (!success) {
                                    reportResultGlobally(BookmarksGlobalResultReport.EditBookmarkFailed)
                                }
                            }
                            store.tryDispatchLoadFor(preReductionState.currentFolder.guid)
                            if (!popped) {
                                exitBookmarks()
                            }
                        }
                    }
                    preReductionState.selectedItems.isNotEmpty() -> {
                    }
                    preReductionState.currentFolder.guid.isEmpty() -> {
                        exitBookmarks()
                    }
                    preReductionState.currentFolder.guid != BookmarkRoot.Mobile.id -> {
                        lifecycleScope.launch {
                            val parentFolderGuid =
                                bookmarksStorage
                                    .getBookmark(preReductionState.currentFolder.guid)
                                    .getOrNull()
                                    ?.parentGuid ?: BookmarkRoot.Mobile.id
                            store.tryDispatchLoadFor(parentFolderGuid)
                        }
                    }

                    else -> {
                        if (!getNavController().popBackStack()) {
                            exitBookmarks()
                        }
                    }
                }
            }

            EditBookmarkAction.FolderClicked -> {
                getNavController().navigate(BookmarksDestinations.SELECT_FOLDER)
            }

            EditBookmarkAction.DeleteClicked -> {
                handleEditDeleteClicked(preReductionState)
            }
            EditFolderAction.ParentFolderClicked,
            AddFolderAction.ParentFolderClicked -> {
                getNavController().navigate(BookmarksDestinations.SELECT_FOLDER)
            }
            SelectFolderAction.ViewAppeared -> {
                if (preReductionState.bookmarksSelectFolderState?.folders.isNullOrEmpty()) {
                    store.tryDispatchLoadSelectableFolders()
                }
            }
            is SelectFolderAction.ChevronClicked -> {
                if (action.folder.expansionState is SelectFolderExpansionState.Closed) {
                    store.tryDispatchAdditionalSelectableFolders(action.folder)
                }
            }
            is BookmarksListMenuAction -> action.handleSideEffects(store, preReductionState)

            is DeletionDialogAction.DeleteTapped -> {
                lifecycleScope.launch {
                    preReductionState.bookmarksDeletionDialogState.guidsToDelete.forEach {
                        bookmarksStorage.deleteNode(it)
                    }
                }

                if (preReductionState.bookmarksEditFolderState != null) {
                    getNavController().popBackStack()
                }
            }
            OpenTabsConfirmationDialogAction.ConfirmTapped ->
                lifecycleScope.launch {
                    val dialog = preReductionState.openTabsConfirmationDialog
                    if (dialog is OpenTabsConfirmationDialog.Presenting) {
                        bookmarksStorage.getTree(dialog.guidToOpen).getOrNull()?.also {
                            it.children
                                ?.mapNotNull { it.url }
                                ?.forEach { url ->
                                    addNewTabUseCase(
                                        url = url,
                                        private = dialog.isPrivate,
                                    )
                                }
                            showTabsTray(dialog.isPrivate)
                        }
                    }
                }
            is FirstSyncCompleted -> {
                store.tryDispatchLoadFor(preReductionState.currentFolder.guid)
            }
            is SelectFolderAction.SortMenu ->
                lifecycleScope.launch {
                    store.tryDispatchLoadSelectableFolders()
                    saveBookmarkSortOrder(store.state.sortOrder)
                }
            is SelectFolderAction.SearchQueryUpdated -> {
                lifecycleScope.launch {
                    val state = store.state.bookmarksSelectFolderState
                    val filteredFolders =
                        state?.folders?.filter {
                            it.title.startsWith(
                                state.searchQuery,
                                ignoreCase = true,
                            )
                        }
                    filteredFolders?.let {
                        store.dispatch(SelectFolderAction.FilteredFoldersLoaded(it))
                    }
                }
            }
            is ImportAction.ImportFileClicked -> {
                navigateToImportDialog()
            }
            ExportBookmarksClicked -> exportBookmarks()
            is ImportAction.ImportFailed -> {
                store.dispatch(SnackbarAction.ImportFailed)
            }
            is SearchAction.SearchQueryChanged -> {
                searchJob?.cancel()
                searchJob = lifecycleScope.launch {
                    if (action.query.isEmpty()) {
                        store.dispatch(SearchAction.ReceivedSearchResults(listOf()))
                    } else {
                        delay(SEARCH_DELAY_MS)
                        val searchResults =
                            bookmarksStorage
                                .searchBookmarks(
                                    query = action.query,
                                    limit = SEARCH_LIMIT,
                                )
                                .getOrNull()
                        val bookmarkItems =
                            searchResults?.mapNotNull {
                                Result.runCatching { it.toBookmarkItem() }.getOrNull()
                            } ?: listOf()

                        ensureActive()

                        store.dispatch(SearchAction.ReceivedSearchResults(bookmarkItems))
                    }
                }
            }
            is SearchAction.SearchDismissed -> {
                searchJob?.cancel()
                store.tryDispatchLoadFor(preReductionState.currentFolder.guid)
            }

            ImportAction.ImportStarted,
            ImportAction.ImportCancelled,
            SearchAction.SearchClicked,
            is SearchAction.ReceivedSearchResults,
            RootOverflowMenuClicked,
            RootOverflowMenuDismissed,
            SelectFolderAction.SearchClicked,
            SelectFolderAction.SearchDismissed,
            is BookmarkToEditLoaded,
            SnackbarAction.SelectFolderFailed,
            is OpenTabsConfirmationDialogAction.Present,
            OpenTabsConfirmationDialogAction.CancelTapped,
            DeletionDialogAction.CancelTapped,
            is RecursiveSelectionCountLoaded,
            is DeletionDialogAction.CountLoaded,
            is EditBookmarkAction.TitleChanged,
            is EditBookmarkAction.URLChanged,
            is BookmarksLoaded,
            is EditFolderAction.TitleChanged,
            is AddFolderAction.FolderCreated,
            is AddFolderAction.TitleChanged,
            is SelectFolderAction.FoldersLoaded,
            is SelectFolderAction.FilteredFoldersLoaded,
            is SelectFolderAction.ExpandedFolderLoaded,
            is SelectFolderAction.ItemClicked,
            EditFolderAction.DeleteClicked,
            is ReceivedSyncSignInUpdate,
            PrivateBrowsingAuthorized,
            SnackbarAction.Dismissed,
            SnackbarAction.ImportFailed -> Unit

            is ImportAction.ImportSucceeded -> store.tryDispatchLoadFor(BookmarkRoot.Mobile.id)

            is DragReorderItem -> {
                lifecycleScope.launch {
                    val parentGuid = preReductionState.currentFolder.guid
                    val editable =
                        store.state.bookmarkItems.filterNot { it is BookmarkItem.Folder && it.isDesktopFolder }
                    editable.forEachIndexed { idx, item ->
                        bookmarksStorage.updateNode(
                            guid = item.guid,
                            info =
                                BookmarkInfo(
                                    parentGuid = parentGuid,
                                    position = idx.toUInt(),
                                    title = item.title,
                                    url = (item as? BookmarkItem.Bookmark)?.url,
                                ),
                        )
                    }
                    if (preReductionState.sortOrder !is BookmarksListSortOrder.Positional) {
                        saveBookmarkSortOrder(BookmarksListSortOrder.Positional)
                    }
                    store.tryDispatchLoadFor(parentGuid)
                }
            }

            is DragMoveIntoFolder -> {
                val moved = preReductionState.bookmarkItems.firstOrNull { it.guid == action.itemGuid }
                val targetFolder =
                    preReductionState.bookmarkItems.firstOrNull {
                        it.guid == action.targetFolderGuid && it is BookmarkItem.Folder && !it.isDesktopFolder
                    }
                val canMove =
                    moved != null &&
                        targetFolder != null &&
                        !(moved is BookmarkItem.Folder && moved.isDesktopFolder) &&
                        action.itemGuid != action.targetFolderGuid
                if (canMove) {
                    lifecycleScope.launch {
                        bookmarksStorage.updateNode(
                            guid = moved.guid,
                            info =
                                BookmarkInfo(
                                    parentGuid = action.targetFolderGuid,
                                    position = null,
                                    title = moved.title,
                                    url = (moved as? BookmarkItem.Bookmark)?.url,
                                ),
                        )
                        store.tryDispatchLoadFor(preReductionState.currentFolder.guid)
                    }
                }
            }
        }
    }

    private fun Store<BookmarksState, BookmarksAction>.tryDispatchLoadSelectableFolders() = lifecycleScope.launch {
        val sortOrder = state.sortOrder
        Result.runCatching {
                if (!bookmarksStorage.hasDesktopBookmarks()) {
                    listOf(
                        loadAsSelectableFolder(
                            guid = BookmarkRoot.Mobile.id,
                            indentation = 0,
                            shouldOpen = false,
                            sortOrder = sortOrder,
                        )!!
                    )
                } else {
                    val rootNode = bookmarksStorage.getTree(BookmarkRoot.Root.id).getOrNull()!!
                    val (mobileRootNodes, desktopRootNodes) =
                        rootNode.children!!.partition { it.guid == BookmarkRoot.Mobile.id }
                    val mobileNode = mobileRootNodes.first()

                    (listOf(mobileNode, rootNode) + desktopRootNodes).mapNotNull { item ->
                        loadAsSelectableFolder(
                            guid = item.guid,
                            indentation = 0,
                            shouldOpen = false,
                            sortOrder = sortOrder,
                        )
                    }
                }
            }
            .onSuccess { folders ->
                dispatch(SelectFolderAction.FoldersLoaded(folders))
            }
    }

    private fun Store<BookmarksState, BookmarksAction>.tryDispatchAdditionalSelectableFolders(
        folder: SelectFolderItem
    ) = lifecycleScope.launch {
        loadAsSelectableFolder(
                guid = folder.guid,
                indentation = folder.indentation,
                shouldOpen = true,
                sortOrder = state.sortOrder,
            )
            ?.let {
                dispatch(SelectFolderAction.ExpandedFolderLoaded(it))
            }
    }

    private suspend fun loadAsSelectableFolder(
        guid: String,
        indentation: Int,
        shouldOpen: Boolean,
        sortOrder: BookmarksListSortOrder,
    ): SelectFolderItem? =
        Result.runCatching {
                val loadedNode = bookmarksStorage.getTree(guid).getOrNull()!!
                if (loadedNode.type != BookmarkNodeType.FOLDER) return null
                val comparator =
                    Comparator<SelectFolderItem> { left, right ->
                        sortOrder.comparator.compare(left.folder, right.folder)
                    }
                SelectFolderItem(
                    indentation = indentation,
                    folder =
                        BookmarkItem.Folder(
                            title = resolveFolderTitle(loadedNode),
                            guid = loadedNode.guid,
                            position = loadedNode.position,
                            dateAdded = loadedNode.dateAdded,
                        ),
                    expansionState =
                        when {
                            shouldOpen ->
                                SelectFolderExpansionState.Open(
                                    children =
                                        loadedNode.children
                                            .orEmpty()
                                            .filter { it.type == BookmarkNodeType.FOLDER }
                                            .mapNotNull { node ->
                                                loadAsSelectableFolder(
                                                    guid = node.guid,
                                                    indentation = indentation + 1,
                                                    shouldOpen = false,
                                                    sortOrder = sortOrder,
                                                )
                                            }
                                            .sortedWith(comparator)
                                )
                            (loadedNode.children?.any { it.type == BookmarkNodeType.FOLDER } == true) -> {
                                SelectFolderExpansionState.Closed
                            }
                            else -> SelectFolderExpansionState.None
                        },
                )
            }
            .getOrNull()

    private fun Store<BookmarksState, BookmarksAction>.tryDispatchLoadFor(guid: String) = lifecycleScope.launch {
        bookmarksStorage.getTree(guid).getOrNull()?.let { rootNode ->
            ensureActive()

            val folder =
                BookmarkItem.Folder(
                    guid = guid,
                    title = resolveFolderTitle(rootNode),
                    position = rootNode.position,
                )

            val items =
                when (guid) {
                    BookmarkRoot.Root.id -> {
                        rootNode
                            .copy(
                                children =
                                    rootNode.children
                                        ?.filterNot { it.guid == BookmarkRoot.Mobile.id }
                                        ?.map { it.copy(title = resolveFolderTitle(it)) }
                            )
                            .childItems()
                    }
                    BookmarkRoot.Mobile.id -> {
                        if (bookmarksStorage.hasDesktopBookmarks()) {
                            val desktopNode =
                                bookmarksStorage.getTree(BookmarkRoot.Root.id).getOrNull()?.let {
                                    it.copy(title = resolveFolderTitle(it))
                                }

                            val mobileRoot =
                                rootNode.copy(children = listOfNotNull(desktopNode) + rootNode.children.orEmpty())
                            mobileRoot.childItems()
                        } else {
                            rootNode.childItems()
                        }
                    }
                    else -> rootNode.childItems()
                }

            dispatch(
                BookmarksLoaded(
                    folder = folder,
                    bookmarkItems = items,
                )
            )
        }
    }

    private fun Store<BookmarksState, BookmarksAction>.tryDispatchReceivedRecursiveCountUpdate() {
        lifecycleScope.launch {
            val count = bookmarksStorage.countBookmarksInTrees(state.selectedItems.map { it.guid })
            dispatch(RecursiveSelectionCountLoaded(count.toInt()))
        }
    }

    private suspend fun BookmarkNode.childItems(): List<BookmarkItem> =
        this.children?.mapNotNull { node ->
            Result.runCatching { node.toBookmarkItem() }.getOrNull()
        } ?: listOf()

    private suspend fun BookmarkNode.toBookmarkItem(): BookmarkItem? =
        when (this.type) {
            BookmarkNodeType.ITEM ->
                BookmarkItem.Bookmark(
                    url = url!!,
                    title = title ?: url ?: "",
                    previewImageUrl = url!!,
                    guid = guid,
                    position = position,
                    dateAdded = dateAdded,
                )
            BookmarkNodeType.FOLDER ->
                BookmarkItem.Folder(
                    title = title ?: "",
                    guid = guid,
                    position = position,
                    dateAdded = dateAdded,
                    nestedItemCount = bookmarksStorage.countBookmarksInTrees(listOf(guid)).toInt(),
                )
            BookmarkNodeType.SEPARATOR -> null
        }

    private suspend fun openSelectedInTabs(
        preReductionState: BookmarksState,
        isPrivate: Boolean,
    ) {
        preReductionState.selectedItems.forEach { item ->
            when (item) {
                is BookmarkItem.Bookmark -> {
                    addNewTabUseCase(item.url, private = isPrivate)
                }
                is BookmarkItem.Folder -> {
                    bookmarksStorage
                        .getTree(
                            guid = item.guid,
                            recursive = true,
                        )
                        .getOrNull()
                        ?.collectUrlsRecursive()
                        ?.forEach {
                            addNewTabUseCase(url = it, private = isPrivate)
                        }
                }
            }
        }
    }

    private fun BookmarkNode.collectUrlsRecursive(): List<String> {
        val urls = mutableListOf<String>()

        this.children?.forEach { node ->
            when (node.type) {
                BookmarkNodeType.ITEM -> node.url?.let { value -> urls.add(value) }
                BookmarkNodeType.FOLDER -> {
                    urls.addAll(node.collectUrlsRecursive())
                }
                BookmarkNodeType.SEPARATOR -> Unit
            }
        }

        return urls
    }

    @Suppress("LongMethod")
    private fun BookmarksListMenuAction.handleSideEffects(
        store: Store<BookmarksState, BookmarksAction>,
        preReductionState: BookmarksState,
    ) {
        when (this) {
            is BookmarksListMenuAction.Bookmark.EditClicked -> {
                getNavController().navigate(BookmarksDestinations.EDIT_BOOKMARK)
            }

            is BookmarksListMenuAction.Bookmark.ShareClicked -> {
                shareBookmarks(listOf(bookmark))
            }

            is BookmarksListMenuAction.Bookmark.OpenInNormalTabClicked -> {
                addNewTabUseCase(url = bookmark.url, private = false)
                showTabsTray(false)
            }

            is BookmarksListMenuAction.Bookmark.OpenInPrivateTabClicked -> {
                addNewTabUseCase(url = bookmark.url, private = true)
                showTabsTray(true)
            }

            is BookmarksListMenuAction.Folder.EditClicked -> {
                getNavController().navigate(BookmarksDestinations.EDIT_FOLDER)
            }

            is BookmarksListMenuAction.Folder.OpenAllInNormalTabClicked -> {
                handleOpenAllInTabs(folder = folder, isPrivate = false, store = store)
            }

            is BookmarksListMenuAction.Folder.OpenAllInPrivateTabClicked -> {
                handleOpenAllInTabs(folder = folder, isPrivate = true, store = store)
            }

            BookmarksListMenuAction.MultiSelect.EditClicked -> {
                getNavController().navigate(BookmarksDestinations.EDIT_BOOKMARK)
            }

            is BookmarksListMenuAction.Bookmark.MoveClicked,
            is BookmarksListMenuAction.Folder.MoveClicked,
            BookmarksListMenuAction.MultiSelect.MoveClicked -> {
                getNavController().navigate(BookmarksDestinations.SELECT_FOLDER)
            }

            BookmarksListMenuAction.MultiSelect.OpenInNormalTabsClicked ->
                lifecycleScope.launch {
                    openSelectedInTabs(preReductionState, isPrivate = false)
                    showTabsTray(false)
                }

            BookmarksListMenuAction.MultiSelect.OpenInPrivateTabsClicked ->
                lifecycleScope.launch {
                    openSelectedInTabs(preReductionState, isPrivate = true)
                    showTabsTray(true)
                }

            BookmarksListMenuAction.MultiSelect.ShareClicked -> {
                val selectedItems = preReductionState.selectedItems.filterIsInstance<BookmarkItem.Bookmark>()
                shareBookmarks(selectedItems)
            }
            is BookmarksListMenuAction.SortMenu ->
                lifecycleScope.launch {
                    saveBookmarkSortOrder(store.state.sortOrder)
                }
            is BookmarksListMenuAction.SelectAll -> store.tryDispatchReceivedRecursiveCountUpdate()
            is BookmarksListMenuAction.Bookmark.DeleteClicked -> {
                handleDeleteBookmark(bookmark)
            }
            is BookmarksListMenuAction.MultiSelect.DeleteClicked,
            is BookmarksListMenuAction.Folder.DeleteClicked,
            is BookmarksListMenuAction.Folder.SelectClicked,
            is BookmarksListMenuAction.Bookmark.SelectClicked -> Unit
        }
    }

    private fun handleDeleteBookmark(bookmark: BookmarkItem.Bookmark) {
        lifecycleScope.launch {
            bookmarksStorage.deleteNode(bookmark.guid)
        }
    }

    private fun handleOpenAllInTabs(
        folder: BookmarkItem.Folder,
        isPrivate: Boolean,
        store: Store<BookmarksState, BookmarksAction>,
    ) {
        lifecycleScope.launch {
            bookmarksStorage.getTree(folder.guid).getOrNull()?.also { tree ->
                val count = tree.children?.count() ?: 0
                if (count >= WARN_OPEN_ALL_SIZE) {
                    store.dispatch(OpenTabsConfirmationDialogAction.Present(folder.guid, count, isPrivate))
                    return@launch
                }
                tree.children
                    ?.mapNotNull { it.url }
                    ?.forEach { url ->
                        addNewTabUseCase(url = url, private = isPrivate)
                    }
                showTabsTray(isPrivate)
            }
        }
    }

    private fun handleEditDeleteClicked(preReductionState: BookmarksState) {
        val guidToDelete = preReductionState.bookmarksEditBookmarkState?.bookmark?.guid

        lifecycleScope.launch {
            guidToDelete?.let { guid ->
                bookmarksStorage.deleteNode(guid)
            }

            if (!getNavController().popBackStack()) {
                exitBookmarks()
            }
        }
    }
}

private suspend fun BookmarksStorage.hasDesktopBookmarks(): Boolean {
    return countBookmarksInTrees(listOf(BookmarkRoot.Menu.id, BookmarkRoot.Toolbar.id, BookmarkRoot.Unfiled.id)) > 0u
}

private fun BookmarksState.createMovePairs(): List<Pair<String, BookmarkInfo>>? {
    val moveState = bookmarksMultiselectMoveState ?: return null

    return moveState.guidsToMove.mapNotNull { guid ->
        val bookmarkItem = bookmarkItems.firstOrNull { it.guid == guid } ?: return@mapNotNull null

        guid to
            BookmarkInfo(
                moveState.destination,
                null,
                bookmarkItem.title,
                if (bookmarkItem is BookmarkItem.Bookmark) bookmarkItem.url else null,
            )
    }
}

private fun BookmarksState.createBookmarkInfo() =
    when {
        bookmarksEditFolderState != null ->
            bookmarksEditFolderState.let { state ->
                BookmarkInfo(
                    parentGuid = state.parent.guid,
                    position = bookmarkItems.firstOrNull { it.guid == state.folder.guid }?.position,
                    title =
                        state.folder.title.ifEmpty {
                            bookmarkItems.firstOrNull { it.guid == state.folder.guid }?.title
                        },
                    url = null,
                )
            }
        bookmarksEditBookmarkState != null ->
            bookmarksEditBookmarkState.let { state ->
                BookmarkInfo(
                    parentGuid = state.folder.guid,
                    position = bookmarkItems.firstOrNull { it.guid == state.bookmark.guid }?.position,
                    title =
                        state.bookmark.title.ifEmpty {
                            bookmarkItems.firstOrNull { it.guid == state.bookmark.guid }?.title
                        },
                    url = state.bookmark.url,
                )
            }
        else -> null
    }
