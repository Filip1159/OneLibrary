package com.fwisn.onelibrary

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
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.Constraints
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.NetworkType
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.fwisn.onelibrary.data.Backends
import com.fwisn.onelibrary.data.DueNotice
import com.fwisn.onelibrary.data.DueSoon
import com.fwisn.onelibrary.data.Library
import com.fwisn.onelibrary.data.LibraryException
import com.fwisn.onelibrary.data.Loan
import com.fwisn.onelibrary.data.LoanType
import com.fwisn.onelibrary.data.NetworkException
import com.fwisn.onelibrary.data.SessionStore
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.time.Duration
import java.time.LocalDate
import java.time.LocalDateTime
import java.time.LocalTime
import java.util.concurrent.TimeUnit

/** Daily check of every logged-in library; notifies when a book is due in under a week. */
object DueReminders {
    private const val TAG = "DueReminders"
    private const val WORK_NAME = "due-date-reminder"
    private const val CHANNEL_ID = "due_dates"
    private const val NOTIFICATION_ID = 1
    private val CHECK_TIME: LocalTime = LocalTime.of(9, 0)

    /** Schedules the daily check (around 9:00); keeps an existing schedule. */
    fun schedule(context: Context) {
        val now = LocalDateTime.now()
        var next = now.toLocalDate().atTime(CHECK_TIME)
        if (!next.isAfter(now)) next = next.plusDays(1)
        val request = PeriodicWorkRequestBuilder<DueReminderWorker>(1, TimeUnit.DAYS)
            .setInitialDelay(Duration.between(now, next).toMinutes(), TimeUnit.MINUTES)
            .setConstraints(Constraints.Builder().setRequiredNetworkType(NetworkType.CONNECTED).build())
            .build()
        WorkManager.getInstance(context)
            .enqueueUniquePeriodicWork(WORK_NAME, ExistingPeriodicWorkPolicy.KEEP, request)
    }

    fun createChannel(context: Context) {
        val channel = NotificationChannel(CHANNEL_ID, "Due date reminders", NotificationManager.IMPORTANCE_DEFAULT).apply {
            description = "A daily reminder when a borrowed book is due within a week"
        }
        context.getSystemService(NotificationManager::class.java).createNotificationChannel(channel)
    }

    fun canNotify(context: Context): Boolean =
        Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU ||
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS) ==
            PackageManager.PERMISSION_GRANTED

    internal fun show(context: Context, notice: DueNotice) {
        if (!canNotify(context)) {
            Log.i(TAG, "Books due soon, but notifications are not allowed")
            return
        }
        createChannel(context)
        val open = PendingIntent.getActivity(
            context,
            0,
            Intent(context, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT,
        )
        val style = NotificationCompat.InboxStyle().also { s -> notice.lines.forEach(s::addLine) }
        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(R.drawable.ic_notification)
            .setContentTitle(notice.title)
            .setContentText(notice.lines.first())
            .setStyle(style)
            .setContentIntent(open)
            .setAutoCancel(true)
            .build()
        try {
            NotificationManagerCompat.from(context).notify(NOTIFICATION_ID, notification)
        } catch (e: SecurityException) {
            Log.w(TAG, "Notification permission revoked", e)
        }
    }
}

class DueReminderWorker(context: Context, params: WorkerParameters) : CoroutineWorker(context, params) {

    companion object {
        /** Only the debug build's test trigger sets this, to check against another date. */
        const val KEY_TODAY = "today"
    }

    override suspend fun doWork(): Result = withContext(Dispatchers.IO) {
        val store = SessionStore(applicationContext)
        val loans = mutableMapOf<Library, List<Loan>>()
        var networkFailed = false
        for (lib in Library.entries) {
            try {
                activeLoans(store, lib)?.let { loans[lib] = it }
            } catch (e: NetworkException) {
                networkFailed = true
            } catch (e: Exception) {
                // One library failing must not stop the reminder for the other.
                Log.w("DueReminders", "Could not check ${lib.shortName}: ${e.message}")
            }
        }
        DueSoon.notice(DueSoon.select(loans, inputData.getString(KEY_TODAY)?.let(LocalDate::parse) ?: LocalDate.now()))?.let { DueReminders.show(applicationContext, it) }
        // Try again later only when no library could be reached at all.
        if (networkFailed && loans.isEmpty()) Result.retry() else Result.success()
    }

    /** Current loans, logging in again with the saved password if needed; null when not logged in. */
    private fun activeLoans(store: SessionStore, lib: Library): List<Loan>? {
        val backend = Backends.of(lib)
        val password = store.password(lib)
        fun relogin(): String? = password?.let { backend.login(store.username(lib), it) }?.also { store.setToken(lib, it) }

        var token = store.token(lib) ?: relogin() ?: return null
        if (!backend.isTokenFresh(token)) token = relogin() ?: return null
        return try {
            backend.loans(token, LoanType.ACTIVE, 1).loans
        } catch (e: LibraryException) {
            if (!e.sessionExpired) throw e
            val fresh = relogin() ?: return null
            backend.loans(fresh, LoanType.ACTIVE, 1).loans
        }
    }
}
