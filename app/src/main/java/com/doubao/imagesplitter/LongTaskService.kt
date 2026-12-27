package com.doubao.imagesplitter

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat

/**
 * 长任务前台服务：超分 / 抠图 / 拼接 / 切图 / 批量切图 / 格式转换跑几十秒以上，
 * 退到后台或锁屏时靠它把系统优先级抬住，避免被后台清理掉，并在通知栏显示进度。
 */
class LongTaskService : Service() {

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        val title = intent?.getStringExtra(EXTRA_TITLE) ?: "图片分割"
        val text = intent?.getStringExtra(EXTRA_TEXT) ?: "正在处理…"
        startForeground(NOTIFICATION_ID, buildNotification(title, text))
        return START_NOT_STICKY
    }

    private fun buildNotification(title: String, text: String): Notification {
        ensureChannel(this)
        val launch = packageManager.getLaunchIntentForPackage(packageName)?.apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP
        }
        val contentIntent = launch?.let {
            PendingIntent.getActivity(
                this,
                0,
                it,
                PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
            )
        }
        return NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_menu_crop)
            .setContentTitle(title)
            .setContentText(text)
            .setOngoing(true)
            .setOnlyAlertOnce(true)
            .setProgress(0, 0, true)
            .setPriority(NotificationCompat.PRIORITY_LOW)
            .apply { contentIntent?.let { setContentIntent(it) } }
            .build()
    }

    companion object {
        const val CHANNEL_ID = "long_tasks"
        const val NOTIFICATION_ID = 4201
        const val EXTRA_TITLE = "title"
        const val EXTRA_TEXT = "text"

        fun ensureChannel(context: Context) {
            if (Build.VERSION.SDK_INT < Build.VERSION_CODES.O) return
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            if (manager.getNotificationChannel(CHANNEL_ID) != null) return
            manager.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, "长任务进度", NotificationManager.IMPORTANCE_LOW).apply {
                    description = "图片分割在后台处理图片时的进度提示"
                    setShowBadge(false)
                },
            )
        }
    }
}

/** 全局唯一的启动/更新/停止入口；同一时间只会有一个前台通知。 */
object LongTasks {

    @Volatile
    private var running = false

    fun start(context: Context, title: String, text: String) {
        val app = context.applicationContext
        if (running) {
            update(app, text)
            return
        }
        runCatching {
            AppForeground.ensure(app, title, text)
            running = true
        }
    }

    fun update(context: Context, text: String) {
        if (!running) return
        runCatching { AppForeground.update(context.applicationContext, text) }
    }

    fun stop(context: Context) {
        if (!running) return
        running = false
        runCatching { AppForeground.stop(context.applicationContext) }
    }

    private object AppForeground {
        fun ensure(context: Context, title: String, text: String) {
            val intent = Intent(context, LongTaskService::class.java)
                .putExtra(LongTaskService.EXTRA_TITLE, title)
                .putExtra(LongTaskService.EXTRA_TEXT, text)
            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
                context.startForegroundService(intent)
            } else {
                context.startService(intent)
            }
            lastTitle = title
        }

        var lastTitle: String = ""

        fun update(context: Context, text: String) {
            val manager = context.getSystemService(NotificationManager::class.java) ?: return
            val launch = context.packageManager.getLaunchIntentForPackage(context.packageName)
            val contentIntent = launch?.let {
                PendingIntent.getActivity(
                    context,
                    0,
                    it,
                    PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE,
                )
            }
            val notification = NotificationCompat.Builder(context, LongTaskService.CHANNEL_ID)
                .setSmallIcon(android.R.drawable.ic_menu_crop)
                .setContentTitle(lastTitle.ifBlank { "图片分割" })
                .setContentText(text)
                .setOngoing(true)
                .setOnlyAlertOnce(true)
                .setProgress(0, 0, true)
                .setPriority(NotificationCompat.PRIORITY_LOW)
                .apply { contentIntent?.let { setContentIntent(it) } }
                .build()
            runCatching { manager.notify(LongTaskService.NOTIFICATION_ID, notification) }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, LongTaskService::class.java))
        }
    }
}
