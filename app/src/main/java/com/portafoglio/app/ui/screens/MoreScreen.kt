package com.portafoglio.app.ui.screens

import android.content.Intent
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.*
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import com.portafoglio.app.BuildConfig
import com.portafoglio.app.data.local.CategoryType
import com.portafoglio.app.sync.BankNotificationListenerService
import com.portafoglio.app.sync.EnableBankingClient
import com.portafoglio.app.ui.WalletViewModel
import com.portafoglio.app.ui.components.formatTime
import com.portafoglio.app.ui.security.BiometricHelper
import com.portafoglio.app.ui.theme.ExpenseRed
import com.portafoglio.app.ui.theme.ThemeMode
import com.portafoglio.app.ui.theme.WalletTeal
import kotlinx.coroutines.launch

@Composable
fun MoreScreen(viewModel: WalletViewModel) {
    val context = LocalContext.current
    val clipboardManager = LocalClipboardManager.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()

    val themeMode by viewModel.themeMode.collectAsState()
    val biometricLockEnabled by viewModel.biometricLockEnabled.collectAsState()
    val backgroundBankSyncEnabled by viewModel.backgroundBankSyncEnabled.collectAsState()
    val accounts by viewModel.accounts.collectAsState()
    val categories by viewModel.categories.collectAsState()
    val isSyncing by viewModel.isSyncingBank.collectAsState()
    val bankInstitutions by viewModel.bankInstitutions.collectAsState()
    val notificationLogs by viewModel.notificationLogs.collectAsState()
    val updateInfo by viewModel.updateInfo.collectAsState()
    val isCheckingUpdate by viewModel.isCheckingUpdate.collectAsState()
    val isDownloadingUpdate by viewModel.isDownloadingUpdate.collectAsState()

    var hasNotificationAccess by remember {
        mutableStateOf(BankNotificationListenerService.isPermissionGranted(context))
    }

    // Aggiorna lo stato del permesso quando l'utente torna dalle Impostazioni Android
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_RESUME) {
                hasNotificationAccess = BankNotificationListenerService.isPermissionGranted(context)
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    var appId by remember { mutableStateOf(EnableBankingClient.getAppId(context)) }
    var privateKeyPem by remember { mutableStateOf(EnableBankingClient.getPrivateKeyPem(context)) }
    val activeSessionId = remember(isSyncing) { EnableBankingClient.getActiveSessionId(context) }
    val activeInstName = remember(isSyncing) { EnableBankingClient.getActiveInstitutionName(context) }

    var showBankSetupDialog by remember { mutableStateOf(false) }
    var showBankPicker by remember { mutableStateOf(false) }
    var showManualAuthCodeDialog by remember { mutableStateOf(false) }
    var showImportCsvDialog by remember { mutableStateOf(false) }
    var showImportJsonDialog by remember { mutableStateOf(false) }
    var showCategoriesDialog by remember { mutableStateOf(false) }

    fun handlePemUri(uri: Uri?) {
        uri ?: return
        val content = runCatching {
            context.contentResolver.openInputStream(uri)?.bufferedReader()?.use { r -> r.readText() }
        }.getOrNull()
        if (!content.isNullOrBlank()) {
            privateKeyPem = content
            if (appId.isBlank()) {
                val displayName = runCatching {
                    context.contentResolver.query(uri, arrayOf(android.provider.OpenableColumns.DISPLAY_NAME), null, null, null)
                        ?.use { c -> if (c.moveToFirst()) c.getString(0) else null }
                }.getOrNull()
                val uuidRegex = Regex("[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}")
                val matchedUuid = uuidRegex.find(displayName.orEmpty())?.value
                    ?: uuidRegex.find(uri.lastPathSegment.orEmpty())?.value
                if (!matchedUuid.isNullOrBlank()) {
                    appId = matchedUuid
                }
            }
            viewModel.showMessage("Chiave .pem caricata!")
        } else {
            viewModel.showMessage("Impossibile leggere il file .pem")
        }
    }

    val pemFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri -> handlePemUri(uri) }

    val pemFallbackPicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.StartActivityForResult()
    ) { result -> handlePemUri(result.data?.data) }

    val jsonFilePicker = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.GetContent()
    ) { uri ->
        uri?.let {
            val content = runCatching {
                context.contentResolver.openInputStream(it)?.bufferedReader()?.use { r -> r.readText() }
            }.getOrNull()
            if (!content.isNullOrBlank()) {
                viewModel.importJsonBackup(content)
            } else {
                viewModel.showMessage("Impossibile leggere il file JSON")
            }
        }
    }

    val jsonBackupSaver = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        uri?.let {
            scope.launch {
                runCatching {
                    val json = viewModel.exportJson()
                    context.contentResolver.openOutputStream(it)?.bufferedWriter()?.use { w -> w.write(json) }
                        ?: error("OutputStream null")
                }.onSuccess {
                    viewModel.showMessage("Backup JSON salvato!")
                }.onFailure {
                    viewModel.showMessage("Errore salvataggio backup JSON")
                }
            }
        }
    }

    val csvExportSaver = rememberLauncherForActivityResult(
        contract = ActivityResultContracts.CreateDocument("text/csv")
    ) { uri ->
        uri?.let {
            scope.launch {
                runCatching {
                    val csv = viewModel.exportCsv()
                    context.contentResolver.openOutputStream(it)?.bufferedWriter()?.use { w -> w.write(csv) }
                        ?: error("OutputStream null")
                }.onSuccess {
                    viewModel.showMessage("Export CSV salvato!")
                }.onFailure {
                    viewModel.showMessage("Errore salvataggio CSV")
                }
            }
        }
    }

    LazyColumn(
        modifier = Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background),
        contentPadding = PaddingValues(16.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp)
    ) {
        item {
            Text("Banche & Impostazioni", style = MaterialTheme.typography.headlineMedium)
        }

        // Card 1: Auto-Sync da Notifiche App Bancarie
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(WalletTeal.copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.NotificationsActive, contentDescription = null, tint = WalletTeal)
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Auto-Sync Notifiche Bancarie", style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (hasNotificationAccess)
                                    "Permesso attivo. Le notifiche di Intesa, UniCredit, Revolut, Fineco, N26, PostePay, Google Wallet e Satispay aggiornano il saldo in automatico."
                                else
                                    "Attiva l'accesso alle notifiche per registrare spese ed entrate dalle notifiche delle tue app bancarie.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Button(
                        onClick = {
                            context.startActivity(Intent(Settings.ACTION_NOTIFICATION_LISTENER_SETTINGS))
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Text(if (hasNotificationAccess) "Gestisci Permesso Notifiche" else "Attiva Permesso Notifiche")
                    }

                    if (notificationLogs.isNotEmpty()) {
                        HorizontalDivider()
                        Text("Ultime notifiche rilevate:", style = MaterialTheme.typography.labelMedium)
                        notificationLogs.take(5).forEach { log ->
                            Text(
                                text = "• [${formatTime(log.timestamp)}] ${log.summary} → ${log.status}",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                maxLines = 2,
                                overflow = TextOverflow.Ellipsis
                            )
                        }
                    }
                }
            }
        }

        // Card 2: Collegamento Reale Open Banking PSD2 (Enable Banking)
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            modifier = Modifier
                                .size(40.dp)
                                .clip(CircleShape)
                                .background(Color(0xFF1E88E5).copy(alpha = 0.16f)),
                            contentAlignment = Alignment.Center
                        ) {
                            Icon(Icons.Rounded.AccountBalance, contentDescription = null, tint = Color(0xFF1E88E5))
                        }
                        Spacer(Modifier.width(12.dp))
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Open Banking PSD2 (Enable Banking)", style = MaterialTheme.typography.titleMedium)
                            Text(
                                if (activeSessionId.isNotBlank()) "Banca collegata: $activeInstName"
                                else "Collega il tuo conto bancario reale gratis per uso personale tramite Enable Banking PSD2.",
                                style = MaterialTheme.typography.bodyMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                    }

                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { showBankSetupDialog = true },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("1. API & Banca", fontSize = 12.sp)
                        }
                        Button(
                            onClick = { viewModel.syncBankAccountsNow(context) },
                            enabled = !isSyncing && activeSessionId.isNotBlank(),
                            modifier = Modifier.weight(1f)
                        ) {
                            if (isSyncing) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                            } else {
                                Text("2. Sincronizza", fontSize = 12.sp)
                            }
                        }
                    }
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Sync automatico ogni 6h", style = MaterialTheme.typography.bodyMedium)
                        Switch(
                            checked = backgroundBankSyncEnabled,
                            enabled = activeSessionId.isNotBlank(),
                            onCheckedChange = { viewModel.setBackgroundBankSyncEnabled(context, it) }
                        )
                    }
                    TextButton(
                        onClick = { showManualAuthCodeDialog = true },
                        modifier = Modifier.align(Alignment.End)
                    ) {
                        Text("Il browser non reindirizza? Incolla URL/codice", fontSize = 11.sp)
                    }
                }
            }
        }

        // Card 3: Dati, Export CSV & Backup JSON
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text("Dati & Backup", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                val dateTag = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
                                csvExportSaver.launch("portafoglio-$dateTag.csv")
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Esporta CSV", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                val dateTag = java.text.SimpleDateFormat("yyyy-MM-dd", java.util.Locale.US).format(java.util.Date())
                                jsonBackupSaver.launch("portafoglio-backup-$dateTag.json")
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Text("Backup JSON", fontSize = 12.sp)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = { showImportCsvDialog = true },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.UploadFile, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Importa CSV", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = { showImportJsonDialog = true },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Restore, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Ripristina JSON", fontSize = 12.sp)
                        }
                    }
                }
            }
        }

        // Card 4: Tema & Categorie
        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Text("Aspetto", style = MaterialTheme.typography.titleMedium)
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        ThemeMode.entries.forEach { mode ->
                            FilterChip(
                                selected = themeMode == mode,
                                onClick = { viewModel.setThemeMode(mode) },
                                label = { Text(mode.labelIt) }
                            )
                        }
                    }
                    HorizontalDivider()
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column(modifier = Modifier.weight(1f)) {
                            Text("Blocco con Biometria / PIN", fontWeight = FontWeight.Medium)
                            Text(
                                "Richiedi impronta o PIN all'apertura",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        Switch(
                            checked = biometricLockEnabled,
                            enabled = BiometricHelper.canAuthenticate(context),
                            onCheckedChange = { viewModel.setBiometricLockEnabled(it) }
                        )
                    }
                    HorizontalDivider()
                    Row(
                        modifier = Modifier
                            .fillMaxWidth()
                            .clickable { showCategoriesDialog = true }
                            .padding(vertical = 4.dp),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Text("Gestisci Categorie (${categories.size})", fontWeight = FontWeight.Medium)
                        Icon(Icons.Rounded.ChevronRight, contentDescription = null)
                    }
                }
            }
        }

        item {
            Card(
                shape = RoundedCornerShape(18.dp),
                colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface)
            ) {
                Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(
                        modifier = Modifier.fillMaxWidth(),
                        horizontalArrangement = Arrangement.SpaceBetween,
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Column {
                            Text("Aggiornamenti App", style = MaterialTheme.typography.titleMedium)
                            Text(
                                "Versione attuale: v${BuildConfig.VERSION_NAME} (build ${BuildConfig.VERSION_CODE})",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant
                            )
                        }
                        OutlinedButton(
                            onClick = { viewModel.checkForUpdates() },
                            enabled = !isCheckingUpdate && !isDownloadingUpdate
                        ) {
                            if (isCheckingUpdate) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp)
                            } else {
                                Text("Controlla", fontSize = 12.sp)
                            }
                        }
                    }
                    updateInfo?.let { info ->
                        HorizontalDivider()
                        Text(
                            "Nuova versione disponibile: v${info.versionName}",
                            fontWeight = FontWeight.SemiBold,
                            color = WalletTeal
                        )
                        Button(
                            onClick = { viewModel.downloadAndInstallUpdate(context) },
                            enabled = !isDownloadingUpdate,
                            modifier = Modifier.fillMaxWidth()
                        ) {
                            if (isDownloadingUpdate) {
                                CircularProgressIndicator(modifier = Modifier.size(16.dp), strokeWidth = 2.dp, color = Color.White)
                                Spacer(Modifier.width(8.dp))
                                Text("Download in corso...")
                            } else {
                                Icon(Icons.Rounded.SystemUpdate, contentDescription = null, modifier = Modifier.size(18.dp))
                                Spacer(Modifier.width(6.dp))
                                Text("Scarica e Installa v${info.versionName}")
                            }
                        }
                    }
                }
            }
        }

        item { Spacer(Modifier.height(72.dp)) }
    }

    // Dialog: Setup Enable Banking API & Carica Banche
    if (showBankSetupDialog) {
        AlertDialog(
            onDismissRequest = { showBankSetupDialog = false },
            title = { Text("Configura Enable Banking PSD2") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Inserisci Application ID e carica la chiave privata .pem generata su enablebanking.com (Redirect URL: https://portafoglio.app/callback):",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = appId,
                        onValueChange = { appId = it },
                        label = { Text("Application ID") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        OutlinedButton(
                            onClick = {
                                runCatching {
                                    pemFilePicker.launch("*/*")
                                }.onFailure { firstErr ->
                                    runCatching {
                                        val intent = Intent(Intent.ACTION_GET_CONTENT).apply {
                                            type = "*/*"
                                        }
                                        pemFallbackPicker.launch(Intent.createChooser(intent, "Seleziona file .pem"))
                                    }.onFailure {
                                        viewModel.showMessage("Selettore file non disponibile (${firstErr.javaClass.simpleName}): usa Incolla da Appunti")
                                    }
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.Key, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text(if (privateKeyPem.isBlank()) "File .pem" else "PEM ✓", fontSize = 12.sp)
                        }
                        OutlinedButton(
                            onClick = {
                                val clip = clipboardManager.getText()?.text
                                if (!clip.isNullOrBlank()) {
                                    privateKeyPem = clip
                                    viewModel.showMessage("Chiave PEM incollata dagli appunti!")
                                } else {
                                    viewModel.showMessage("Appunti vuoti")
                                }
                            },
                            modifier = Modifier.weight(1f)
                        ) {
                            Icon(Icons.Rounded.ContentPaste, contentDescription = null, modifier = Modifier.size(16.dp))
                            Spacer(Modifier.width(4.dp))
                            Text("Incolla PEM", fontSize = 12.sp)
                        }
                    }
                    OutlinedTextField(
                        value = privateKeyPem,
                        onValueChange = { privateKeyPem = it },
                        label = { Text("Oppure incolla chiave privata PEM") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    onClick = {
                        when {
                            appId.isBlank() -> viewModel.showMessage("Inserisci l'Application ID")
                            privateKeyPem.isBlank() -> viewModel.showMessage("Carica o incolla la chiave privata .pem")
                            else -> {
                                viewModel.loadEnableBankingInstitutions(context, appId, privateKeyPem)
                                showBankSetupDialog = false
                                showBankPicker = true
                            }
                        }
                    }
                ) { Text("Carica Banche IT") }
            },
            dismissButton = { TextButton(onClick = { showBankSetupDialog = false }) { Text("Annulla") } }
        )
    }

    // Dialog: Scegli Banca Reale da Enable Banking
    if (showBankPicker && bankInstitutions.isNotEmpty()) {
        var filterText by remember { mutableStateOf("") }
        val filtered = remember(bankInstitutions, filterText) {
            if (filterText.isBlank()) bankInstitutions
            else bankInstitutions.filter { it.name.contains(filterText, ignoreCase = true) }
        }
        AlertDialog(
            onDismissRequest = { showBankPicker = false },
            title = { Text("Scegli la tua Banca") },
            text = {
                Column {
                    OutlinedTextField(
                        value = filterText,
                        onValueChange = { filterText = it },
                        label = { Text("Cerca banca...") },
                        singleLine = true,
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(8.dp))
                    LazyColumn(modifier = Modifier.heightIn(max = 300.dp)) {
                        items(filtered) { inst ->
                            ListItem(
                                headlineContent = { Text(inst.name, fontWeight = FontWeight.Medium) },
                                supportingContent = { if (inst.bic.isNotBlank()) Text("BIC: ${inst.bic}") },
                                modifier = Modifier.clickable {
                                    viewModel.startEnableBankingLink(context, inst) { consentUrl ->
                                        runCatching {
                                            context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(consentUrl)))
                                        }.onFailure {
                                            viewModel.showMessage("Nessun browser disponibile per aprire il link di consenso")
                                        }
                                    }
                                    showBankPicker = false
                                }
                            )
                        }
                    }
                }
            },
            confirmButton = {},
            dismissButton = { TextButton(onClick = { showBankPicker = false }) { Text("Chiudi") } }
        )
    }

    // Dialog: Completa collegamento Enable Banking manualmente
    if (showManualAuthCodeDialog) {
        var callbackInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showManualAuthCodeDialog = false },
            title = { Text("Completa Collegamento") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Text(
                        "Dopo l'accesso in banca, se il browser si ferma su portafoglio.app/callback?code=..., copia l'intero URL dalla barra del browser e incollalo qui:",
                        style = MaterialTheme.typography.bodySmall
                    )
                    OutlinedTextField(
                        value = callbackInput,
                        onValueChange = { callbackInput = it },
                        label = { Text("URL di ritorno o codice") },
                        maxLines = 3,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = callbackInput.isNotBlank(),
                    onClick = {
                        val trimmed = callbackInput.trim()
                        val code = if (trimmed.contains("code=")) {
                            runCatching { Uri.parse(trimmed).getQueryParameter("code") }.getOrNull() ?: trimmed
                        } else {
                            trimmed
                        }
                        if (code.isNotBlank()) {
                            viewModel.completeEnableBankingAuth(context, code)
                            showManualAuthCodeDialog = false
                        }
                    }
                ) { Text("Completa") }
            },
            dismissButton = { TextButton(onClick = { showManualAuthCodeDialog = false }) { Text("Annulla") } }
        )
    }

    // Dialog: Importa CSV
    if (showImportCsvDialog) {
        var csvInput by remember { mutableStateOf("") }
        var targetAccountId by remember(accounts) { mutableStateOf(accounts.firstOrNull()?.id ?: 0L) }
        AlertDialog(
            onDismissRequest = { showImportCsvDialog = false },
            title = { Text("Importa CSV") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (accounts.isEmpty()) {
                        Text("Crea prima un conto nella schermata Home.")
                    } else {
                        Text("Conto di destinazione:", style = MaterialTheme.typography.labelMedium)
                        Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            accounts.take(3).forEach { acc ->
                                FilterChip(
                                    selected = targetAccountId == acc.id,
                                    onClick = { targetAccountId = acc.id },
                                    label = { Text(acc.name, fontSize = 11.sp) }
                                )
                            }
                        }
                        OutlinedTextField(
                            value = csvInput,
                            onValueChange = { csvInput = it },
                            label = { Text("Incolla CSV (ID,Data,Tipo,ImportoEUR,...)") },
                            maxLines = 6,
                            modifier = Modifier.fillMaxWidth()
                        )
                    }
                }
            },
            confirmButton = {
                Button(
                    enabled = accounts.isNotEmpty() && csvInput.isNotBlank(),
                    onClick = {
                        viewModel.importCsv(csvInput, targetAccountId)
                        showImportCsvDialog = false
                    }
                ) { Text("Importa") }
            },
            dismissButton = { TextButton(onClick = { showImportCsvDialog = false }) { Text("Annulla") } }
        )
    }

    // Dialog: Ripristina Backup JSON
    if (showImportJsonDialog) {
        var jsonInput by remember { mutableStateOf("") }
        AlertDialog(
            onDismissRequest = { showImportJsonDialog = false },
            title = { Text("Ripristina Backup JSON") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    OutlinedButton(
                        onClick = {
                            showImportJsonDialog = false
                            runCatching { jsonFilePicker.launch("*/*") }.onFailure {
                                viewModel.showMessage("Impossibile aprire il selettore file")
                            }
                        },
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Icon(Icons.Rounded.FolderOpen, contentDescription = null, modifier = Modifier.size(18.dp))
                        Spacer(Modifier.width(6.dp))
                        Text("Scegli file .json")
                    }
                    OutlinedTextField(
                        value = jsonInput,
                        onValueChange = { jsonInput = it },
                        label = { Text("Oppure incolla il contenuto JSON") },
                        maxLines = 6,
                        modifier = Modifier.fillMaxWidth()
                    )
                }
            },
            confirmButton = {
                Button(
                    enabled = jsonInput.isNotBlank(),
                    onClick = {
                        viewModel.importJsonBackup(jsonInput)
                        showImportJsonDialog = false
                    }
                ) { Text("Ripristina") }
            },
            dismissButton = { TextButton(onClick = { showImportJsonDialog = false }) { Text("Annulla") } }
        )
    }

    // Dialog: Gestisci Categorie
    if (showCategoriesDialog) {
        var catName by remember { mutableStateOf("") }
        var catType by remember { mutableStateOf(CategoryType.EXPENSE) }
        AlertDialog(
            onDismissRequest = { showCategoriesDialog = false },
            title = { Text("Categorie") },
            text = {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
                        OutlinedTextField(
                            value = catName,
                            onValueChange = { catName = it },
                            label = { Text("Nuova categoria") },
                            singleLine = true,
                            modifier = Modifier.weight(1f)
                        )
                        IconButton(onClick = {
                            if (catName.isNotBlank()) {
                                viewModel.saveCategory(catName, catType, "category", 0xFF00BFA5L)
                                catName = ""
                            }
                        }) {
                            Icon(Icons.Rounded.AddCircle, contentDescription = "Aggiungi", tint = WalletTeal)
                        }
                    }
                    Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        FilterChip(selected = catType == CategoryType.EXPENSE, onClick = { catType = CategoryType.EXPENSE }, label = { Text("Spesa") })
                        FilterChip(selected = catType == CategoryType.INCOME, onClick = { catType = CategoryType.INCOME }, label = { Text("Entrata") })
                    }
                    LazyColumn(modifier = Modifier.heightIn(max = 220.dp)) {
                        items(categories, key = { it.id }) { c ->
                            Row(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 4.dp),
                                horizontalArrangement = Arrangement.SpaceBetween,
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Text("${c.name} (${if (c.type == CategoryType.EXPENSE) "Spesa" else "Entrata"})", fontSize = 13.sp)
                                if (!c.isDefault) {
                                    IconButton(onClick = { viewModel.deleteCategory(c) }, modifier = Modifier.size(28.dp)) {
                                        Icon(Icons.Rounded.DeleteOutline, contentDescription = "Elimina", tint = ExpenseRed, modifier = Modifier.size(16.dp))
                                    }
                                }
                            }
                        }
                    }
                }
            },
            confirmButton = { TextButton(onClick = { showCategoriesDialog = false }) { Text("Chiudi") } }
        )
    }
}
