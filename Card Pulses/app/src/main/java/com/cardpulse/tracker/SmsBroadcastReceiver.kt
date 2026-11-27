package com.cardpulse.tracker

import android.Manifest
import android.app.NotificationChannel
import android.app.NotificationManager
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.provider.Telephony
import androidx.core.app.NotificationCompat
import androidx.core.content.ContextCompat

class SmsBroadcastReceiver : BroadcastReceiver() {

    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action != Telephony.Sms.Intents.SMS_RECEIVED_ACTION) return

        val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent) ?: return
        if (messages.isEmpty()) return

        // Reassemble multi-part SMS messages grouped by sender
        val groupedBodies = linkedMapOf<String, StringBuilder>()
        for (sms in messages) {
            val sender = sms.displayOriginatingAddress ?: sms.originatingAddress ?: continue
            val body = sms.messageBody ?: continue
            groupedBodies.getOrPut(sender) { StringBuilder() }.append(body)
        }

        val repo = TransactionRepository(context.applicationContext)
        val filter = repo.getSenderFilter()

        var addedAny = false
        for ((sender, bodyBuilder) in groupedBodies) {
            val body = bodyBuilder.toString()
            val parsed = SmsTransactionEngine.parseTransactionSms(body, sender, filter) ?: continue
            repo.addTransaction(parsed)
            showNotification(context.applicationContext, parsed)
            addedAny = true
        }

        if (addedAny) {
            context.sendBroadcast(Intent(ACTION_TRANSACTIONS_UPDATED).setPackage(context.packageName))
        }
    }

    private fun showNotification(context: Context, parsed: ParsedTransaction) {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU &&
            ContextCompat.checkSelfPermission(context, Manifest.permission.POST_NOTIFICATIONS)
            != PackageManager.PERMISSION_GRANTED
        ) {
            return
        }

        val manager = context.getSystemService(Context.NOTIFICATION_SERVICE) as NotificationManager
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.O) {
            val channel = NotificationChannel(
                CHANNEL_ID,
                "Card Charge Alerts",
                NotificationManager.IMPORTANCE_DEFAULT
            )
            manager.createNotificationChannel(channel)
        }

        val notification = NotificationCompat.Builder(context, CHANNEL_ID)
            .setSmallIcon(android.R.drawable.ic_dialog_info)
            .setContentTitle("Tracked: ${parsed.merchant}")
            .setContentText("${SmsTransactionEngine.formatRsAmount(parsed.amountPkr)} deducted from limit")
            .setAutoCancel(true)
            .build()

        manager.notify(System.currentTimeMillis().toInt(), notification)
    }

    companion object {
        const val CHANNEL_ID = "cardpulse_sms_alerts"
        const val ACTION_TRANSACTIONS_UPDATED = "com.cardpulse.tracker.TRANSACTIONS_UPDATED"
    }
}
