package vn.edu.quetanhtrung

import android.Manifest
import android.app.RecoverableSecurityException
import android.content.ActivityNotFoundException
import android.content.ContentValues
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Color
import android.net.Uri
import android.os.Build
import android.os.Bundle
import android.os.Environment
import android.provider.MediaStore
import android.provider.Settings
import android.util.Log
import android.widget.Toast
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.IntentSenderRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.annotation.RequiresApi
import androidx.compose.animation.Crossfade
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.app.ActivityCompat
import androidx.core.content.ContextCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.lifecycleScope
import coil.Coil
import coil.ImageLoader
import coil.memory.MemoryCache
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import vn.edu.quetanhtrung.data.PhotoItem
import vn.edu.quetanhtrung.ui.MainViewModel
import vn.edu.quetanhtrung.ui.PendingDeletion
import vn.edu.quetanhtrung.ui.ResultOrigin
import vn.edu.quetanhtrung.ui.UiState
import vn.edu.quetanhtrung.ui.components.AppButton
import vn.edu.quetanhtrung.ui.components.AppDialog
import vn.edu.quetanhtrung.ui.components.ButtonKind
import vn.edu.quetanhtrung.ui.screens.CleanupSuggestionsScreen
import vn.edu.quetanhtrung.ui.screens.DashboardScreen
import vn.edu.quetanhtrung.ui.screens.ResultScreen
import vn.edu.quetanhtrung.ui.screens.ScanHistoryScreen
import vn.edu.quetanhtrung.ui.screens.ScanningScreen
import vn.edu.quetanhtrung.ui.theme.QuetAnhTrungTheme
import java.io.File

class MainActivity : ComponentActivity() {

    private val viewModel: MainViewModel by viewModels()

    private val deleteRequestLauncher = registerForActivityResult(
        ActivityResultContracts.StartIntentSenderForResult()
    ) { result ->
        // Read from the ViewModel: the Activity may have been recreated while the dialog was up.
        val pending = viewModel.pendingDeletion ?: return@registerForActivityResult
        viewModel.pendingDeletion = null
        if (result.resultCode != RESULT_OK) return@registerForActivityResult
        if (pending.retryAfterConsent) {
            deleteDirectly(pending.photos, pending.toTrash)
        } else {
            confirmSystemDeletion(pending)
        }
    }

    private val mediaPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) {
        when {
            MediaPermissions.isGranted(this) -> viewModel.startScanning()
            // The system stops showing the dialog after repeated denials; only Settings can grant it then.
            !ActivityCompat.shouldShowRequestPermissionRationale(this, MediaPermissions.required.first()) -> {
                Toast.makeText(this, getString(R.string.perm_photos_required), Toast.LENGTH_LONG).show()
                openSettings(Settings.ACTION_APPLICATION_DETAILS_SETTINGS) {
                    data = Uri.fromParts("package", packageName, null)
                }
            }
            else -> Toast.makeText(this, getString(R.string.perm_photos_start_scan), Toast.LENGTH_SHORT).show()
        }
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { granted ->
        // The scan runs either way; the permission only decides whether it can notify.
        viewModel.pendingPeriodicScanDays?.let { viewModel.setPeriodicScan(enabled = true, days = it) }
        viewModel.pendingPeriodicScanDays = null
        if (!granted) {
            Toast.makeText(this, getString(R.string.periodic_notification_hint), Toast.LENGTH_LONG).show()
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
                !shouldShowRequestPermissionRationale(Manifest.permission.POST_NOTIFICATIONS)
            ) {
                openSettings(Settings.ACTION_APP_NOTIFICATION_SETTINGS) {
                    putExtra(Settings.EXTRA_APP_PACKAGE, packageName)
                }
            }
        }
    }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setUpImageLoader()
        applySystemBarStyle(viewModel.darkTheme.value)
        if (savedInstanceState == null) handleIntent(intent)

        setContent {
            val darkTheme by viewModel.darkTheme.collectAsStateWithLifecycle()
            DisposableEffect(darkTheme) {
                applySystemBarStyle(darkTheme)
                onDispose {}
            }
            Crossfade(
                targetState = darkTheme,
                animationSpec = tween(durationMillis = 220, easing = FastOutSlowInEasing),
                label = "themeCrossfade"
            ) { isDark ->
                QuetAnhTrungTheme(darkTheme = isDark) {
                    MainApp(
                        viewModel = viewModel,
                        onStartScan = ::startScan,
                        onPeriodicScanChange = ::setPeriodicScan,
                        onDelete = ::deletePhotos,
                        onExit = ::finish
                    )
                }
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        setIntent(intent)
        handleIntent(intent)
    }

    private fun handleIntent(intent: Intent?) {
        if (intent?.getStringExtra(EXTRA_TARGET) == TARGET_CLEANUP_SUGGESTIONS) {
            viewModel.openCleanupSuggestionsFromNotification()
        }
    }

    /** Draws behind the system bars, with icons that follow the app theme rather than the system one. */
    private fun applySystemBarStyle(darkTheme: Boolean) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.auto(Color.TRANSPARENT, Color.TRANSPARENT) { darkTheme },
            navigationBarStyle = SystemBarStyle.auto(LIGHT_SCRIM, DARK_SCRIM) { darkTheme }
        )
    }

    private fun setUpImageLoader() {
        if (imageLoaderReady) return
        Coil.setImageLoader(
            ImageLoader.Builder(applicationContext)
                .memoryCache { MemoryCache.Builder(applicationContext).maxSizePercent(0.25).build() }
                .allowRgb565(true)
                .bitmapFactoryMaxParallelism(4)
                .build()
        )
        imageLoaderReady = true
    }

    private fun startScan() {
        if (MediaPermissions.isGranted(this)) {
            viewModel.startScanning()
        } else {
            mediaPermissionLauncher.launch(MediaPermissions.required)
        }
    }

    private fun setPeriodicScan(enabled: Boolean, days: Int) {
        val turningOn = enabled && !viewModel.periodicScanEnabled.value
        if (turningOn && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(this, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            viewModel.pendingPeriodicScanDays = days
            notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        } else {
            viewModel.setPeriodicScan(enabled, days)
        }
    }

    private fun deletePhotos(ids: List<Long>, toTrash: Boolean) {
        val photos = viewModel.photosByIds(ids)
        if (photos.isEmpty()) return
        val trash = toTrash && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R

        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R && !Environment.isExternalStorageManager()) {
            // All Files Access lets the app delete without a system dialog. It is offered once per
            // session; after that, or if it is declined, the system asks the user to confirm.
            if (!viewModel.allFilesAccessOffered) {
                viewModel.allFilesAccessOffered = true
                val opened = openSettings(Settings.ACTION_MANAGE_APP_ALL_FILES_ACCESS_PERMISSION) {
                    data = Uri.fromParts("package", packageName, null)
                }
                if (opened) {
                    Toast.makeText(
                        this,
                        getString(R.string.perm_manage_files_hint),
                        Toast.LENGTH_LONG
                    ).show()
                    return
                }
            }
            requestSystemDeletion(photos, trash)
            return
        }
        deleteDirectly(photos, trash)
    }

    /** Result of the deletes that can run without asking the user. */
    private class DirectDeleteOutcome(
        val deleted: Set<Long>,
        val needsConfirmation: List<PhotoItem>,
        /** Android 10: the exception whose dialog unlocks one photo before the rest are retried. */
        val consent: RecoverableSecurityException? = null,
        val retryFrom: List<PhotoItem> = emptyList()
    )

    /** Used with All Files Access, and on Android 10 and older. */
    private fun deleteDirectly(photos: List<PhotoItem>, toTrash: Boolean) {
        lifecycleScope.launch {
            // Ignore a second tap while a batch is still running. The check sits inside the coroutine
            // so the flag can never stay set if the scope was already cancelled.
            if (!viewModel.beginDeleting()) return@launch
            try {
                // Deleting a batch is one content resolver call per photo, so it must not block the UI.
                val outcome = withContext(Dispatchers.IO) { deleteBatchWithoutAsking(photos, toTrash) }

                if (outcome.deleted.isNotEmpty()) onPhotosDeleted(outcome.deleted, toTrash)

                val consent = outcome.consent
                if (consent != null) {
                    viewModel.pendingDeletion =
                        PendingDeletion(outcome.retryFrom, toTrash, retryAfterConsent = true)
                    deleteRequestLauncher.launch(
                        IntentSenderRequest.Builder(consent.userAction.actionIntent.intentSender).build()
                    )
                    return@launch
                }

                if (outcome.needsConfirmation.isNotEmpty() && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    requestSystemDeletion(outcome.needsConfirmation, toTrash)
                } else if (outcome.deleted.isEmpty()) {
                    showDeleteFailed()
                }
            } finally {
                viewModel.endDeleting()
            }
        }
    }

    /** Blocking half of [deleteDirectly]; only called from [Dispatchers.IO]. */
    private fun deleteBatchWithoutAsking(photos: List<PhotoItem>, toTrash: Boolean): DirectDeleteOutcome {
        val deleted = mutableSetOf<Long>()
        val needsConfirmation = mutableListOf<PhotoItem>()

        for ((index, photo) in photos.withIndex()) {
            try {
                if (deleteWithoutAsking(photo, toTrash)) {
                    deleted += photo.id
                } else if (toTrash) {
                    needsConfirmation += photo
                }
            } catch (e: SecurityException) {
                if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                    needsConfirmation += photo
                } else if (Build.VERSION.SDK_INT == Build.VERSION_CODES.Q && e is RecoverableSecurityException) {
                    // Android 10 asks about one photo at a time. This one and the rest are retried after it.
                    return DirectDeleteOutcome(
                        deleted = deleted,
                        needsConfirmation = needsConfirmation,
                        consent = e,
                        retryFrom = photos.subList(index, photos.size)
                    )
                } else {
                    Log.w(TAG, "No permission to delete ${photo.uri}", e)
                }
            } catch (e: RuntimeException) {
                Log.w(TAG, "Could not delete ${photo.uri}", e)
            }
        }

        return DirectDeleteOutcome(deleted, needsConfirmation)
    }

    /** Throws [SecurityException] when the app may not change the photo. */
    private fun deleteWithoutAsking(photo: PhotoItem, toTrash: Boolean): Boolean {
        if (toTrash && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            val values = ContentValues().apply { put(MediaStore.MediaColumns.IS_TRASHED, 1) }
            return contentResolver.update(photo.uri, values, null, null) > 0
        }
        if (contentResolver.delete(photo.uri, null, null) > 0) return true
        // MediaStore removed nothing; try the file itself.
        return photo.path.isNotEmpty() && File(photo.path).let { it.exists() && it.delete() }
    }

    @RequiresApi(Build.VERSION_CODES.R)
    private fun requestSystemDeletion(photos: List<PhotoItem>, toTrash: Boolean) {
        val uris = photos.map { it.uri }
        try {
            val request = if (toTrash) {
                MediaStore.createTrashRequest(contentResolver, uris, true)
            } else {
                MediaStore.createDeleteRequest(contentResolver, uris)
            }
            viewModel.pendingDeletion = PendingDeletion(photos, toTrash, retryAfterConsent = false)
            deleteRequestLauncher.launch(IntentSenderRequest.Builder(request.intentSender).build())
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not ask the system to delete photos", e)
            viewModel.pendingDeletion = null
            showDeleteFailed()
        }
    }

    /**
     * The system reports success even when it skipped a photo, so ask MediaStore which ids are
     * really gone before dropping them from the list. Trashed photos are hidden from this query too,
     * so one existence check covers both deleting and trashing.
     */
    private fun confirmSystemDeletion(pending: PendingDeletion) {
        lifecycleScope.launch {
            if (!viewModel.beginDeleting()) return@launch
            try {
                val ids = pending.photos.map { it.id }
                val remaining = withContext(Dispatchers.IO) { findRemainingIds(ids) }
                val deleted = if (remaining == null) {
                    // MediaStore could not be read; trust the system rather than block the user.
                    ids.toSet()
                } else {
                    ids.filterNot { it in remaining }.toSet()
                }
                if (deleted.isEmpty()) showDeleteFailed() else onPhotosDeleted(deleted, pending.toTrash)
            } finally {
                viewModel.endDeleting()
            }
        }
    }

    /** Ids that MediaStore still exposes, or null when the query itself failed. */
    private fun findRemainingIds(ids: Collection<Long>): Set<Long>? {
        if (ids.isEmpty()) return emptySet()
        val idColumn = MediaStore.Images.Media._ID
        val remaining = mutableSetOf<Long>()

        try {
            for (chunk in ids.chunked(MAX_SQL_IN_VALUES)) {
                // One query per chunk instead of one per photo.
                val selection = idColumn + " IN (" + chunk.joinToString(",") { "?" } + ")"
                val args = chunk.map { it.toString() }.toTypedArray()
                contentResolver.query(
                    MediaStore.Images.Media.EXTERNAL_CONTENT_URI,
                    arrayOf(idColumn),
                    selection,
                    args,
                    null
                )?.use { cursor ->
                    while (cursor.moveToNext()) remaining += cursor.getLong(0)
                }
            }
        } catch (e: RuntimeException) {
            Log.w(TAG, "Could not verify the deleted photos", e)
            return null
        }
        return remaining
    }

    private fun onPhotosDeleted(ids: Set<Long>, toTrash: Boolean) {
        viewModel.removeDeletedPhotos(ids)
        val message = if (toTrash) getString(R.string.trashed_photos_count, ids.size) else getString(R.string.deleted_photos_count, ids.size)
        Toast.makeText(this, message, Toast.LENGTH_SHORT).show()
    }

    private fun showDeleteFailed() {
        Toast.makeText(this, getString(R.string.delete_failed), Toast.LENGTH_SHORT).show()
    }

    /** Returns false when the device has no screen for [action]. */
    private fun openSettings(action: String, configure: Intent.() -> Unit = {}): Boolean =
        try {
            startActivity(Intent(action).apply(configure))
            true
        } catch (e: ActivityNotFoundException) {
            Log.w(TAG, "No settings screen for $action", e)
            false
        } catch (e: SecurityException) {
            Log.w(TAG, "Settings screen $action is not accessible", e)
            false
        }

    companion object {
        const val EXTRA_TARGET = "ACTION_TARGET"
        const val TARGET_CLEANUP_SUGGESTIONS = "CLEANUP_SUGGESTIONS"

        private const val TAG = "MainActivity"

        /** SQLite caps how many values one IN (...) list may hold. */
        private const val MAX_SQL_IN_VALUES = 500

        // The defaults of enableEdgeToEdge(), used behind three-button navigation.
        private val LIGHT_SCRIM = Color.argb(0xE6, 0xFF, 0xFF, 0xFF)
        private val DARK_SCRIM = Color.argb(0x80, 0x1B, 0x1B, 0x1B)

        // Set once per process: replacing the image loader would throw away its memory cache.
        private var imageLoaderReady = false
    }
}

@Composable
private fun MainApp(
    viewModel: MainViewModel,
    onStartScan: () -> Unit,
    onPeriodicScanChange: (enabled: Boolean, days: Int) -> Unit,
    onDelete: (ids: List<Long>, toTrash: Boolean) -> Unit,
    onExit: () -> Unit
) {
    val context = LocalContext.current
    val uiState by viewModel.uiState.collectAsStateWithLifecycle()
    var showExitDialog by rememberSaveable { mutableStateOf(false) }

    val openResults = { origin: ResultOrigin ->
        if (!viewModel.openExistingResults(origin)) {
            Toast.makeText(context, context.getString(R.string.no_duplicate_groups), Toast.LENGTH_SHORT).show()
        }
    }

    // The scanning screen handles Back itself.
    BackHandler(enabled = uiState !is UiState.Scanning) {
        when (uiState) {
            UiState.Result -> viewModel.handleResultBack()
            UiState.ScanHistory -> viewModel.handleScanHistoryBack()
            UiState.CleanupSuggestions -> viewModel.resetToDashboard()
            else -> showExitDialog = true
        }
    }

    when (val state = uiState) {
        UiState.Dashboard -> {
            val totalStorage by viewModel.totalDeviceStorage.collectAsStateWithLifecycle()
            val usedStorage by viewModel.usedDeviceStorage.collectAsStateWithLifecycle()
            val cleanup by viewModel.cleanupSummary.collectAsStateWithLifecycle()
            val periodicEnabled by viewModel.periodicScanEnabled.collectAsStateWithLifecycle()
            val periodicDays by viewModel.periodicScanDays.collectAsStateWithLifecycle()
            DashboardScreen(
                totalStorage = totalStorage,
                usedStorage = usedStorage,
                cleanupCount = cleanup.count,
                cleanupBytes = cleanup.bytes,
                periodicScanEnabled = periodicEnabled,
                periodicScanDays = periodicDays,
                onToggleTheme = { viewModel.setDarkTheme(!viewModel.darkTheme.value) },
                onStartScan = onStartScan,
                onPeriodicScanChange = onPeriodicScanChange,
                onOpenCleanupSuggestions = { viewModel.navigateToCleanupSuggestions() },
                onOpenScanHistory = { viewModel.navigateToScanHistory(fromCleanupSuggestions = false) }
            )
        }

        is UiState.Scanning -> {
            val paused by viewModel.isScanPaused.collectAsStateWithLifecycle()
            ScanningScreen(
                current = state.current,
                total = state.total,
                fileName = state.fileName,
                fileSize = state.fileSize,
                isPaused = paused,
                onPause = { viewModel.pauseScanning() },
                onResume = { viewModel.resumeScanning() },
                onCancel = { viewModel.cancelScanning() }
            )
        }

        UiState.CleanupSuggestions -> {
            val cleanup by viewModel.cleanupSummary.collectAsStateWithLifecycle()
            CleanupSuggestionsScreen(
                count = cleanup.count,
                bytes = cleanup.bytes,
                sampleUri = cleanup.sampleUri,
                onBack = { viewModel.resetToDashboard() },
                onOpenResults = { openResults(ResultOrigin.CLEANUP_SUGGESTIONS) },
                onOpenHistory = { viewModel.navigateToScanHistory(fromCleanupSuggestions = true) }
            )
        }

        UiState.ScanHistory -> {
            val history by viewModel.scanHistory.collectAsStateWithLifecycle()
            ScanHistoryScreen(
                history = history,
                onBack = { viewModel.handleScanHistoryBack() },
                onOpenLatest = { openResults(ResultOrigin.SCAN_HISTORY) }
            )
        }

        UiState.Result -> {
            val groups by viewModel.duplicateGroups.collectAsStateWithLifecycle()
            val deletionMethod by viewModel.deletionMethod.collectAsStateWithLifecycle()
            val deleting by viewModel.isDeleting.collectAsStateWithLifecycle()
            ResultScreen(
                duplicateGroups = groups,
                deletionMethod = deletionMethod,
                isDeleting = deleting,
                onSetDeletionMethod = { viewModel.setDeletionMethod(it) },
                onTogglePhoto = { viewModel.togglePhotoSelection(it) },
                onToggleGroup = { groupId, select -> viewModel.toggleGroupSelection(groupId, select) },
                onSelectDuplicates = { viewModel.selectAllDuplicates(keepBest = true) },
                onSelectAll = { viewModel.selectAllDuplicates(keepBest = false) },
                onDeselectAll = { viewModel.deselectAllPhotos() },
                onDelete = onDelete,
                onBack = { viewModel.handleResultBack() }
            )
        }
    }

    if (showExitDialog) {
        AppDialog(
            title = stringResource(R.string.exit_dialog_title),
            message = stringResource(R.string.exit_dialog_message),
            onDismissRequest = { showExitDialog = false }
        ) {
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                AppButton(
                    text = stringResource(R.string.action_stay),
                    onClick = { showExitDialog = false },
                    modifier = Modifier.weight(1f),
                    kind = ButtonKind.Secondary
                )
                AppButton(
                    text = stringResource(R.string.action_exit),
                    onClick = {
                        showExitDialog = false
                        onExit()
                    },
                    modifier = Modifier.weight(1f),
                    kind = ButtonKind.Destructive
                )
            }
        }
    }
}
