package com.traytimer.widgets

import android.appwidget.AppWidgetManager
import android.appwidget.AppWidgetProvider
import android.content.ComponentName
import android.content.Context
import android.content.Intent
import android.os.SystemClock
import android.widget.RemoteViews
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.lifecycleScope
import com.traytimer.R
import com.traytimer.core.Graph
import com.traytimer.core.TimerActions
import com.traytimer.core.logic.DayMath
import com.traytimer.core.logic.PlanEngine
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch

/**
 * Widget glue shared by the small (1x1 status) and medium (4x1 timer) widgets.
 * Push-refresh via APPWIDGET_REFRESH keeps them in sync with state changes (FR-WID-04);
 * the medium widget uses a Chronometer so its time keeps ticking without broadcasts.
 */
object WidgetRefresher {

    const val ACTION_REFRESH = "com.traytimer.APPWIDGET_REFRESH"
    const val ACTION_CHANGE_TRAY = "com.traytimer.action.WIDGET_CHANGE_TRAY"

    private const val COLOR_IN = 0xFF5EEAD4.toInt()
    private const val COLOR_OUT = 0xFFEF5350.toInt()

    fun pushAll(context: Context) {
        val small = Intent(context, SmallWidgetReceiver::class.java).setAction(ACTION_REFRESH)
        val medium = Intent(context, MediumWidgetReceiver::class.java).setAction(ACTION_REFRESH)
        listOf(small, medium).forEach {
            it.setPackage(context.packageName)
            context.sendBroadcast(it)
        }
    }

    suspend fun renderSmall(context: Context, views: RemoteViews) {
        val open = Graph.timerRepository.getOpen()
        val wearing = open == null
        views.setImageViewResource(
            R.id.img_status,
            if (wearing) R.drawable.ic_wearing else R.drawable.ic_not_wearing
        )
        views.setInt(
            R.id.widget_small_root,
            "setBackgroundResource",
            if (wearing) R.drawable.widget_bg else R.drawable.widget_bg_out
        )
        views.setInt(
            R.id.img_status,
            "setColorFilter",
            if (wearing) COLOR_IN else COLOR_OUT
        )
    }

    suspend fun renderMedium(context: Context, views: RemoteViews) {
        val s = Graph.settingsStore.current()
        val zone = DayMath.zone(s.useDeviceTimeZone, s.chosenTimeZone)
        val today = java.time.LocalDate.now(zone)
        val windowStart = DayMath.dayStart(today, s.dayResetMinutes, zone)
        val sessions = Graph.timerRepository.getSessions()
        val now = System.currentTimeMillis()
        val elapsedNow = SystemClock.elapsedRealtime()
        val open = Graph.timerRepository.getOpen()
        val wearing = open == null

        views.setInt(
            R.id.widget_medium_root,
            "setBackgroundResource",
            if (wearing) R.drawable.widget_bg else R.drawable.widget_bg_out
        )

        if (wearing) {
            val inMillis = DayMath.inMillis(sessions, windowStart, s.dayResetMinutes, now)
            views.setTextViewText(R.id.txt_state, context.getString(R.string.wd_wearing))
            views.setTextColor(R.id.txt_state, COLOR_IN)
            views.setTextColor(R.id.txt_time, COLOR_IN)
            views.setInt(R.id.img_status, "setColorFilter", COLOR_IN)
            if (s.showTimeLeft) {
                val goal = s.wearGoalHours * 3_600_000L
                val left = (goal - inMillis).coerceAtLeast(0)
                views.setTextViewText(R.id.txt_state, context.getString(R.string.wd_wearing_left))
                views.setChronometerCountDown(R.id.txt_time, true)
                views.setChronometer(R.id.txt_time, elapsedNow + left, null, true)
            } else {
                views.setChronometerCountDown(R.id.txt_time, false)
                views.setChronometer(R.id.txt_time, elapsedNow - inMillis, null, true)
            }
            views.setImageViewResource(R.id.img_status, R.drawable.ic_wearing)
            views.setImageViewResource(R.id.btn_toggle, R.drawable.ic_widget_pause)
        } else {
            val outFor = (now - open!!.startEpoch).coerceAtLeast(0)
            views.setTextViewText(R.id.txt_state, context.getString(R.string.wd_not_wearing))
            views.setTextColor(R.id.txt_state, COLOR_OUT)
            views.setTextColor(R.id.txt_time, COLOR_OUT)
            views.setInt(R.id.img_status, "setColorFilter", COLOR_OUT)
            views.setChronometerCountDown(R.id.txt_time, false)
            views.setChronometer(R.id.txt_time, elapsedNow - outFor, null, true)
            views.setImageViewResource(R.id.img_status, R.drawable.ic_not_wearing)
            views.setImageViewResource(R.id.btn_toggle, R.drawable.ic_wearing)
        }

        val trays = Graph.treatmentRepository.getTrays()
        val todayMidnight = today.atStartOfDay(zone).toInstant().toEpochMilli()
        val current = PlanEngine.currentTray(trays, todayMidnight)
        views.setTextViewText(
            R.id.txt_tray,
            current?.let { context.getString(R.string.wd_tray, it.label, PlanEngine.daysLeftInTray(trays, todayMidnight)) }
                ?: context.getString(R.string.wd_tray_default)
        )
    }
}

/** Handles the change-tray button from both widgets. */
class WidgetActionReceiver : android.content.BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val pending = goAsync()
        CoroutineScope(Dispatchers.IO).launch {
            try {
                when (intent.action) {
                    WidgetRefresher.ACTION_CHANGE_TRAY -> {
                        val s = Graph.settingsStore.current()
                        com.traytimer.reminders.ReminderReceiver().changeToNextTray(context, s)
                    }
                }
                WidgetRefresher.pushAll(context)
            } finally {
                @Suppress("DEPRECATION")
                pending.finish()
            }
        }
    }
}

/**
 * Invisible trampoline for the widget toggle buttons. Starts trays out (then asks
 * for the put-back reminder) or marks trays back in, and finishes immediately.
 */
class WidgetToggleActivity : ComponentActivity() {

    private var handled = false
    private var activeSessionStart = -1L

    override fun onCreate(savedInstanceState: android.os.Bundle?) {
        super.onCreate(savedInstanceState)
        if (handled) return
        handled = true
        val restoredStart = savedInstanceState?.getLong(STATE_SESSION_START, -1L) ?: -1L
        if (restoredStart > 0L) {
            // Recreated while the reminder dialog was open: don't toggle a second time.
            showReminderPrompt(restoredStart)
            return
        }
        lifecycleScope.launch {
            val open = Graph.timerRepository.getOpen()
            if (open != null) {
                TimerActions.stopOut(this@WidgetToggleActivity, "widget", fromBackground = true)
                finish()
            } else {
                val started = TimerActions.startOut(this@WidgetToggleActivity, "widget", fromBackground = true)
                showReminderPrompt(started.startEpoch)
            }
        }
    }

    override fun onSaveInstanceState(outState: android.os.Bundle) {
        super.onSaveInstanceState(outState)
        if (activeSessionStart > 0L) outState.putLong(STATE_SESSION_START, activeSessionStart)
    }

    private fun showReminderPrompt(sessionStart: Long) {
        activeSessionStart = sessionStart
        val settingsFlow = Graph.settingsStore.settings
        setContent {
            val settings by settingsFlow.collectAsState(initial = null)
            com.traytimer.ui.theme.TrayTimerTheme(settings?.themeMode ?: "SYSTEM") {
                com.traytimer.ui.screens.PutBackReminderPrompt(
                    onChoose = { minutes ->
                        lifecycleScope.launch {
                            runCatching {
                                TimerActions.applyPutBackChoice(
                                    this@WidgetToggleActivity,
                                    sessionStart,
                                    minutes
                                )
                            }
                            finish()
                        }
                    }
                )
            }
        }
    }

    companion object {
        private const val STATE_SESSION_START = "session_start"
    }
}

abstract class BaseWidgetReceiver : AppWidgetProvider() {

    override fun onReceive(context: Context, intent: Intent) {
        super.onReceive(context, intent)
        if (intent.action == WidgetRefresher.ACTION_REFRESH ||
            intent.action == AppWidgetManager.ACTION_APPWIDGET_OPTIONS_CHANGED
        ) {
            val pending = goAsync()
            CoroutineScope(Dispatchers.IO).launch {
                try {
                    val mgr = AppWidgetManager.getInstance(context)
                    val ids = mgr.getAppWidgetIds(ComponentName(context, this::class.java))
                    onUpdate(context, mgr, ids)
                } finally {
                    @Suppress("DEPRECATION")
                    pending.finish()
                }
            }
        }
    }
}

/** Small 1x1 status widget — single glyph, tap to toggle (FR-WID-01/03). */
class SmallWidgetReceiver : BaseWidgetReceiver() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        CoroutineScope(Dispatchers.IO).launch {
            appWidgetIds.forEach { id ->
                val views = RemoteViews(context.packageName, R.layout.widget_small)
                WidgetRefresher.renderSmall(context, views)
                views.setOnClickPendingIntent(
                    R.id.widget_small_root,
                    togglePendingIntent(context, 10)
                )
                appWidgetManager.updateAppWidget(id, views)
            }
        }
    }
}

/** Medium 4x1 resizable timer widget with actions (FR-WID-02/03). */
class MediumWidgetReceiver : BaseWidgetReceiver() {

    override fun onUpdate(context: Context, appWidgetManager: AppWidgetManager, appWidgetIds: IntArray) {
        CoroutineScope(Dispatchers.IO).launch {
            appWidgetIds.forEach { id ->
                val views = RemoteViews(context.packageName, R.layout.widget_medium)
                WidgetRefresher.renderMedium(context, views)
                views.setOnClickPendingIntent(
                    R.id.btn_toggle,
                    togglePendingIntent(context, 11)
                )
                views.setOnClickPendingIntent(
                    R.id.btn_change_tray,
                    actionPendingIntent(context, WidgetRefresher.ACTION_CHANGE_TRAY, 12)
                )
                views.setOnClickPendingIntent(
                    R.id.widget_medium_root,
                    android.app.PendingIntent.getActivity(
                        context, 13,
                        Intent(context, com.traytimer.MainActivity::class.java),
                        android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
                    )
                )
                appWidgetManager.updateAppWidget(id, views)
            }
        }
    }

    private fun actionPendingIntent(context: Context, action: String, rc: Int) =
        android.app.PendingIntent.getBroadcast(
            context, rc,
            Intent(context, WidgetActionReceiver::class.java).setAction(action),
            android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
        )
}

private fun togglePendingIntent(context: Context, rc: Int) =
    android.app.PendingIntent.getActivity(
        context, rc,
        Intent(context, WidgetToggleActivity::class.java).apply {
            addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP)
        },
        android.app.PendingIntent.FLAG_UPDATE_CURRENT or android.app.PendingIntent.FLAG_IMMUTABLE
    )
