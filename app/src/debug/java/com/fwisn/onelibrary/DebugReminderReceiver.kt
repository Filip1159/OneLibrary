package com.fwisn.onelibrary

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.workDataOf

/**
 * Debug builds only. Runs the due-date check once, optionally as if today were another date:
 *   adb shell am broadcast -a com.fwisn.onelibrary.CHECK_DUE_DATES -p com.fwisn.onelibrary --es today 2027-01-08
 */
class DebugReminderReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        val data = intent.getStringExtra("today")?.let { workDataOf(DueReminderWorker.KEY_TODAY to it) }
        val request = OneTimeWorkRequestBuilder<DueReminderWorker>().apply { data?.let(::setInputData) }.build()
        WorkManager.getInstance(context).enqueue(request)
    }
}
