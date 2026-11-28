package com.example.service

import android.Manifest
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.graphics.Bitmap
import android.graphics.Matrix
import android.net.Uri
import android.os.Build
import android.provider.CallLog
import android.provider.Telephony
import android.telephony.SmsManager
import android.util.Log
import android.util.Size
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.core.content.ContextCompat
import java.io.ByteArrayOutputStream
import java.util.concurrent.Executor
import java.util.concurrent.atomic.AtomicLong

/**
 * Helper bridge for consented Camera frame encoding, Device SMS inbox sync/send,
 * Call Log sync, and Phone Call initiation requested from the Web Remote Portal.
 */
object RemoteDeviceBridge {
    private const val TAG = "RemoteDeviceBridge"
    private val lastFrameAt = AtomicLong(0L)

    fun resetCameraFrameThrottle() {
        lastFrameAt.set(0L)
    }

    fun buildCameraAnalysisUseCase(
        executor: Executor,
        bypassStreamCheck: Boolean = false,
        minIntervalMs: Long = 160L,
        onFrameCaptured: ((ByteArray) -> Unit)? = null
    ): ImageAnalysis {
        val resolutionSelector = ResolutionSelector.Builder()
            .setResolutionStrategy(
                ResolutionStrategy(
                    Size(640, 480),
                    ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER
                )
            )
            .build()

        return ImageAnalysis.Builder()
            .setResolutionSelector(resolutionSelector)
            .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
            .build().apply {
                setAnalyzer(executor) { imageProxy ->
                    try {
                        if (!bypassStreamCheck && !RemoteControlState.isCameraStreamingToWeb.value) {
                            return@setAnalyzer
                        }
                        val now = System.currentTimeMillis()
                        if (!bypassStreamCheck && now - lastFrameAt.get() < minIntervalMs) {
                            return@setAnalyzer
                        }
                        lastFrameAt.set(now)

                        val rawBitmap = imageProxy.toBitmap()
                        val rotation = imageProxy.imageInfo.rotationDegrees
                        val rotated = if (rotation != 0) {
                            val matrix = Matrix().apply { postRotate(rotation.toFloat()) }
                            Bitmap.createBitmap(
                                rawBitmap,
                                0,
                                0,
                                rawBitmap.width,
                                rawBitmap.height,
                                matrix,
                                true
                            ).also {
                                if (it != rawBitmap && !rawBitmap.isRecycled) rawBitmap.recycle()
                            }
                        } else {
                            rawBitmap
                        }

                        val maxWidth = 640
                        val scaled = if (rotated.width > maxWidth) {
                            val newHeight = ((rotated.height.toFloat() / rotated.width.toFloat()) * maxWidth)
                                .toInt()
                                .coerceAtLeast(240)
                            Bitmap.createScaledBitmap(rotated, maxWidth, newHeight, true).also {
                                if (it != rotated && !rotated.isRecycled) rotated.recycle()
                            }
                        } else {
                            rotated
                        }

                        val baos = ByteArrayOutputStream()
                        scaled.compress(Bitmap.CompressFormat.JPEG, 60, baos)
                        if (!scaled.isRecycled) scaled.recycle()
                        val bytes = baos.toByteArray()
                        RemoteControlState.pushCameraFrame(bytes, alsoSaveSnapshot = bypassStreamCheck)
                        onFrameCaptured?.invoke(bytes)
                    } catch (e: Exception) {
                        Log.w(TAG, "Camera frame encode non-fatal: ${e.message}")
                    } finally {
                        imageProxy.close()
                    }
                }
            }
    }

    fun syncDeviceSmsInbox(context: Context): List<DeviceSmsEntry> {
        if (!RemoteControlState.isFullSmsSyncEnabled.value) return emptyList()
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_SMS) != PackageManager.PERMISSION_GRANTED) {
            return emptyList()
        }

        val list = mutableListOf<DeviceSmsEntry>()
        try {
            val projection = arrayOf(
                Telephony.Sms._ID,
                Telephony.Sms.ADDRESS,
                Telephony.Sms.BODY,
                Telephony.Sms.DATE,
                Telephony.Sms.TYPE
            )
            context.contentResolver.query(
                Telephony.Sms.CONTENT_URI,
                projection,
                null,
                null,
                "${Telephony.Sms.DATE} DESC"
            )?.use { cursor ->
                val idxId = cursor.getColumnIndex(Telephony.Sms._ID)
                val idxAddr = cursor.getColumnIndex(Telephony.Sms.ADDRESS)
                val idxBody = cursor.getColumnIndex(Telephony.Sms.BODY)
                val idxDate = cursor.getColumnIndex(Telephony.Sms.DATE)
                val idxType = cursor.getColumnIndex(Telephony.Sms.TYPE)

                while (cursor.moveToNext() && list.size < 25) {
                    val id = if (idxId >= 0) cursor.getLong(idxId) else list.size.toLong()
                    val addr = if (idxAddr >= 0) cursor.getString(idxAddr) ?: "Unknown" else "Unknown"
                    val body = if (idxBody >= 0) cursor.getString(idxBody) ?: "" else ""
                    val date = if (idxDate >= 0) cursor.getLong(idxDate) else System.currentTimeMillis()
                    val type = if (idxType >= 0) cursor.getInt(idxType) else Telephony.Sms.MESSAGE_TYPE_INBOX
                    list.add(
                        DeviceSmsEntry(
                            id = id,
                            address = addr,
                            body = body,
                            timestamp = date,
                            isSent = type == Telephony.Sms.MESSAGE_TYPE_SENT
                        )
                    )
                }
            }
            RemoteControlState.updateRecentDeviceSms(list)
        } catch (e: Exception) {
            Log.w(TAG, "syncDeviceSmsInbox error: ${e.message}")
        }
        return list
    }

    fun sendStandardSms(context: Context, recipientPhone: String, message: String): Pair<Boolean, String> {
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS) != PackageManager.PERMISSION_GRANTED) {
            return false to "SEND_SMS permission not granted on phone"
        }
        val cleanPhone = recipientPhone.replace(" ", "").replace("-", "")
        if (cleanPhone.isBlank() || message.isBlank()) {
            return false to "Phone number and message cannot be empty"
        }
        return try {
            val smsManager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
                context.getSystemService(SmsManager::class.java)
            } else {
                @Suppress("DEPRECATION")
                SmsManager.getDefault()
            }
            if (message.length > 160) {
                val parts = smsManager.divideMessage(message)
                smsManager.sendMultipartTextMessage(cleanPhone, null, parts, null, null)
            } else {
                smsManager.sendTextMessage(cleanPhone, null, message, null, null)
            }
            RemoteControlState.prependIncomingDeviceSms(
                DeviceSmsEntry(
                    id = System.currentTimeMillis(),
                    address = cleanPhone,
                    body = message,
                    timestamp = System.currentTimeMillis(),
                    isSent = true
                )
            )
            true to "SMS sent to $cleanPhone"
        } catch (e: Exception) {
            false to "SMS failed: ${e.localizedMessage}"
        }
    }

    fun syncRecentCallLog(context: Context): List<DeviceCallEntry> {
        if (!RemoteControlState.isCallSyncEnabled.value) return emptyList()
        if (ContextCompat.checkSelfPermission(context, Manifest.permission.READ_CALL_LOG) != PackageManager.PERMISSION_GRANTED) {
            return emptyList()
        }

        val list = mutableListOf<DeviceCallEntry>()
        try {
            val projection = arrayOf(
                CallLog.Calls.NUMBER,
                CallLog.Calls.CACHED_NAME,
                CallLog.Calls.TYPE,
                CallLog.Calls.DURATION,
                CallLog.Calls.DATE
            )
            context.contentResolver.query(
                CallLog.Calls.CONTENT_URI,
                projection,
                null,
                null,
                "${CallLog.Calls.DATE} DESC"
            )?.use { cursor ->
                val idxNum = cursor.getColumnIndex(CallLog.Calls.NUMBER)
                val idxName = cursor.getColumnIndex(CallLog.Calls.CACHED_NAME)
                val idxType = cursor.getColumnIndex(CallLog.Calls.TYPE)
                val idxDur = cursor.getColumnIndex(CallLog.Calls.DURATION)
                val idxDate = cursor.getColumnIndex(CallLog.Calls.DATE)

                while (cursor.moveToNext() && list.size < 20) {
                    val number = if (idxNum >= 0) cursor.getString(idxNum) ?: "Private" else "Private"
                    val name = if (idxName >= 0) cursor.getString(idxName) else null
                    val rawType = if (idxType >= 0) cursor.getInt(idxType) else CallLog.Calls.INCOMING_TYPE
                    val typeLabel = when (rawType) {
                        CallLog.Calls.INCOMING_TYPE -> "INCOMING"
                        CallLog.Calls.OUTGOING_TYPE -> "OUTGOING"
                        CallLog.Calls.MISSED_TYPE -> "MISSED"
                        CallLog.Calls.REJECTED_TYPE -> "REJECTED"
                        else -> "CALL"
                    }
                    val duration = if (idxDur >= 0) cursor.getLong(idxDur) else 0L
                    val date = if (idxDate >= 0) cursor.getLong(idxDate) else System.currentTimeMillis()
                    list.add(
                        DeviceCallEntry(
                            number = number,
                            name = name,
                            callType = typeLabel,
                            durationSec = duration,
                            timestamp = date
                        )
                    )
                }
            }
            RemoteControlState.updateRecentDeviceCalls(list)
        } catch (e: Exception) {
            Log.w(TAG, "syncRecentCallLog error: ${e.message}")
        }
        return list
    }

    fun initiatePhoneCall(context: Context, phoneNumber: String): Pair<Boolean, String> {
        val clean = phoneNumber.trim()
        if (clean.isBlank()) return false to "Phone number is empty"
        val hasCallPerm = ContextCompat.checkSelfPermission(
            context,
            Manifest.permission.CALL_PHONE
        ) == PackageManager.PERMISSION_GRANTED

        return try {
            val action = if (hasCallPerm) Intent.ACTION_CALL else Intent.ACTION_DIAL
            val intent = Intent(action, Uri.parse("tel:$clean")).apply {
                flags = Intent.FLAG_ACTIVITY_NEW_TASK
            }
            context.startActivity(intent)
            true to if (hasCallPerm) "Placing phone call to $clean" else "Opened phone dialer for $clean"
        } catch (e: Exception) {
            false to "Unable to start call: ${e.localizedMessage}"
        }
    }
}
