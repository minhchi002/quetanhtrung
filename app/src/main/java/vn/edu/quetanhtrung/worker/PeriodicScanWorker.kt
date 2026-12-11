package vn.edu.quetanhtrung.worker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.util.Log
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import vn.edu.quetanhtrung.MainActivity
import vn.edu.quetanhtrung.MediaPermissions
import vn.edu.quetanhtrung.formatFileSize
import vn.edu.quetanhtrung.data.CandidateHasher
import vn.edu.quetanhtrung.data.DuplicatePhotoMatcher
import vn.edu.quetanhtrung.data.PhotoRepository
import vn.edu.quetanhtrung.data.db.AppDatabase
import vn.edu.quetanhtrung.data.db.saveScanResults
import vn.edu.quetanhtrung.data.duplicateCount
import vn.edu.quetanhtrung.data.reclaimableBytes
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.util.concurrent.TimeUnit
import vn.edu.quetanhtrung.R

/** Scans in the background while the phone is charging and notifies when the duplicate count changes. */
class PeriodicScanWorker(
    appContext: Context,
    workerParams: WorkerParameters
) : CoroutineWorker(appContext, workerParams) {

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        if (!MediaPermissions.isGranted(applicationContext)) return@withContext Result.success()
        try {
            val db = AppDatabase.getDatabase(applicationContext)
            val cache = db.duplicateDao().getAllHashCache().associateBy { it.id }
            val photos = PhotoRepository(applicationContext).loadPhotos()
            val candidates = DuplicatePhotoMatcher.findCandidatesBySize(photos)

            val workerCount = Runtime.getRuntime().availableProcessors().coerceIn(2, 4)
            val hashed = CandidateHasher(applicationContext).hashAll(candidates, cache, workerCount)
            val groups = DuplicatePhotoMatcher.groupDuplicates(hashed.photos)

            val previous = db.scanHistoryDao().getLatestScanHistory()
            db.saveScanResults(groups, hashed.newCacheEntries)

            val count = groups.duplicateCount
            if (count > 0 && count != previous?.totalDuplicates) {
                showCleanupNotification(count, groups.reclaimableBytes)
            }
            Result.success()
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.w(TAG, "Periodic scan failed", e)
            Result.failure()
        }
    }

    private fun showCleanupNotification(count: Int, bytes: Long) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS) !=
            PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                applicationContext.getString(R.string.notification_title),
                NotificationManager.IMPORTANCE_DEFAULT
            ).apply {
                description = applicationContext.getString(R.string.notification_channel_desc)
            }
            manager.createNotificationChannel(channel)
        }

        val intent = Intent(applicationContext, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(MainActivity.EXTRA_TARGET, MainActivity.TARGET_CLEANUP_SUGGESTIONS)
        }
        val pendingIntent = PendingIntent.getActivity(
            applicationContext,
            0,
            intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )

        val size = applicationContext.formatFileSize(bytes)
        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_gallery)
            .setContentTitle(applicationContext.getString(R.string.notification_periodic_title))
            .setContentText(applicationContext.getString(R.string.notification_periodic_text, count, size))
            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
            .setContentIntent(pendingIntent)
            .setAutoCancel(true)
            .build()
        manager.notify(NOTIFICATION_ID, notification)
    }

    companion object {
        private const val TAG = "PeriodicScanWorker"
        private const val WORK_NAME = "AutoCleanupPeriodicWork"
        private const val CHANNEL_ID = "CLEANUP_SUGGESTIONS_CHANNEL"
        private const val NOTIFICATION_ID = 2026

        fun schedule(context: Context, repeatDays: Long) {
            val request = PeriodicWorkRequestBuilder<PeriodicScanWorker>(repeatDays, TimeUnit.DAYS)
                .setConstraints(Constraints.Builder().setRequiresCharging(true).build())
                .build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.UPDATE,
                request
            )
        }

        fun cancel(context: Context) {
            WorkManager.getInstance(context).cancelUniqueWork(WORK_NAME)
        }
    }
}
