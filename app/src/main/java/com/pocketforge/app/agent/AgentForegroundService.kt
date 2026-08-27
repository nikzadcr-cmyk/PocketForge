package com.pocketforge.app.agent

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.Service
import android.content.Context
import android.content.Intent
import android.os.Build
import android.os.IBinder
import androidx.core.app.NotificationCompat
import com.pocketforge.app.R
import com.pocketforge.app.ai.agent.AgentEngine
import dagger.hilt.android.AndroidEntryPoint
import javax.inject.Inject

/**
 * Keeps long-running agent tasks alive when the app is backgrounded (spec §43).
 * The service only anchors the process; all real work happens in AgentEngine.
 */
@AndroidEntryPoint
class AgentForegroundService : Service() {

    @Inject lateinit var agentEngine: AgentEngine

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        createChannelAndStart()
        observe()
        return START_NOT_STICKY
    }

    private fun observe() {
        // Simple polling keeps the notification in sync without holding UI references.
        Thread {
            while (agentEngine.isRunning()) {
                update(agentEngine.running.value?.goal ?: getString(R.string.agent_running))
                try { Thread.sleep(2000) } catch (_: InterruptedException) { return@Thread }
            }
            stopSelf()
        }.start()
    }

    private fun createChannelAndStart() {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= 26) {
            nm.createNotificationChannel(
                NotificationChannel(CHANNEL_ID, getString(R.string.notif_channel_agent), NotificationManager.IMPORTANCE_LOW)
            )
        }
        startForeground(NOTIFICATION_ID, buildNotification(getString(R.string.agent_running)))
    }

    private fun update(goal: String) {
        val nm = getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        nm.notify(NOTIFICATION_ID, buildNotification(goal))
    }

    private fun buildNotification(goal: String): Notification =
        NotificationCompat.Builder(this, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_agent)
            .setContentTitle(getString(R.string.notif_agent_title))
            .setContentText(goal.take(80))
            .setOngoing(true)
            .build()

    companion object {
        private const val CHANNEL_ID = "agent"
        private const val NOTIFICATION_ID = 42

        fun start(context: Context) {
            val i = Intent(context, AgentForegroundService::class.java)
            // Android 12+ throws ForegroundServiceStartNotAllowedException when the
            // app is not in the foreground; the service is optional — never crash.
            runCatching {
                if (Build.VERSION.SDK_INT >= 26) context.startForegroundService(i) else context.startService(i)
            }
        }

        fun stop(context: Context) {
            context.stopService(Intent(context, AgentForegroundService::class.java))
        }
    }
}
