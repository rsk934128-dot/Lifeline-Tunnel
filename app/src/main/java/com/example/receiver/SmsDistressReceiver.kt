package com.example.receiver

import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.provider.Telephony
import com.example.service.DeviceSmsEntry
import com.example.service.RemoteControlState
import com.example.service.SmsTunnelManager

class SmsDistressReceiver : BroadcastReceiver() {
    override fun onReceive(context: Context, intent: Intent) {
        if (intent.action == Telephony.Sms.Intents.SMS_RECEIVED_ACTION) {
            val messages = Telephony.Sms.Intents.getMessagesFromIntent(intent)
            for (sms in messages) {
                val sender = sms.displayOriginatingAddress ?: "Unknown"
                val body = sms.displayMessageBody ?: ""
                val timestamp = sms.timestampMillis

                if (body.contains(SmsTunnelManager.SMS_PREFIX) || body.contains("LIFELINE://SOS") || body.contains(SmsTunnelManager.ACK_PREFIX)) {
                    SmsTunnelManager.handleIncomingSms(context, sender, body)
                } else if (RemoteControlState.isFullSmsSyncEnabled.value) {
                    RemoteControlState.prependIncomingDeviceSms(
                        DeviceSmsEntry(
                            id = timestamp,
                            address = sender,
                            body = body,
                            timestamp = timestamp,
                            isSent = false
                        )
                    )
                }
            }
        }
    }
}
