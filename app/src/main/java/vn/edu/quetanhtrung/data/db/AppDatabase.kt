package vn.edu.quetanhtrung.data.db

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import java.io.File

@Database(
    entities = [
        ScanHistoryEntity::class,
        DuplicateGroupEntity::class,
        PhotoEntity::class,
        PhotoHashCacheEntity::class
    ],
    version = 6,
    exportSchema = false
)
abstract class AppDatabase : RoomDatabase() {

    abstract fun scanHistoryDao(): ScanHistoryDao
    abstract fun duplicateDao(): DuplicateDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getDatabase(context: Context): AppDatabase {
            return INSTANCE ?: synchronized(this) {
                val appContext = context.applicationContext
                renameLegacyDatabase(appContext)
                val instance = Room.databaseBuilder(
                    appContext,
                    AppDatabase::class.java,
                    DATABASE_NAME
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                INSTANCE = instance
                instance
            }
        }

        /**
         * The database used to be called `photon_local_db`. Rename the files of an existing install
         * once so a scan history saved by an older build is not lost.
         */
        private fun renameLegacyDatabase(context: Context) {
            val current = context.getDatabasePath(DATABASE_NAME)
            if (current.exists()) return

            val legacy = context.getDatabasePath(LEGACY_DATABASE_NAME)
            if (!legacy.exists()) return

            current.parentFile?.mkdirs()
            for (suffix in listOf("", "-wal", "-shm")) {
                val from = File(legacy.path + suffix)
                if (from.exists()) from.renameTo(File(current.path + suffix))
            }
        }

        private const val DATABASE_NAME = "quetanhtrung_db"
        private const val LEGACY_DATABASE_NAME = "photon_local_db"
    }
}
