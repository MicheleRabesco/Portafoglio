package com.portafoglio.app.sync

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.Context
import android.content.pm.PackageManager
import android.os.Build
import androidx.core.app.NotificationCompat
import androidx.core.app.NotificationManagerCompat
import androidx.core.content.ContextCompat
import androidx.work.CoroutineWorker
import androidx.work.ExistingPeriodicWorkPolicy
import androidx.work.PeriodicWorkRequestBuilder
import androidx.work.WorkManager
import androidx.work.WorkerParameters
import com.portafoglio.app.PortafoglioApplication
import com.portafoglio.app.R
import com.portafoglio.app.ui.components.formatEuro
import java.util.concurrent.TimeUnit

class PlannedPaymentWorker(
    appContext: Context,
    params: WorkerParameters
) : CoroutineWorker(appContext, params) {

    override suspend fun doWork(): Result {
        val app = applicationContext as? PortafoglioApplication ?: return Result.failure()
        val repo = app.repository
        val now = System.currentTimeMillis()

        val duePayments = repo.getPlannedPaymentsOnce().filter { it.nextDueDate <= now }
        for (payment in duePayments) {
            if (payment.autoCreate) {
                repo.executePlannedPayment(payment, now)
                postNotification(
                    id = payment.id.toInt(),
                    title = "Pagamento automatico registrato",
                    body = "${payment.title}: ${formatEuro(payment.amountCents)}"
                )
            } else {
                postNotification(
                    id = payment.id.toInt() + 10_000,
                    title = "Pagamento in scadenza",
                    body = "${payment.title} (${formatEuro(payment.amountCents)}) è in scadenza oggi."
                )
            }
        }
        return Result.success()
    }

    private fun postNotification(id: Int, title: String, body: String) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(applicationContext, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }
        val manager = applicationContext.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        val channel = NotificationChannel(
            CHANNEL_ID,
            "Pagamenti Pianificati",
            NotificationManager.IMPORTANCE_DEFAULT
        )
        manager.createNotificationChannel(channel)

        val notification = NotificationCompat.Builder(applicationContext, CHANNEL_ID)
            .setSmallIcon(R.mipmap.ic_launcher)
            .setContentTitle(title)
            .setContentText(body)
            .setAutoCancel(true)
            .build()
        NotificationManagerCompat.from(applicationContext).notify(id, notification)
    }

    companion object {
        private const val WORK_NAME = "portafoglio_planned_payments"
        private const val CHANNEL_ID = "planned_payments_channel"

        fun schedule(context: Context) {
            val request = PeriodicWorkRequestBuilder<PlannedPaymentWorker>(24, TimeUnit.HOURS).build()
            WorkManager.getInstance(context).enqueueUniquePeriodicWork(
                WORK_NAME,
                ExistingPeriodicWorkPolicy.KEEP,
                request
            )
        }
    }
}
