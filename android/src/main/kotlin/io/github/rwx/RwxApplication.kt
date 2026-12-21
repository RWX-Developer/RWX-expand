package io.github.rwx

import android.app.Application
import android.content.pm.ApplicationInfo
import android.os.Build
import com.corrodinggames.rts.gameFramework.MusicManager
import com.corrodinggames.rts.gameFramework.NullMusicFactory
import io.github.rwx.audio.AndroidMediaMusicFactory
import io.github.rwx.di.androidModule
import io.github.rwx.di.coreModule
import io.github.rwx.log.RwxLog
import io.github.rwx.mod.api.LogLevel
import io.github.rwx.render.canvas.GameFontMetrics
import org.koin.android.ext.koin.androidContext
import org.koin.core.context.startKoin
import org.koin.mp.KoinPlatform.getKoin
import timber.log.Timber
import java.io.File
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

class RwxApplication : Application() {

    override fun onCreate() {
        super.onCreate()
        val mapWorker = getProcessName().endsWith(":map_simulation")
        // RWX：分类日志目录提前注入（Koin 未就绪时启动计数也要能落盘）
        RwxLog.setLogDir(File(getExternalFilesDir(null) ?: filesDir, "logs"))
        val launchCount = recordLaunchCount(mapWorker)
        GameFontMetrics.install(AndroidGameFontMetrics)

        if (!mapWorker) {
            FileCrashReporter.get(
                crashFile = File(filesDir, CRASH_FILE_NAME),
                environment = androidCrashEnvironment(this),
            ).installAsDefaultUncaughtExceptionHandler()
        }

        MusicManager.musicFactory = if (mapWorker) NullMusicFactory() else AndroidMediaMusicFactory(this)
        SafPlatformBridge.install(AndroidSafAccess(this))

        startKoin {
            androidContext(this@RwxApplication)
            modules(coreModule, androidModule(this@RwxApplication, mapWorker))
        }

        val storage = getKoin().get<PlatformStorage>()
        storage.createDirectories()
        if (mapWorker) {
            (getKoin().get<CrashReporter>() as FileCrashReporter).installAsDefaultUncaughtExceptionHandler()
        }

        val isDebuggable = applicationInfo.flags and ApplicationInfo.FLAG_DEBUGGABLE != 0
        GlobalLogger.minimumLevel = if (isDebuggable) LogLevel.DEBUG else LogLevel.INFO
        Timber.plant(object : Timber.DebugTree() {
            override fun isLoggable(tag: String?, priority: Int): Boolean =
                isDebuggable || priority >= android.util.Log.WARN
        })
        Timber.plant(
            FileLoggingTree(
                logFile = storage.rootDir.resolve(if (mapWorker) "logs/map-worker.log" else "logs/rwx.log"),
                minimumPriority = if (isDebuggable) android.util.Log.VERBOSE else android.util.Log.INFO,
            ),
        )
        Timber.i("App launch #$launchCount process=${if (mapWorker) "map_simulation" else "main"}")
    }

    /** RWX：每次启动记录启动次数（持久化在 preferences 的 rwxLaunchCount），写入 logs/rwx-launch.log。 */
    private fun recordLaunchCount(mapWorker: Boolean): Int {
        val prefs = getSharedPreferences(PREFERENCE_NAME, MODE_PRIVATE)
        val count = if (mapWorker) {
            prefs.getInt(KEY_LAUNCH_COUNT, 0)
        } else {
            val next = prefs.getInt(KEY_LAUNCH_COUNT, 0) + 1
            prefs.edit().putInt(KEY_LAUNCH_COUNT, next).commit()
            next
        }
        val versionName = runCatching {
            packageManager.getPackageInfo(packageName, 0).versionName
        }.getOrNull() ?: "?"
        val time = SimpleDateFormat("yyyy-MM-dd HH:mm:ss.SSS", Locale.ROOT).format(Date())
        val line = "RWX_LAUNCH count=" + count +
                " process=" + (if (mapWorker) "map_simulation" else "main") +
                " time=" + time +
                " version=" + versionName +
                " api=" + Build.VERSION.SDK_INT +
                " model=" + Build.MODEL
        RwxLog.write(RwxLog.LAUNCH, line)
        android.util.Log.i("RwxLaunch", line)
        return count
    }

    private companion object {
        const val KEY_LAUNCH_COUNT = "rwxLaunchCount"
    }
}
