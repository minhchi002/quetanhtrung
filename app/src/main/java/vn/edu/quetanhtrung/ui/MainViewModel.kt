package vn.edu.quetanhtrung.ui

import android.app.Application
import android.content.Context
import android.net.Uri
import android.os.Environment
import android.os.SystemClock
import android.util.Log
import androidx.core.content.edit
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import vn.edu.quetanhtrung.data.CandidateHasher
import vn.edu.quetanhtrung.data.DuplicateGroup
import vn.edu.quetanhtrung.data.DuplicatePhotoMatcher
import vn.edu.quetanhtrung.data.PhotoItem
import vn.edu.quetanhtrung.data.PhotoRepository
import vn.edu.quetanhtrung.data.db.AppDatabase
import vn.edu.quetanhtrung.data.db.ScanHistoryEntity
import vn.edu.quetanhtrung.data.db.applyTo
import vn.edu.quetanhtrung.data.db.saveScanResults
import vn.edu.quetanhtrung.data.db.toPhotoEntities
import vn.edu.quetanhtrung.data.db.updateSavedGroups
import vn.edu.quetanhtrung.data.duplicateCount
import vn.edu.quetanhtrung.data.reclaimableBytes
import vn.edu.quetanhtrung.worker.PeriodicScanWorker
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext

sealed class UiState {
    data object Dashboard : UiState()

    /** [total] stays 0 until the photos to check are known. */
    data class Scanning(
        val current: Int = 0,
        val total: Int = 0,
        val fileName: String = "",
        val fileSize: Long = 0L
    ) : UiState()

    data object CleanupSuggestions : UiState()
    data object ScanHistory : UiState()
    data object Result : UiState()
}

/** Totals of the current duplicate groups, shown on the dashboard and cleanup screen. */
data class CleanupSummary(
    val count: Int = 0,
    val bytes: Long = 0L,
    val sampleUri: Uri? = null
)

/** Stored in preferences by ordinal. */
enum class DeletionMethod { ASK, TRASH, PERMANENT }

/** Which screen opened the result list, so Back returns there. */
enum class ResultOrigin { SCANNING, CLEANUP_SUGGESTIONS, SCAN_HISTORY }

/**
 * Photos waiting on a system confirmation dialog. This lives in the ViewModel, not in the Activity,
 * so the request survives the Activity being recreated while the dialog is on screen.
 */
data class PendingDeletion(
    val photos: List<PhotoItem>,
    val toTrash: Boolean,
    /** Android 10 only grants access for one photo; the delete has to run again afterwards. */
    val retryAfterConsent: Boolean
)

class MainViewModel(application: Application) : AndroidViewModel(application) {

    private val repository = PhotoRepository(application)
    private val hasher = CandidateHasher(application)
    private val database = AppDatabase.getDatabase(application)
    private val duplicateDao = database.duplicateDao()
    private val prefs = application.getSharedPreferences("quetanhtrung_prefs", Context.MODE_PRIVATE)
    private val periodicPrefs = application
        .getSharedPreferences("quetanhtrung_periodic_scan", Context.MODE_PRIVATE)
        .also { target ->
            // These settings used to live in "periodic_scan_preferences". Copy them once so an
            // install that already schedules background scans does not silently lose the schedule.
            val legacy = application.getSharedPreferences("periodic_scan_preferences", Context.MODE_PRIVATE)
            if (target.all.isEmpty() && legacy.all.isNotEmpty()) {
                target.edit {
                    putBoolean(KEY_PERIODIC_ENABLED, legacy.getBoolean(KEY_PERIODIC_ENABLED, false))
                    putInt(KEY_PERIODIC_DAYS, legacy.getInt(KEY_PERIODIC_DAYS, 7))
                }
            }
        }

    // Writes run outside viewModelScope so they still finish if the user leaves the app,
    // and the mutex keeps them in order.
    private val dbScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val dbMutex = Mutex()

    private val _uiState = MutableStateFlow<UiState>(UiState.Dashboard)
    val uiState: StateFlow<UiState> = _uiState.asStateFlow()

    private val _duplicateGroups = MutableStateFlow<List<DuplicateGroup>>(emptyList())
    val duplicateGroups: StateFlow<List<DuplicateGroup>> = _duplicateGroups.asStateFlow()

    private val _cleanupSummary = MutableStateFlow(CleanupSummary())
    val cleanupSummary: StateFlow<CleanupSummary> = _cleanupSummary.asStateFlow()

    val scanHistory: StateFlow<List<ScanHistoryEntity>> = database.scanHistoryDao()
        .getAllScanHistoryFlow()
        .stateIn(viewModelScope, SharingStarted.Lazily, emptyList())

    private val _totalDeviceStorage = MutableStateFlow(0L)
    val totalDeviceStorage: StateFlow<Long> = _totalDeviceStorage.asStateFlow()

    private val _usedDeviceStorage = MutableStateFlow(0L)
    val usedDeviceStorage: StateFlow<Long> = _usedDeviceStorage.asStateFlow()

    private val _isScanPaused = MutableStateFlow(false)
    val isScanPaused: StateFlow<Boolean> = _isScanPaused.asStateFlow()

    private val _deletionMethod = MutableStateFlow(
        DeletionMethod.entries.getOrElse(prefs.getInt(KEY_DELETION_METHOD, 0)) { DeletionMethod.ASK }
    )
    val deletionMethod: StateFlow<DeletionMethod> = _deletionMethod.asStateFlow()

    private val _darkTheme = MutableStateFlow(prefs.getBoolean(KEY_DARK_THEME, true))
    val darkTheme: StateFlow<Boolean> = _darkTheme.asStateFlow()

    private val _periodicScanEnabled = MutableStateFlow(periodicPrefs.getBoolean(KEY_PERIODIC_ENABLED, false))
    val periodicScanEnabled: StateFlow<Boolean> = _periodicScanEnabled.asStateFlow()

    private val _periodicScanDays = MutableStateFlow(periodicPrefs.getInt(KEY_PERIODIC_DAYS, 7))
    val periodicScanDays: StateFlow<Int> = _periodicScanDays.asStateFlow()

    // Deletion state that has to outlive the Activity. All of it is only touched from the main thread.
    /** Photos waiting on a system dialog, so a recreated Activity can still finish the request. */
    var pendingDeletion: PendingDeletion? = null

    /** All Files Access is offered once per session, not once per Activity instance. */
    var allFilesAccessOffered = false

    /** Days to apply when the notification permission result arrives. */
    var pendingPeriodicScanDays: Int? = null

    private val _isDeleting = MutableStateFlow(false)

    /** True while a batch delete runs, so the delete button can be disabled and a second tap ignored. */
    val isDeleting: StateFlow<Boolean> = _isDeleting.asStateFlow()

    private var scanJob: Job? = null

    // Set when the user scans or changes the selection, so the startup load does not overwrite it.
    @Volatile
    private var userChangedGroups = false

    // Bumped whenever the group list is replaced. Selection writes made for an older list are dropped.
    @Volatile
    private var groupsVersion = 0L

    private var resultOrigin = ResultOrigin.SCANNING
    private var historyOpenedFromCleanup = false

    init {
        syncPeriodicScanWork()
        viewModelScope.launch(Dispatchers.IO) {
            updateStorageMetrics()
            loadSavedGroups()
        }
    }

    /** Shows the groups from the last scan, minus photos that were deleted outside the app. */
    private suspend fun loadSavedGroups() {
        try {
            val devicePhotos = repository.loadPhotos().associateBy { it.id }
            dbMutex.withLock {
                if (userChangedGroups) return
                database.scanHistoryDao().pruneOldHistory()
                val savedPhotos = duplicateDao.getAllPhotos().groupBy { it.groupId }
                var changed = false
                val groups = duplicateDao.getAllGroups().mapNotNull { group ->
                    val saved = savedPhotos[group.groupId].orEmpty()
                    val photos = saved
                        .mapNotNull { entity -> devicePhotos[entity.id]?.let(entity::applyTo) }
                        .sortedWith(DuplicatePhotoMatcher.BEST_PHOTO_COMPARATOR)
                    if (photos.size < saved.size) changed = true
                    if (photos.size > 1) DuplicateGroup(group.groupId, group.representativeHash, photos) else null
                }
                if (userChangedGroups) return
                showGroups(groups)
                // An empty photo list usually means the permission was revoked; keep the saved data then.
                if (changed && devicePhotos.isNotEmpty()) database.updateSavedGroups(groups)
            }
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Could not load the saved scan result", e)
        }
    }

    private fun showGroups(groups: List<DuplicateGroup>) {
        _duplicateGroups.value = groups
        _cleanupSummary.value = CleanupSummary(
            count = groups.duplicateCount,
            bytes = groups.reclaimableBytes,
            sampleUri = groups.firstOrNull()?.photos?.firstOrNull()?.uri
        )
    }

    private fun updateStorageMetrics() {
        val dataDir = Environment.getDataDirectory()
        val total = dataDir.totalSpace
        if (total > 0) {
            _totalDeviceStorage.value = total
            _usedDeviceStorage.value = total - dataDir.freeSpace
        }
    }

    private fun refreshStorageMetrics() {
        viewModelScope.launch(Dispatchers.IO) { updateStorageMetrics() }
    }

    /** Runs a database write that should finish even if the screen is closed. */
    private fun persist(block: suspend () -> Unit): Job = dbScope.launch {
        dbMutex.withLock {
            try {
                block()
            } catch (e: CancellationException) {
                throw e
            } catch (e: Exception) {
                Log.w(TAG, "Database write failed", e)
            }
        }
    }

    fun startScanning() {
        userChangedGroups = true
        scanJob?.cancel()
        _isScanPaused.value = false
        _uiState.value = UiState.Scanning()

        scanJob = viewModelScope.launch {
            val (photos, cache) = withContext(Dispatchers.IO) {
                updateStorageMetrics()
                val photos = repository.loadPhotos()
                val cache = dbMutex.withLock {
                    try {
                        duplicateDao.getAllHashCache().associateBy { it.id }
                    } catch (e: Exception) {
                        Log.w(TAG, "Could not read the hash cache", e)
                        emptyMap()
                    }
                }
                photos to cache
            }
            val candidates = withContext(Dispatchers.Default) {
                DuplicatePhotoMatcher.findCandidatesBySize(photos)
            }
            _uiState.value = UiState.Scanning(total = candidates.size)

            val progressLock = Any()
            var lastProgressAt = 0L
            val hashed = hasher.hashAll(
                candidates = candidates,
                cache = cache,
                workerCount = Runtime.getRuntime().availableProcessors().coerceIn(2, 8),
                awaitResume = ::awaitResume,
                onPhotoDone = { photo, done ->
                    synchronized(progressLock) {
                        val now = SystemClock.uptimeMillis()
                        val shown = _uiState.value as? UiState.Scanning
                        // Workers finish out of order; never move the counter backwards.
                        if (shown != null && done > shown.current &&
                            (now - lastProgressAt >= PROGRESS_INTERVAL_MS || done == candidates.size)
                        ) {
                            lastProgressAt = now
                            _uiState.compareAndSet(shown, UiState.Scanning(done, candidates.size, photo.fileName, photo.size))
                        }
                    }
                }
            )

            awaitResume()
            val groups = withContext(Dispatchers.Default) {
                DuplicatePhotoMatcher.groupDuplicates(hashed.photos)
            }
            awaitResume()

            groupsVersion++
            // Saved before the result screen opens, so closing the app right away keeps this scan.
            persist { database.saveScanResults(groups, hashed.newCacheEntries) }.join()

            showGroups(groups)
            resultOrigin = ResultOrigin.SCANNING
            _uiState.value = UiState.Result
        }
    }

    private suspend fun awaitResume() {
        _isScanPaused.first { !it }
    }

    fun pauseScanning() {
        _isScanPaused.value = true
    }

    fun resumeScanning() {
        _isScanPaused.value = false
    }

    fun cancelScanning() {
        scanJob?.cancel()
        resetToDashboard()
    }

    fun togglePhotoSelection(photoId: Long) {
        val photo = _duplicateGroups.value.firstNotNullOfOrNull { group -> group.photos.find { it.id == photoId } }
            ?: return
        val selected = !photo.isSelectedForDeletion
        replaceGroups { group ->
            if (group.photos.none { it.id == photoId }) {
                group
            } else {
                group.copy(photos = group.photos.map { if (it.id == photoId) it.copy(isSelectedForDeletion = selected) else it })
            }
        }
        val version = groupsVersion
        persist { if (version == groupsVersion) duplicateDao.updatePhotoSelection(photoId, selected) }
    }

    /** [selectDuplicates] true selects every photo except the best one, false clears the group. */
    fun toggleGroupSelection(groupId: String, selectDuplicates: Boolean) = updateSelection { group ->
        if (group.groupId == groupId) group.select { index -> selectDuplicates && index > 0 } else group
    }

    fun selectAllDuplicates(keepBest: Boolean) = updateSelection { group ->
        group.select { index -> !keepBest || index > 0 }
    }

    fun deselectAllPhotos() = updateSelection { group -> group.select { false } }

    // Unchanged groups and photos keep their instances, so the list only redraws what changed.
    private fun DuplicateGroup.select(isSelected: (index: Int) -> Boolean): DuplicateGroup {
        if (photos.withIndex().all { (index, photo) -> photo.isSelectedForDeletion == isSelected(index) }) return this
        return copy(photos = photos.mapIndexed { index, photo ->
            val selected = isSelected(index)
            if (photo.isSelectedForDeletion == selected) photo else photo.copy(isSelectedForDeletion = selected)
        })
    }

    private fun updateSelection(transform: (DuplicateGroup) -> DuplicateGroup) {
        val updated = replaceGroups(transform)
        val version = groupsVersion
        persist { if (version == groupsVersion) duplicateDao.insertPhotos(updated.toPhotoEntities()) }
    }

    private fun replaceGroups(transform: (DuplicateGroup) -> DuplicateGroup): List<DuplicateGroup> {
        userChangedGroups = true
        val updated = _duplicateGroups.value.map(transform)
        _duplicateGroups.value = updated
        return updated
    }

    fun photosByIds(ids: Collection<Long>): List<PhotoItem> {
        val wanted = ids.toSet()
        return _duplicateGroups.value.flatMap { it.photos }.filter { it.id in wanted }
    }

    fun removeDeletedPhotos(deletedIds: Set<Long>) {
        userChangedGroups = true
        groupsVersion++
        val remaining = _duplicateGroups.value.mapNotNull { group ->
            val photos = group.photos.filter { it.id !in deletedIds }
            if (photos.size > 1) group.copy(photos = photos) else null
        }
        showGroups(remaining)
        persist {
            // SQLite limits how many values one IN (...) list can hold.
            deletedIds.chunked(500).forEach { duplicateDao.deleteHashCacheByIds(it) }
            database.updateSavedGroups(remaining)
        }
        refreshStorageMetrics()
    }

    /**
     * Marks the start of a batch delete. Returns false when one is already running, which is how a
     * second tap on the delete button is ignored instead of starting a parallel delete.
     */
    fun beginDeleting(): Boolean = _isDeleting.compareAndSet(expect = false, update = true)

    fun endDeleting() {
        _isDeleting.value = false
    }

    fun setDeletionMethod(method: DeletionMethod) {
        _deletionMethod.value = method
        prefs.edit { putInt(KEY_DELETION_METHOD, method.ordinal) }
    }

    fun setDarkTheme(dark: Boolean) {
        _darkTheme.value = dark
        prefs.edit { putBoolean(KEY_DARK_THEME, dark) }
    }

    fun setPeriodicScan(enabled: Boolean, days: Int) {
        _periodicScanEnabled.value = enabled
        _periodicScanDays.value = days
        periodicPrefs.edit {
            putBoolean(KEY_PERIODIC_ENABLED, enabled)
            putInt(KEY_PERIODIC_DAYS, days)
        }
        syncPeriodicScanWork()
    }

    private fun syncPeriodicScanWork() {
        if (_periodicScanEnabled.value) {
            PeriodicScanWorker.schedule(getApplication(), _periodicScanDays.value.toLong())
        } else {
            PeriodicScanWorker.cancel(getApplication())
        }
    }

    fun resetToDashboard() {
        resultOrigin = ResultOrigin.SCANNING
        _uiState.value = UiState.Dashboard
        refreshStorageMetrics()
    }

    /** Returns false when there are no groups to show. */
    fun openExistingResults(origin: ResultOrigin): Boolean {
        if (_duplicateGroups.value.isEmpty()) return false
        resultOrigin = origin
        _uiState.value = UiState.Result
        return true
    }

    fun handleResultBack() {
        when (resultOrigin) {
            ResultOrigin.CLEANUP_SUGGESTIONS -> navigateToCleanupSuggestions()
            ResultOrigin.SCAN_HISTORY -> _uiState.value = UiState.ScanHistory
            ResultOrigin.SCANNING -> resetToDashboard()
        }
    }

    fun navigateToCleanupSuggestions() {
        _uiState.value = UiState.CleanupSuggestions
    }

    /** Opened from the periodic scan notification. Ignored while a scan is running. */
    fun openCleanupSuggestionsFromNotification() {
        if (_uiState.value !is UiState.Scanning) navigateToCleanupSuggestions()
    }

    fun navigateToScanHistory(fromCleanupSuggestions: Boolean) {
        historyOpenedFromCleanup = fromCleanupSuggestions
        _uiState.value = UiState.ScanHistory
    }

    fun handleScanHistoryBack() {
        if (historyOpenedFromCleanup) {
            historyOpenedFromCleanup = false
            navigateToCleanupSuggestions()
        } else {
            resetToDashboard()
        }
    }

    private companion object {
        const val TAG = "MainViewModel"
        const val PROGRESS_INTERVAL_MS = 60L
        const val KEY_DELETION_METHOD = "preferred_deletion_method"
        const val KEY_DARK_THEME = "dark_theme"
        const val KEY_PERIODIC_ENABLED = "enabled"
        const val KEY_PERIODIC_DAYS = "interval_days"
    }
}
