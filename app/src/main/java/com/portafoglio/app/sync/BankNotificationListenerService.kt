package com.portafoglio.app.sync

import android.app.Notification
import android.content.ComponentName
import android.content.Context
import android.provider.Settings
import android.service.notification.NotificationListenerService
import android.service.notification.StatusBarNotification
import com.portafoglio.app.PortafoglioApplication
import com.portafoglio.app.data.local.TransactionEntity
import com.portafoglio.app.data.local.TransactionType
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch

data class NotificationLogEntry(
    val timestamp: Long,
    val packageName: String,
    val summary: String,
    val status: String
)

object NotificationSyncLog {
    private val _entries = MutableStateFlow<List<NotificationLogEntry>>(emptyList())
    val entries: StateFlow<List<NotificationLogEntry>> = _entries.asStateFlow()

    fun add(packageName: String, summary: String, status: String) {
        val entry = NotificationLogEntry(
            timestamp = System.currentTimeMillis(),
            packageName = packageName,
            summary = summary,
            status = status
        )
        _entries.value = (listOf(entry) + _entries.value).take(20)
    }
}

class NotificationDeduplicator(private val windowMillis: Long = 120_000L) {
    private val recent = mutableMapOf<Pair<TransactionType, Long>, Long>()

    @Synchronized
    fun isDuplicate(type: TransactionType, amountCents: Long, nowMillis: Long = System.currentTimeMillis()): Boolean {
        val iterator = recent.entries.iterator()
        while (iterator.hasNext()) {
            if (nowMillis - iterator.next().value > windowMillis) {
                iterator.remove()
            }
        }
        val key = type to amountCents
        val lastSeen = recent[key]
        if (lastSeen != null && nowMillis - lastSeen <= windowMillis) {
            return true
        }
        recent[key] = nowMillis
        return false
    }
}

class BankNotificationListenerService : NotificationListenerService() {

    private val serviceScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val deduplicator = NotificationDeduplicator()

    override fun onNotificationPosted(sbn: StatusBarNotification?) {
        val notification = sbn?.notification ?: return
        val pkg = sbn.packageName ?: return

        val extras = notification.extras ?: return
        val title = extras.getCharSequence(Notification.EXTRA_TITLE)?.toString()
        val text = extras.getCharSequence(Notification.EXTRA_TEXT)?.toString()
            ?: extras.getCharSequence(Notification.EXTRA_BIG_TEXT)?.toString()

        val app = applicationContext as? PortafoglioApplication ?: return
        val repo = app.repository

        serviceScope.launch {
            val linkedAccount = repo.findAccountByBankPackage(pkg)
            val isKnownBank = BankNotificationParser.isSupportedBankPackage(pkg)
            if (!isKnownBank && linkedAccount == null) return@launch

            val parsed = BankNotificationParser.parse(
                packageName = pkg,
                title = title,
                text = text,
                customBankName = linkedAccount?.name
            )
            if (parsed == null) {
                NotificationSyncLog.add(
                    packageName = pkg,
                    summary = listOfNotNull(title, text).joinToString(" ").take(60),
                    status = "Ignorata (nessun importo € rilevato)"
                )
                return@launch
            }

            val now = System.currentTimeMillis()
            if (deduplicator.isDuplicate(parsed.type, parsed.amountCents, now) ||
                repo.existsRecentSimilar(parsed.type, parsed.amountCents, now - 120_000L)
            ) {
                NotificationSyncLog.add(
                    packageName = pkg,
                    summary = "${parsed.merchant} (${String.format("%.2f", parsed.amountCents / 100.0)} €)",
                    status = "Ignorata (duplicato recente)"
                )
                return@launch
            }

            val account = linkedAccount ?: repo.getFirstBankOrDefaultAccount()
            if (account == null) {
                NotificationSyncLog.add(
                    packageName = pkg,
                    summary = "${parsed.merchant} (${parsed.amountCents / 100.0} €)",
                    status = "Nessun conto creato in Portafoglio"
                )
                return@launch
            }

            val catId = repo.findBestCategoryId(parsed.type, "${parsed.merchant} ${parsed.rawText}")
            repo.recordTransaction(
                TransactionEntity(
                    type = parsed.type,
                    amountCents = parsed.amountCents,
                    accountId = account.id,
                    categoryId = catId,
                    merchant = parsed.merchant,
                    note = "Auto-sync ${parsed.bankName}: ${parsed.rawText.take(60)}",
                    timestamp = System.currentTimeMillis(),
                    isAutoSynced = true
                )
            )
            repo.updateLastSyncedAt(account.id)
            NotificationSyncLog.add(
                packageName = pkg,
                summary = "${parsed.merchant}: ${String.format("%.2f", parsed.amountCents / 100.0)} €",
                status = "Registrata su ${account.name}"
            )
        }
    }

    companion object {
        fun isPermissionGranted(context: Context): Boolean {
            val enabledListeners = Settings.Secure.getString(
                context.contentResolver,
                "enabled_notification_listeners"
            ) ?: return false
            val componentName = ComponentName(context, BankNotificationListenerService::class.java)
            return enabledListeners.contains(componentName.flattenToString())
        }
    }
}
