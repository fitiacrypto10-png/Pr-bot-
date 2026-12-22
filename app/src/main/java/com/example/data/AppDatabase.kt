package com.example.data

import android.content.Context
import androidx.room.Database
import androidx.room.Room
import androidx.room.RoomDatabase
import com.example.browser.BundledScripts
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

@Database(
    entities = [ScriptEntity::class, ExecutionLogEntity::class],
    version = 1,
    exportSchema = false,
)
abstract class AppDatabase : RoomDatabase() {
    abstract fun appDao(): AppDao

    companion object {
        @Volatile
        private var INSTANCE: AppDatabase? = null

        fun getInstance(context: Context): AppDatabase {
            val appCtx = context.applicationContext
            return INSTANCE ?: synchronized(this) {
                val instance = Room.databaseBuilder(
                    appCtx,
                    AppDatabase::class.java,
                    "pr_script_browser.db",
                )
                    .fallbackToDestructiveMigration(dropAllTables = true)
                    .build()
                INSTANCE = instance
                CoroutineScope(Dispatchers.IO).launch {
                    val dao = instance.appDao()
                    val wasEmpty = dao.countScripts() == 0
                    BundledScripts.syncMissingBundledScripts(appCtx, dao)
                    if (wasEmpty) {
                        dao.insertLog(
                            ExecutionLogEntity(
                                level = "INFO",
                                source = "Système",
                                site = "Système",
                                message = "15 scripts intégrés activés. Liste blanche stricte : pr.social et instagram.com.",
                            )
                        )
                    }
                }
                instance
            }
        }
    }
}
