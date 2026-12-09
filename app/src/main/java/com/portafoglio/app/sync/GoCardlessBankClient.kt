package com.portafoglio.app.sync

import android.content.Context
import android.content.SharedPreferences
import androidx.security.crypto.EncryptedSharedPreferences
import androidx.security.crypto.MasterKeys
import com.portafoglio.app.data.local.AccountEntity
import com.portafoglio.app.data.local.AccountType
import com.portafoglio.app.data.local.TransactionEntity
import com.portafoglio.app.data.local.TransactionType
import com.portafoglio.app.data.repository.WalletRepository
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.text.SimpleDateFormat
import java.util.Locale

data class GoCardlessInstitution(
    val id: String,
    val name: String,
    val bic: String
)

/**
 * Client reale per GoCardless Bank Account Data (ex-Nordigen) PSD2 Open Banking API.
 * Documentazione: https://developer.gocardless.com/bank-account-data/overview
 */
object GoCardlessBankClient {

    private const val BASE_URL = "https://bankaccountdata.gocardless.com/api/v2"
    private const val PREFS_NAME = "portafoglio_bank_prefs_encrypted"
    private const val KEY_SECRET_ID = "gc_secret_id"
    private const val KEY_SECRET_KEY = "gc_secret_key"
    private const val KEY_REQUISITION_ID = "gc_requisition_id"
    private const val KEY_INSTITUTION_NAME = "gc_institution_name"

    @Volatile
    private var cachedPrefs: SharedPreferences? = null

    private fun prefs(context: Context): SharedPreferences {
        return cachedPrefs ?: synchronized(this) {
            cachedPrefs ?: run {
                val masterKeyAlias = MasterKeys.getOrCreate(MasterKeys.AES256_GCM_SPEC)
                EncryptedSharedPreferences.create(
                    PREFS_NAME,
                    masterKeyAlias,
                    context.applicationContext,
                    EncryptedSharedPreferences.PrefKeyEncryptionScheme.AES256_SIV,
                    EncryptedSharedPreferences.PrefValueEncryptionScheme.AES256_GCM
                ).also { cachedPrefs = it }
            }
        }
    }

    fun saveCredentials(context: Context, secretId: String, secretKey: String) {
        prefs(context).edit()
            .putString(KEY_SECRET_ID, secretId.trim())
            .putString(KEY_SECRET_KEY, secretKey.trim())
            .apply()
    }

    fun getSecretId(context: Context): String =
        prefs(context).getString(KEY_SECRET_ID, "") ?: ""

    fun getSecretKey(context: Context): String =
        prefs(context).getString(KEY_SECRET_KEY, "") ?: ""

    fun getActiveRequisitionId(context: Context): String =
        prefs(context).getString(KEY_REQUISITION_ID, "") ?: ""

    fun getActiveInstitutionName(context: Context): String =
        prefs(context).getString(KEY_INSTITUTION_NAME, "") ?: ""

    private fun saveRequisition(context: Context, reqId: String, institutionName: String) {
        prefs(context).edit()
            .putString(KEY_REQUISITION_ID, reqId)
            .putString(KEY_INSTITUTION_NAME, institutionName)
            .apply()
    }

    suspend fun obtainAccessToken(secretId: String, secretKey: String): String = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("secret_id", secretId)
            put("secret_key", secretKey)
        }.toString()
        val resp = request("POST", "$BASE_URL/token/new/", null, body)
        JSONObject(resp).getString("access")
    }

    suspend fun fetchItalianInstitutions(token: String): List<GoCardlessInstitution> = withContext(Dispatchers.IO) {
        val resp = request("GET", "$BASE_URL/institutions/?country=it", token, null)
        val arr = org.json.JSONArray(resp)
        val list = mutableListOf<GoCardlessInstitution>()
        for (i in 0 until arr.length()) {
            val obj = arr.getJSONObject(i)
            list.add(
                GoCardlessInstitution(
                    id = obj.getString("id"),
                    name = obj.getString("name"),
                    bic = obj.optString("bic", "")
                )
            )
        }
        list.sortedBy { it.name }
    }

    suspend fun createBankConsentLink(
        context: Context,
        token: String,
        institution: GoCardlessInstitution
    ): String = withContext(Dispatchers.IO) {
        val body = JSONObject().apply {
            put("redirect", "portafoglio://callback")
            put("institution_id", institution.id)
            put("user_language", "IT")
        }.toString()
        val resp = request("POST", "$BASE_URL/requisitions/", token, body)
        val json = JSONObject(resp)
        val reqId = json.getString("id")
        saveRequisition(context, reqId, institution.name)
        json.getString("link")
    }

    suspend fun syncLinkedBankAccounts(
        context: Context,
        repo: WalletRepository
    ): Int = withContext(Dispatchers.IO) {
        val secretId = getSecretId(context)
        val secretKey = getSecretKey(context)
        val reqId = getActiveRequisitionId(context)
        val instName = getActiveInstitutionName(context).ifBlank { "Banca PSD2" }
        require(secretId.isNotBlank() && secretKey.isNotBlank() && reqId.isNotBlank()) {
            "Configura prima le credenziali GoCardless e collega una banca."
        }

        val token = obtainAccessToken(secretId, secretKey)
        val reqResp = JSONObject(request("GET", "$BASE_URL/requisitions/$reqId/", token, null))
        val accountsArr = reqResp.getJSONArray("accounts")
        var syncedCount = 0

        for (i in 0 until accountsArr.length()) {
            val gcAccountId = accountsArr.getString(i)
            val balResp = JSONObject(request("GET", "$BASE_URL/accounts/$gcAccountId/balances/", token, null))
            val balances = balResp.optJSONArray("balances") ?: continue
            var balanceCents = 0L
            if (balances.length() > 0) {
                val amountStr = balances.getJSONObject(0)
                    .getJSONObject("balanceAmount")
                    .getString("amount")
                balanceCents = kotlin.math.round((amountStr.toDoubleOrNull() ?: 0.0) * 100.0).toLong()
            }

            val existing = repo.findAccountByBankPackage("gocardless:$gcAccountId")
            val localAccountId = if (existing != null) {
                repo.updateSyncedBankBalance(existing.id, balanceCents)
                existing.id
            } else {
                repo.saveAccount(
                    AccountEntity(
                        name = "$instName (${gcAccountId.take(4)})",
                        type = AccountType.BANK,
                        balanceCents = balanceCents,
                        colorHex = 0xFF1E88E5,
                        iconName = "account_balance",
                        bankPackageName = "gocardless:$gcAccountId",
                        bankName = instName,
                        lastSyncedAt = System.currentTimeMillis()
                    )
                )
            }

            // Importa ultimi movimenti prenotati con deduplicazione tramite externalId
            val txResp = JSONObject(request("GET", "$BASE_URL/accounts/$gcAccountId/transactions/", token, null))
            val booked = txResp.optJSONObject("transactions")?.optJSONArray("booked")
            val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
            if (booked != null) {
                for (j in 0 until minOf(booked.length(), 30)) {
                    val tObj = booked.getJSONObject(j)
                    val amt = tObj.getJSONObject("transactionAmount").getString("amount").toDoubleOrNull() ?: continue
                    val cents = kotlin.math.abs(kotlin.math.round(amt * 100.0).toLong())
                    if (cents == 0L) continue
                    val type = if (amt >= 0) TransactionType.INCOME else TransactionType.EXPENSE
                    val merchant = tObj.optString("creditorName")
                        .ifBlank { tObj.optString("debtorName") }
                        .ifBlank { tObj.optString("remittanceInformationUnstructured", instName) }
                    val dateStr = tObj.optString("bookingDate", "")
                    val rawTxId = tObj.optString("transactionId").ifBlank {
                        tObj.optString("internalTransactionId").ifBlank { "${dateStr}_${cents}_${merchant.take(16)}" }
                    }
                    val externalId = "gc:$gcAccountId:$rawTxId"
                    if (repo.existsByExternalId(externalId)) continue

                    val ts = runCatching { sdf.parse(dateStr)?.time }.getOrNull() ?: System.currentTimeMillis()
                    val catId = repo.findBestCategoryId(type, merchant)
                    // Inserisci direttamente senza alterare il saldo già sincronizzato da GoCardless
                    repo.recordTransactionWithoutBalanceChange(
                        TransactionEntity(
                            type = type,
                            amountCents = cents,
                            accountId = localAccountId,
                            categoryId = catId,
                            merchant = merchant.take(40),
                            note = "PSD2 $instName",
                            timestamp = ts,
                            isAutoSynced = true,
                            externalId = externalId
                        )
                    )
                }
            }
            syncedCount++
        }
        syncedCount
    }

    private fun request(method: String, urlStr: String, token: String?, jsonBody: String?): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "application/json")
            if (token != null) setRequestProperty("Authorization", "Bearer $token")
            doInput = true
            if (jsonBody != null) {
                doOutput = true
                outputStream.use { it.write(jsonBody.toByteArray(Charsets.UTF_8)) }
            }
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val responseText = stream?.bufferedReader()?.use { it.readText() } ?: ""
        if (code !in 200..299) {
            throw IllegalStateException("Errore GoCardless ($code): ${responseText.take(180)}")
        }
        return responseText
    }
}
