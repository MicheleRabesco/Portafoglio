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
import org.json.JSONArray
import org.json.JSONObject
import java.net.HttpURLConnection
import java.net.URL
import java.nio.charset.StandardCharsets
import java.security.KeyFactory
import java.security.PrivateKey
import java.security.Signature
import java.security.spec.PKCS8EncodedKeySpec
import java.text.SimpleDateFormat
import java.util.Base64
import java.util.Calendar
import java.util.Locale
import java.util.TimeZone
import java.util.UUID

data class EnableBankingInstitution(
    val name: String,
    val country: String,
    val bic: String
)

/**
 * Client reale per Enable Banking PSD2 Open Banking API (gratuito in Restricted Production Mode per uso personale).
 * Documentazione: https://enablebanking.com/docs/api/reference/
 */
object EnableBankingClient {

    private const val BASE_URL = "https://api.enablebanking.com"
    private const val PREFS_NAME = "portafoglio_eb_prefs_encrypted"
    private const val KEY_APP_ID = "eb_app_id"
    private const val KEY_PRIVATE_KEY_PEM = "eb_private_key_pem"
    private const val KEY_SESSION_ID = "eb_session_id"
    private const val KEY_INSTITUTION_NAME = "eb_institution_name"
    private const val KEY_ACCOUNT_UIDS = "eb_account_uids"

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

    fun saveCredentials(context: Context, appId: String, privateKeyPem: String) {
        prefs(context).edit()
            .putString(KEY_APP_ID, appId.trim())
            .putString(KEY_PRIVATE_KEY_PEM, privateKeyPem.trim())
            .apply()
    }

    fun getAppId(context: Context): String =
        prefs(context).getString(KEY_APP_ID, "") ?: ""

    fun getPrivateKeyPem(context: Context): String =
        prefs(context).getString(KEY_PRIVATE_KEY_PEM, "") ?: ""

    fun getActiveSessionId(context: Context): String =
        prefs(context).getString(KEY_SESSION_ID, "") ?: ""

    fun getActiveInstitutionName(context: Context): String =
        prefs(context).getString(KEY_INSTITUTION_NAME, "") ?: ""

    private fun getSavedAccountUids(context: Context): List<String> {
        val raw = prefs(context).getString(KEY_ACCOUNT_UIDS, "") ?: ""
        return raw.split(",").map { it.trim() }.filter { it.isNotBlank() }
    }

    private fun saveSession(context: Context, sessionId: String, institutionName: String, accountUids: List<String>) {
        prefs(context).edit()
            .putString(KEY_SESSION_ID, sessionId)
            .putString(KEY_INSTITUTION_NAME, institutionName)
            .putString(KEY_ACCOUNT_UIDS, accountUids.joinToString(","))
            .apply()
    }

    internal fun parsePkcs8PrivateKey(pem: String): PrivateKey {
        val normalized = pem.trim()
        require(!normalized.contains("BEGIN RSA PRIVATE KEY")) {
            "La chiave è in formato PKCS#1. Enable Banking genera chiavi PKCS#8 (BEGIN PRIVATE KEY)."
        }
        val base64 = normalized
            .replace("-----BEGIN PRIVATE KEY-----", "")
            .replace("-----END PRIVATE KEY-----", "")
            .replace("\\s+".toRegex(), "")
        require(base64.isNotBlank()) { "Chiave privata PEM mancante o non valida." }
        val keyBytes = Base64.getDecoder().decode(base64)
        return KeyFactory.getInstance("RSA").generatePrivate(PKCS8EncodedKeySpec(keyBytes))
    }

    internal fun createJwt(appId: String, privateKeyPem: String, nowSeconds: Long = System.currentTimeMillis() / 1000L): String {
        val encoder = Base64.getUrlEncoder().withoutPadding()
        val headerJson = JSONObject().apply {
            put("typ", "JWT")
            put("alg", "RS256")
            put("kid", appId.trim())
        }.toString()
        val payloadJson = JSONObject().apply {
            put("iss", "enablebanking.com")
            put("aud", "api.enablebanking.com")
            put("iat", nowSeconds)
            put("exp", nowSeconds + 3600L)
        }.toString()

        val headerB64 = encoder.encodeToString(headerJson.toByteArray(StandardCharsets.UTF_8))
        val payloadB64 = encoder.encodeToString(payloadJson.toByteArray(StandardCharsets.UTF_8))
        val signingInput = "$headerB64.$payloadB64"

        val privateKey = parsePkcs8PrivateKey(privateKeyPem)
        val signature = Signature.getInstance("SHA256withRSA").apply {
            initSign(privateKey)
            update(signingInput.toByteArray(StandardCharsets.UTF_8))
        }.sign()
        val signatureB64 = encoder.encodeToString(signature)
        return "$signingInput.$signatureB64"
    }

    suspend fun fetchItalianInstitutions(appId: String, privateKeyPem: String): List<EnableBankingInstitution> =
        withContext(Dispatchers.IO) {
            val jwt = createJwt(appId, privateKeyPem)
            val resp = request("GET", "$BASE_URL/aspsps?country=IT", jwt, null)
            val arr = JSONObject(resp).optJSONArray("aspsps") ?: JSONArray()
            val list = mutableListOf<EnableBankingInstitution>()
            for (i in 0 until arr.length()) {
                val obj = arr.getJSONObject(i)
                list.add(
                    EnableBankingInstitution(
                        name = obj.getString("name"),
                        country = obj.optString("country", "IT"),
                        bic = obj.optString("bic", "")
                    )
                )
            }
            list.sortedBy { it.name }
        }

    suspend fun createBankConsentLink(
        context: Context,
        institution: EnableBankingInstitution
    ): String = withContext(Dispatchers.IO) {
        val appId = getAppId(context)
        val pem = getPrivateKeyPem(context)
        require(appId.isNotBlank() && pem.isNotBlank()) {
            "Configura prima Application ID e chiave privata .pem Enable Banking."
        }
        val jwt = createJwt(appId, pem)
        val cal = Calendar.getInstance(TimeZone.getTimeZone("UTC")).apply { add(Calendar.DAY_OF_YEAR, 90) }
        val isoFormat = SimpleDateFormat("yyyy-MM-dd'T'HH:mm:ss'Z'", Locale.US).apply {
            timeZone = TimeZone.getTimeZone("UTC")
        }
        val body = JSONObject().apply {
            put("access", JSONObject().apply { put("valid_until", isoFormat.format(cal.time)) })
            put("aspsp", JSONObject().apply {
                put("name", institution.name)
                put("country", institution.country)
            })
            put("state", UUID.randomUUID().toString())
            put("redirect_url", "portafoglio://callback")
            put("psu_type", "personal")
        }.toString()

        val resp = request("POST", "$BASE_URL/auth", jwt, body)
        JSONObject(resp).getString("url")
    }

    suspend fun completeBankAuth(
        context: Context,
        authCode: String,
        repo: WalletRepository
    ): Int = withContext(Dispatchers.IO) {
        val appId = getAppId(context)
        val pem = getPrivateKeyPem(context)
        require(appId.isNotBlank() && pem.isNotBlank()) {
            "Credenziali Enable Banking mancanti."
        }
        val jwt = createJwt(appId, pem)
        val body = JSONObject().apply { put("code", authCode) }.toString()
        val resp = JSONObject(request("POST", "$BASE_URL/sessions", jwt, body))
        val sessionId = resp.getString("session_id")
        val aspspName = resp.optJSONObject("aspsp")?.optString("name").orEmpty().ifBlank { "Banca PSD2" }
        val accountsArr = resp.optJSONArray("accounts") ?: JSONArray()
        val uids = mutableListOf<String>()
        for (i in 0 until accountsArr.length()) {
            val uid = accountsArr.getJSONObject(i).optString("uid")
            if (uid.isNotBlank()) uids.add(uid)
        }
        saveSession(context, sessionId, aspspName, uids)
        syncLinkedBankAccounts(context, repo)
    }

    suspend fun syncLinkedBankAccounts(
        context: Context,
        repo: WalletRepository
    ): Int = withContext(Dispatchers.IO) {
        val appId = getAppId(context)
        val pem = getPrivateKeyPem(context)
        val sessionId = getActiveSessionId(context)
        val uids = getSavedAccountUids(context)
        val instName = getActiveInstitutionName(context).ifBlank { "Banca PSD2" }
        require(appId.isNotBlank() && pem.isNotBlank() && sessionId.isNotBlank() && uids.isNotEmpty()) {
            "Configura Enable Banking e collega prima una banca."
        }

        val jwt = createJwt(appId, pem)
        val sdf = SimpleDateFormat("yyyy-MM-dd", Locale.US)
        var syncedCount = 0

        for (uid in uids) {
            val balResp = JSONObject(request("GET", "$BASE_URL/accounts/$uid/balances", jwt, null))
            val balances = balResp.optJSONArray("balances") ?: continue
            var balanceCents = 0L
            if (balances.length() > 0) {
                val amountStr = balances.getJSONObject(0)
                    .getJSONObject("balance_amount")
                    .getString("amount")
                balanceCents = kotlin.math.round((amountStr.toDoubleOrNull() ?: 0.0) * 100.0).toLong()
            }

            val existing = repo.findAccountByBankPackage("enablebanking:$uid")
            val localAccountId = if (existing != null) {
                repo.updateSyncedBankBalance(existing.id, balanceCents)
                existing.id
            } else {
                repo.saveAccount(
                    AccountEntity(
                        name = "$instName (${uid.take(4)})",
                        type = AccountType.BANK,
                        balanceCents = balanceCents,
                        colorHex = 0xFF1E88E5,
                        iconName = "account_balance",
                        bankPackageName = "enablebanking:$uid",
                        bankName = instName,
                        lastSyncedAt = System.currentTimeMillis()
                    )
                )
            }

            val txResp = JSONObject(request("GET", "$BASE_URL/accounts/$uid/transactions", jwt, null))
            val transactions = txResp.optJSONArray("transactions")
            if (transactions != null) {
                for (j in 0 until minOf(transactions.length(), 40)) {
                    val tObj = transactions.getJSONObject(j)
                    val amt = tObj.getJSONObject("transaction_amount").getString("amount").toDoubleOrNull() ?: continue
                    val cents = kotlin.math.abs(kotlin.math.round(amt * 100.0).toLong())
                    if (cents == 0L) continue

                    val indicator = tObj.optString("credit_debit_indicator", "")
                    val type = when (indicator.uppercase()) {
                        "CRDT" -> TransactionType.INCOME
                        "DBIT" -> TransactionType.EXPENSE
                        else -> if (amt >= 0) TransactionType.INCOME else TransactionType.EXPENSE
                    }

                    val merchant = tObj.optJSONObject("creditor")?.optString("name").orEmpty()
                        .ifBlank { tObj.optJSONObject("debtor")?.optString("name").orEmpty() }
                        .ifBlank { tObj.optJSONArray("remittance_information")?.optString(0).orEmpty() }
                        .ifBlank { instName }

                    val dateStr = tObj.optString("booking_date", "")
                    val rawTxId = tObj.optString("entry_reference")
                        .ifBlank { tObj.optString("transaction_id") }
                        .ifBlank { "${dateStr}_${cents}_${merchant.take(16)}" }
                    val externalId = "eb:$uid:$rawTxId"
                    if (repo.existsByExternalId(externalId)) continue

                    val ts = runCatching { sdf.parse(dateStr)?.time }.getOrNull() ?: System.currentTimeMillis()
                    val catId = repo.findBestCategoryId(type, merchant)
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

    private fun request(method: String, urlStr: String, jwt: String, jsonBody: String?): String {
        val conn = (URL(urlStr).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 15_000
            setRequestProperty("Accept", "application/json")
            setRequestProperty("Content-Type", "application/json")
            setRequestProperty("Authorization", "Bearer $jwt")
            doInput = true
            if (jsonBody != null) {
                doOutput = true
                outputStream.use { it.write(jsonBody.toByteArray(StandardCharsets.UTF_8)) }
            }
        }
        val code = conn.responseCode
        val stream = if (code in 200..299) conn.inputStream else conn.errorStream
        val responseText = stream?.bufferedReader()?.use { it.readText() } ?: ""
        if (code !in 200..299) {
            throw IllegalStateException("Errore Enable Banking ($code): ${responseText.take(180)}")
        }
        return responseText
    }
}
