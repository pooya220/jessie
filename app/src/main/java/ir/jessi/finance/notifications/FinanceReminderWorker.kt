package ir.jessi.finance.notifications

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.ExistingWorkPolicy
import androidx.work.OneTimeWorkRequestBuilder
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import ir.jessi.finance.MainActivity
import ir.jessi.finance.R
import ir.jessi.finance.data.FinanceDatabase
import ir.jessi.finance.data.FinancePeriodEngine
import ir.jessi.finance.data.FinanceReminderRules
import ir.jessi.finance.ui.Jalali
import ir.jessi.finance.ui.JalaliDates
import java.text.NumberFormat
import java.util.Locale
import java.util.concurrent.TimeUnit

/**
 * Notifications are local to this device, no server and no banking data sent out.
 * WorkManager runs after the app closes and after device restarts, subject to
 * Android background scheduling. The check also runs after in-app edits.
 */
object FinanceReminderScheduler {
    const val EXTRA_OPEN_TAB = "ir.jessi.finance.REMINDER_OPEN_TAB"
    const val PREF_BUDGET_ENABLED = "budget_reminders_enabled"
    const val PREF_INSTALLMENT_ENABLED = "installment_reminders_enabled"

    private const val PERIODIC_WORK = "jessi_finance_reminders_periodic_v1"
    private const val NOW_WORK = "jessi_finance_reminders_check_v1"
    const val CHANNEL_BUDGET = "jessi_budget_90_v1"
    const val CHANNEL_INSTALLMENT = "jessi_installment_due_v1"
    private const val DIAGNOSTICS_PREF = "jessi_reminder_diagnostics_v1"
    private const val TEST_NOTIFICATION_ID = 8813

    fun start(context: Context) {
        ensureChannels(context)
        WorkManager.getInstance(context.applicationContext).enqueueUniquePeriodicWork(
            PERIODIC_WORK,
            ExistingPeriodicWorkPolicy.KEEP,
            PeriodicWorkRequestBuilder<FinanceReminderWorker>(6, TimeUnit.HOURS).build()
        )
        checkSoon(context)
    }

    fun checkSoon(context: Context) {
        WorkManager.getInstance(context.applicationContext).enqueueUniqueWork(
            NOW_WORK,
            ExistingWorkPolicy.REPLACE,
            OneTimeWorkRequestBuilder<FinanceReminderWorker>().build()
        )
    }

    fun ensureChannels(context: Context) {
        val manager = context.getSystemService(NotificationManager::class.java)
        manager.createNotificationChannel(NotificationChannel(
            CHANNEL_BUDGET, "هشدار ۹۰٪ بودجه", NotificationManager.IMPORTANCE_DEFAULT
        ).apply { description = "اعلان یک‌بار در هر دوره، هنگام رسیدن هزینه به ۹۰٪ بودجه" })
        manager.createNotificationChannel(NotificationChannel(
            CHANNEL_INSTALLMENT, "یادآوری سررسید اقساط", NotificationManager.IMPORTANCE_DEFAULT
        ).apply { description = "یادآوری روز سررسید قسط‌های پرداخت‌نشده" })
    }

    private fun canNotify(context: Context, channel: String): Boolean {
        if (Build.VERSION.SDK_INT >= 33 &&
            ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) return false
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled()) return false
        ensureChannels(context)
        return manager.getNotificationChannel(channel)?.importance !=
            NotificationManager.IMPORTANCE_NONE
    }

    /** A real independent notification test on the SAME channel as actual dues. */
    fun testInstallmentNotification(context: Context): String {
        val prefs = context.getSharedPreferences("jessi_finance_settings", Context.MODE_PRIVATE)
        if (!prefs.getBoolean(PREF_INSTALLMENT_ENABLED, true))
            return "یادآوری اقساط در تنظیمات جسی خاموش است."
        if (Build.VERSION.SDK_INT >= 33 && ContextCompat.checkSelfPermission(
                context, Manifest.permission.POST_NOTIFICATIONS
            ) != PackageManager.PERMISSION_GRANTED
        ) return "مجوز اعلان اندروید داده نشده؛ دسترسی اعلان‌ها را فعال کن."
        val manager = context.getSystemService(NotificationManager::class.java)
        if (!manager.areNotificationsEnabled())
            return "اعلان‌های جسی در تنظیمات گوشی مسدود شده‌اند."
        ensureChannels(context)
        if (manager.getNotificationChannel(CHANNEL_INSTALLMENT)?.importance ==
            NotificationManager.IMPORTANCE_NONE
        ) return "کانال «یادآوری سررسید اقساط» در تنظیمات اعلان اندروید خاموش است."
        manager.notify("jessi_due_test", TEST_NOTIFICATION_ID,
            NotificationCompat.Builder(context, CHANNEL_INSTALLMENT)
                .setSmallIcon(R.drawable.ic_stat_jessi)
                            .setLargeIcon(android.graphics.BitmapFactory.decodeResource(context.resources, R.drawable.jessi_brand))
                .setContentTitle("جسی • تست یادآوری قسط")
                .setContentText("یادآور اقساط فعال است؛ این اعلان آزمایشی است و هیچ پرداختی ثبت نشده.")
                .setCategory(NotificationCompat.CATEGORY_REMINDER)
                .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                .setContentIntent(openApp(context, "DEBTS"))
                .setAutoCancel(true)
                .build()
        )
        return "اعلان آزمایشی از کانال واقعی اقساط ارسال شد؛ پنل اعلان گوشی را چک کن."
    }

    suspend fun dueDiagnostics(context: Context): String {
        val prefs = context.getSharedPreferences(
            DIAGNOSTICS_PREF, Context.MODE_PRIVATE
        )
        val last = prefs.getLong("last_due_check", 0L)
        val lastText = if (last <= 0L) "هنوز اجرا نشده"
        else java.text.SimpleDateFormat("yyyy/MM/dd HH:mm", Locale("fa", "IR"))
            .format(java.util.Date(last))
        val due = FinanceReminderRules.installmentsDueOrOverdue(
            FinanceDatabase.get(context).dao().getDebts(),
            Jalali.of(System.currentTimeMillis())
        ).size
        return "آخرین بررسی خودکار: $lastText • اقساط سررسیدشده و پرداخت‌نشده: $due"
    }

    private fun openApp(context: Context, tab: String): PendingIntent {
        val intent = Intent(context, MainActivity::class.java).apply {
            flags = Intent.FLAG_ACTIVITY_NEW_TASK or Intent.FLAG_ACTIVITY_CLEAR_TOP or
                Intent.FLAG_ACTIVITY_SINGLE_TOP
            putExtra(EXTRA_OPEN_TAB, tab)
        }
        return PendingIntent.getActivity(
            context, if (tab == "DEBTS") 8812 else 8811, intent,
            PendingIntent.FLAG_UPDATE_CURRENT or PendingIntent.FLAG_IMMUTABLE
        )
    }

    /** One process-level gate prevents simultaneous checks from posting twice. */
    private val lock = Any()

    suspend fun checkNow(context: Context) {
        val dao = FinanceDatabase.get(context).dao()
        val prefs = context.getSharedPreferences(
            "jessi_finance_settings", Context.MODE_PRIVATE
        )
        val sent = context.getSharedPreferences(
            "jessi_finance_reminders_sent_v1", Context.MODE_PRIVATE
        )
        val now = System.currentTimeMillis()
        val manager = context.getSystemService(NotificationManager::class.java)
        context.getSharedPreferences(DIAGNOSTICS_PREF, Context.MODE_PRIVATE)
            .edit().putLong("last_due_check", now).apply()

        if (prefs.getBoolean(PREF_BUDGET_ENABLED, true) &&
            canNotify(context, CHANNEL_BUDGET)
        ) {
            val transactions = dao.getTransactions()
            val budgets = dao.getBudgets()
            val periodMode = prefs.getString(
                "period_mode", FinancePeriodEngine.MONTHLY
            ) ?: FinancePeriodEngine.MONTHLY
            val period = FinancePeriodEngine.periods(transactions, periodMode, now).first()
            for (alert in FinanceReminderRules.budgetAlerts(budgets, transactions, period)) {
                synchronized(lock) {
                    if (sent.getBoolean(alert.key, false)) return@synchronized
                    val shownPercent = alert.percent.coerceAtMost(999)
                    val number = NumberFormat.getIntegerInstance(Locale.US)
                        .format(alert.spentToman)
                    manager.notify("jessi_budget_" + alert.budgetId, 8811,
                        NotificationCompat.Builder(context, CHANNEL_BUDGET)
                            .setSmallIcon(R.drawable.ic_stat_jessi)
                            .setLargeIcon(android.graphics.BitmapFactory.decodeResource(context.resources, R.drawable.jessi_brand))
                            .setContentTitle("جسی • هشدار بودجه " + alert.category)
                            .setContentText("مصرف بودجه به " + shownPercent +
                                "٪ رسیده (" + number + " تومان).")
                            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                            .setCategory(NotificationCompat.CATEGORY_REMINDER)
                            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                            .setContentIntent(openApp(context, "ACCOUNTS"))
                            .setAutoCancel(true)
                            .build()
                    )
                    sent.edit().putBoolean(alert.key, true).commit()
                }
            }
        }

        if (prefs.getBoolean(PREF_INSTALLMENT_ENABLED, true) &&
            canNotify(context, CHANNEL_INSTALLMENT)
        ) {
            val today = Jalali.of(now)
            val debts = dao.getDebts()
            // One daily reminder per debt, with every overdue installment
            // included in the outstanding amount. Avoid a barrage of
            // individual notifications for months-old unpaid installments.
            val groups = FinanceReminderRules.installmentsDueOrOverdue(debts, today)
                .groupBy { it.debtId }
            for ((debtId, overdue) in groups) {
                val due = overdue.minByOrNull {
                    JalaliDates.toEpoch(it.dueDate) ?: Long.MAX_VALUE
                } ?: continue
                val todayKey = "installment_daily_" + debtId + "_" +
                    today.year + "_" + today.month + "_" + today.day
                synchronized(lock) {
                    if (sent.getBoolean(todayKey, false)) return@synchronized
                    val sum = overdue.sumOf { it.amountToman }
                    val amount = NumberFormat.getIntegerInstance(Locale.US)
                        .format(sum)
                    val hasLate = overdue.any { it.dueDate != today }
                    val title = if (hasLate)
                        "جسی • اقساط عقب‌افتاده " + due.person
                    else "جسی • سررسید امروز " + due.person
                    manager.notify("jessi_due_" + debtId, 8812,
                        NotificationCompat.Builder(context, CHANNEL_INSTALLMENT)
                            .setSmallIcon(R.drawable.ic_stat_jessi)
                            .setLargeIcon(android.graphics.BitmapFactory.decodeResource(context.resources, R.drawable.jessi_brand))
                            .setContentTitle(title)
                            .setContentText(
                                amount + " تومان پرداخت‌نشده • " +
                                overdue.size + " قسط سررسیدشده" +
                                (if (hasLate) " • یادآوری روزانه" else "")
                            )
                            .setPriority(NotificationCompat.PRIORITY_DEFAULT)
                            .setCategory(NotificationCompat.CATEGORY_REMINDER)
                            .setVisibility(NotificationCompat.VISIBILITY_PRIVATE)
                            .setContentIntent(openApp(context, "DEBTS"))
                            .setAutoCancel(true)
                            .build()
                    )
                    // Saved only after the notification was posted.
                    sent.edit().putBoolean(todayKey, true).commit()
                }
            }
        }
    }

    fun cancelDebt(context: Context, debtId: Long) {
        context.getSystemService(NotificationManager::class.java)
            .cancel("jessi_due_" + debtId, 8812)
    }
}

class FinanceReminderWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {
    override suspend fun doWork(): Result = try {
        FinanceReminderScheduler.checkNow(applicationContext)
        Result.success()
    } catch (cancelled: kotlinx.coroutines.CancellationException) {
        throw cancelled
    } catch (_: Exception) {
        Result.retry()
    }
}
