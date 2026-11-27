package com.cardpulse.tracker

import android.Manifest
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.provider.Telephony
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        setContent {
            MaterialTheme(
                colorScheme = lightColorScheme(
                    primary = Color(0xFF047857),
                    background = Color(0xFFF8FAFC),
                    surface = Color.White
                )
            ) {
                CardPulseScreen()
            }
        }
    }
}

@Composable
fun CardPulseScreen() {
    val context = LocalContext.current
    val repo = remember { TransactionRepository(context) }

    var activeTab by remember { mutableIntStateOf(0) }
    var startingLimitPkr by remember { mutableDoubleStateOf(repo.getStartingLimitPkr()) }
    var transactions by remember { mutableStateOf(repo.getTransactions()) }
    var selectedCurrency by remember { mutableStateOf(repo.getSelectedCurrency()) }
    var senderFilter by remember { mutableStateOf(repo.getSenderFilter()) }
    var showClearDialog by remember { mutableStateOf(false) }

    var hasSmsPermission by remember {
        mutableStateOf(
            ContextCompat.checkSelfPermission(context, Manifest.permission.RECEIVE_SMS) == PackageManager.PERMISSION_GRANTED &&
                ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) == PackageManager.PERMISSION_GRANTED
        )
    }

    val permissionLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { grants ->
        hasSmsPermission = grants[Manifest.permission.RECEIVE_SMS] == true &&
            grants[Manifest.permission.READ_SMS] == true
    }

    DisposableEffect(Unit) {
        val receiver = object : BroadcastReceiver() {
            override fun onReceive(c: Context?, intent: Intent?) {
                transactions = repo.getTransactions()
            }
        }
        val filter = IntentFilter(SmsBroadcastReceiver.ACTION_TRANSACTIONS_UPDATED)
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            context.registerReceiver(receiver, filter, Context.RECEIVER_NOT_EXPORTED)
        } else {
            @Suppress("DEPRECATION")
            context.registerReceiver(receiver, filter)
        }
        onDispose { context.unregisterReceiver(receiver) }
    }

    val totalSpentPkr = transactions.sumOf { it.amountPkr }
    val remainingLimitPkr = (startingLimitPkr - totalSpentPkr).coerceAtLeast(0.0)

    Scaffold(
        topBar = {
            Column(modifier = Modifier.background(Color.White)) {
                Row(
                    modifier = Modifier
                        .fillMaxWidth()
                        .padding(horizontal = 16.dp, vertical = 14.dp),
                    horizontalArrangement = Arrangement.SpaceBetween,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text("CardPulse", style = MaterialTheme.typography.titleLarge, fontWeight = FontWeight.Bold)
                    if (!hasSmsPermission) {
                        OutlinedButton(onClick = {
                            val perms = mutableListOf(
                                Manifest.permission.RECEIVE_SMS,
                                Manifest.permission.READ_SMS
                            )
                            if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
                                perms.add(Manifest.permission.POST_NOTIFICATIONS)
                            }
                            permissionLauncher.launch(perms.toTypedArray())
                        }) {
                            Text("Enable SMS Reading")
                        }
                    } else {
                        TextButton(onClick = {
                            val imported = scanInboxForHblSms(context, repo, senderFilter)
                            if (imported > 0) transactions = repo.getTransactions()
                        }) {
                            Text("Sync Inbox")
                        }
                    }
                }
                TabRow(selectedTabIndex = activeTab) {
                    Tab(selected = activeTab == 0, onClick = { activeTab = 0 }, text = { Text("Dashboard") })
                    Tab(selected = activeTab == 1, onClick = { activeTab = 1 }, text = { Text("SMS Test") })
                }
            }
        }
    ) { padding ->
        if (activeTab == 0) {
            LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp),
                verticalArrangement = Arrangement.spacedBy(12.dp)
            ) {
                item {
                    Surface(
                        shape = RoundedCornerShape(12.dp),
                        border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                        color = Color.White
                    ) {
                        Column(modifier = Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                            Text("Remaining Credit Limit", style = MaterialTheme.typography.labelMedium, color = Color(0xFF64748B))
                            Text(
                                CurrencyConverter.formatCurrency(remainingLimitPkr, selectedCurrency),
                                style = MaterialTheme.typography.headlineMedium,
                                fontWeight = FontWeight.Bold
                            )
                            Text(
                                "Spent: ${CurrencyConverter.formatCurrency(totalSpentPkr, selectedCurrency)} / Limit: ${CurrencyConverter.formatCurrency(startingLimitPkr, selectedCurrency)}",
                                style = MaterialTheme.typography.bodySmall,
                                color = Color(0xFF475569)
                            )
                            Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                                SupportedCurrency.entries.take(4).forEach { cur ->
                                    FilterChip(
                                        selected = selectedCurrency == cur,
                                        onClick = {
                                            selectedCurrency = cur
                                            repo.setSelectedCurrency(cur)
                                        },
                                        label = { Text(cur.code) }
                                    )
                                }
                            }
                            if (transactions.isNotEmpty()) {
                                OutlinedButton(
                                    onClick = { showClearDialog = true },
                                    colors = ButtonDefaults.outlinedButtonColors(contentColor = Color(0xFFDC2626))
                                ) {
                                    Text("Clear Purchase History")
                                }
                            }
                        }
                    }
                }

                items(transactions, key = { it.id }) { tx ->
                    Surface(
                        shape = RoundedCornerShape(10.dp),
                        border = BorderStroke(1.dp, Color(0xFFE2E8F0)),
                        color = Color.White
                    ) {
                        Row(
                            modifier = Modifier
                                .fillMaxWidth()
                                .padding(14.dp),
                            horizontalArrangement = Arrangement.SpaceBetween,
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Column(modifier = Modifier.weight(1f)) {
                                Text(tx.merchant, fontWeight = FontWeight.SemiBold)
                                Text(
                                    "${tx.dateLabel} · ${tx.sender}",
                                    style = MaterialTheme.typography.bodySmall,
                                    color = Color(0xFF64748B)
                                )
                            }
                            Column(horizontalAlignment = Alignment.End) {
                                Text(
                                    CurrencyConverter.formatCurrency(tx.amountPkr, selectedCurrency),
                                    fontWeight = FontWeight.SemiBold
                                )
                                TextButton(onClick = {
                                    repo.deleteTransaction(tx.id)
                                    transactions = repo.getTransactions()
                                }) {
                                    Text("Delete", color = Color(0xFFDC2626))
                                }
                            }
                        }
                    }
                }
            }
        } else {
            SmsSimulatorTab(
                senderFilter = senderFilter,
                onFilterChange = {
                    senderFilter = it
                    repo.setSenderFilter(it)
                },
                onAddTransaction = { parsed ->
                    repo.addTransaction(parsed)
                    transactions = repo.getTransactions()
                    activeTab = 0
                },
                modifier = Modifier
                    .fillMaxSize()
                    .padding(padding)
                    .padding(16.dp)
            )
        }
    }

    if (showClearDialog) {
        AlertDialog(
            onDismissRequest = { showClearDialog = false },
            title = { Text("New Billing Cycle Reset") },
            text = {
                Text("Delete all ${transactions.size} tracked purchases? Your starting limit will stay unchanged.")
            },
            confirmButton = {
                TextButton(
                    onClick = {
                        repo.clearPurchaseHistory()
                        transactions = repo.getTransactions()
                        showClearDialog = false
                    }
                ) {
                    Text("Delete All", color = Color(0xFFDC2626))
                }
            },
            dismissButton = {
                TextButton(onClick = { showClearDialog = false }) {
                    Text("Cancel")
                }
            }
        )
    }
}

@Composable
fun SmsSimulatorTab(
    senderFilter: String,
    onFilterChange: (String) -> Unit,
    onAddTransaction: (ParsedTransaction) -> Unit,
    modifier: Modifier = Modifier
) {
    var senderInput by remember { mutableStateOf("14250") }
    var smsBody by remember {
        mutableStateOf(
            "Dear Customer, Your HBL CreditCard (ending with 1948) has been charged at BIN HASHIM PHARMACY for PKR-7,609.00 on 21/Nov/2026."
        )
    }
    var evaluation by remember { mutableStateOf<ParseEvaluation?>(null) }

    Column(modifier = modifier, verticalArrangement = Arrangement.spacedBy(12.dp)) {
        OutlinedTextField(
            value = senderFilter,
            onValueChange = onFilterChange,
            label = { Text("Configured Sender Filter") },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = senderInput,
            onValueChange = { senderInput = it },
            label = { Text("Incoming Sender ID") },
            modifier = Modifier.fillMaxWidth()
        )
        OutlinedTextField(
            value = smsBody,
            onValueChange = { smsBody = it },
            label = { Text("SMS Body") },
            minLines = 4,
            modifier = Modifier.fillMaxWidth()
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            Button(
                onClick = {
                    evaluation = SmsTransactionEngine.evaluateTransactionSms(smsBody, senderInput, senderFilter)
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("Test Parse")
            }
            OutlinedButton(
                enabled = evaluation?.transaction != null,
                onClick = {
                    evaluation?.transaction?.let(onAddTransaction)
                },
                modifier = Modifier.weight(1f)
            ) {
                Text("Add Test Transaction")
            }
        }

        evaluation?.let { res ->
            val isSuccess = res.transaction != null
            Surface(
                color = if (isSuccess) Color(0xFFECFDF5) else Color(0xFFFEF2F2),
                border = BorderStroke(1.dp, if (isSuccess) Color(0xFFA7F3D0) else Color(0xFFFECACA)),
                shape = RoundedCornerShape(10.dp),
                modifier = Modifier.fillMaxWidth()
            ) {
                Column(modifier = Modifier.padding(14.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
                    Text(
                        if (res.senderMatched) "Sender Match: MATCHED (${res.matchedFilterToken})" else "Sender Match: REJECTED",
                        fontWeight = FontWeight.SemiBold,
                        color = if (res.senderMatched) Color(0xFF047857) else Color(0xFFDC2626)
                    )
                    if (res.transaction != null) {
                        Text("Extracted Amount: ${SmsTransactionEngine.formatRsAmount(res.transaction.amountPkr)}")
                        Text("Extracted Merchant: ${res.transaction.merchant}")
                    } else {
                        Text(res.rejectionReason ?: "Rejected")
                    }
                }
            }
        }
    }
}

fun scanInboxForHblSms(
    context: Context,
    repo: TransactionRepository,
    filter: String
): Int {
    if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
        return 0
    }
    var count = 0
    val existingRaw = repo.getTransactions().map { it.rawSms }.toSet()
    context.contentResolver.query(
        Telephony.Sms.Inbox.CONTENT_URI,
        arrayOf(Telephony.Sms.ADDRESS, Telephony.Sms.BODY),
        null,
        null,
        "${Telephony.Sms.DATE} DESC LIMIT 50"
    )?.use { cursor ->
        val addrIdx = cursor.getColumnIndex(Telephony.Sms.ADDRESS)
        val bodyIdx = cursor.getColumnIndex(Telephony.Sms.BODY)
        while (cursor.moveToNext()) {
            val sender = cursor.getString(addrIdx) ?: continue
            val body = cursor.getString(bodyIdx) ?: continue
            if (existingRaw.contains(body.trim())) continue
            val parsed = SmsTransactionEngine.parseTransactionSms(body, sender, filter) ?: continue
            repo.addTransaction(parsed)
            count++
        }
    }
    return count
}
