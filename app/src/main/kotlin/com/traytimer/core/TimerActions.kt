package com.traytimer.core

import android.content.Context
import com.traytimer.core.logic.Analytics
import com.traytimer.core.notifications.Notifications
import com.traytimer.data.db.OutSession
import com.traytimer.data.prefs.Keys
import com.traytimer.liveupdates.LiveUpdateService
import com.traytimer.reminders.AlarmScheduler
import com.traytimer.widgets.WidgetRefresher

/**
 * Shared timer state transitions for background surfaces (widgets, tile, NFC,
 * notifications) so they all keep settings, alarms and other surfaces in sync.
 */
object TimerActions {

    /** Starts a trays-out session. Returns the newly opened session. */
    suspend fun startOut(
        context: Context,
        source: String,
        fromBackground: Boolean = true
    ): OutSession {
        val started = Graph.timerRepository.startOut(fromBackground)
        Graph.settingsStore.updateAwait { _, p ->
            p[Keys.PUT_BACK_SESSION_START] = started.startEpoch
            p[Keys.PUT_BACK_DECIDED] = false
            p[Keys.PUT_BACK_AT] = 0L
            p[Keys.PUT_BACK_CYCLE_START] = 0L
            p[Keys.BREAK_TARGET_AT] = 0L
        }
        afterTimerChange(context, source, outNow = true)
        return started
    }

    /** Ends the running trays-out session, if any. */
    suspend fun stopOut(
        context: Context,
        source: String,
        fromBackground: Boolean = true
    ) {
        Graph.timerRepository.stopOut(fromBackground)
        Graph.settingsStore.updateAwait { _, p ->
            p[Keys.PUT_BACK_DECIDED] = false
            p[Keys.PUT_BACK_SESSION_START] = 0L
            p[Keys.PUT_BACK_AT] = 0L
            p[Keys.PUT_BACK_CYCLE_START] = 0L
            p[Keys.BREAK_TARGET_AT] = 0L
        }
        afterTimerChange(context, source, outNow = false)
    }

    /** Toggles trays in/out. Returns true when the trays are now OUT. */
    suspend fun toggle(
        context: Context,
        source: String,
        fromBackground: Boolean = true
    ): Boolean {
        return if (Graph.timerRepository.getOpen() == null) {
            startOut(context, source, fromBackground)
            true
        } else {
            stopOut(context, source, fromBackground)
            false
        }
    }

    /** Applies the put-back reminder choice shown after starting a session. */
    suspend fun applyPutBackChoice(context: Context, sessionStart: Long, minutes: Int?) {
        val at = if (minutes != null) sessionStart + minutes * 60_000L else 0L
        Graph.settingsStore.updateAwait { _, p ->
            p[Keys.PUT_BACK_SESSION_START] = sessionStart
            p[Keys.PUT_BACK_AT] = at
            p[Keys.PUT_BACK_DECIDED] = true
            p[Keys.PUT_BACK_CYCLE_START] = 0L
            p[Keys.BREAK_TARGET_AT] = at
        }
        if (at > 0) AlarmScheduler.schedulePutBack(context, at)
        else AlarmScheduler.cancelPutBack(context)
        Notifications.cancel(context, Notifications.NOTIF_PUT_BACK)
    }

    private suspend fun afterTimerChange(context: Context, source: String, outNow: Boolean) {
        AlarmScheduler.rescheduleAll(context)
        WidgetRefresher.pushAll(context)
        LiveUpdateService.refresh(context, wearing = !outNow)
        Analytics.log(if (outNow) "timer_started" else "timer_stopped", mapOf("source" to source))
    }
}
