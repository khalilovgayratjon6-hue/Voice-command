package com.voicecommand.app.routines

import android.Manifest
import android.app.KeyguardManager
import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.net.wifi.WifiManager
import android.os.Build
import android.provider.Settings
import android.telephony.SmsManager
import android.util.Log
import androidx.core.content.ContextCompat
import com.voicecommand.app.R
import com.voicecommand.app.agent.ActionResult
import com.voicecommand.app.agent.AppCatalog
import com.voicecommand.app.agent.ConfirmLevel
import com.voicecommand.app.agent.SafetyPolicy
import com.voicecommand.app.security.ConfirmationGate
import com.voicecommand.app.security.ConfirmationRequest
import com.voicecommand.app.service.VoiceAccessibilityService
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class AndroidRoutineDevice(
    private val context: Context,
    private val catalog: AppCatalog,
    private val userBlocked: suspend () -> Set<String>,
) : RoutineDevice {

    override fun serviceReady(): Boolean = VoiceAccessibilityService.instance.value != null

    override fun isLocked(): Boolean =
        context.getSystemService(KeyguardManager::class.java)?.isKeyguardLocked != false

    override suspend fun openLink(uri: String): ActionResult {
        val policy = SafetyPolicy(context.packageName, userBlocked())
        return withContext(Dispatchers.Main.immediate) {
            val service = VoiceAccessibilityService.instance.value
                ?: return@withContext ActionResult.ServiceOff
            val intent = Intent(Intent.ACTION_VIEW, Uri.parse(uri))
                .addCategory(Intent.CATEGORY_BROWSABLE)
                .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
            @Suppress("DEPRECATION")
            val handlers = context.packageManager
                .queryIntentActivities(intent, PackageManager.MATCH_DEFAULT_ONLY)
                .map { it.activityInfo.packageName }
            if (handlers.isEmpty()) return@withContext ActionResult.Failed
            // If any app that could receive the link is blocked, do not open it at all.
            handlers.firstNotNullOfOrNull { policy.appBlock(it, catalog.labelOf(it)) }
                ?.let { return@withContext ActionResult.Blocked(it) }
            if (start(service, intent)) ActionResult.Done else ActionResult.Failed
        }
    }

    override fun wifiOn(): Boolean =
        context.applicationContext.getSystemService(WifiManager::class.java)?.isWifiEnabled == true

    override fun openWifiPanel(): Boolean {
        val service = VoiceAccessibilityService.instance.value ?: return false
        return start(service, Intent(Settings.Panel.ACTION_WIFI).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
    }

    override suspend fun sendSms(number: String, text: String): SmsResult {
        val granted = ContextCompat.checkSelfPermission(context, Manifest.permission.SEND_SMS)
        if (granted != PackageManager.PERMISSION_GRANTED) return SmsResult.NO_PERMISSION
        return withContext(Dispatchers.Main.immediate) {
            val service = VoiceAccessibilityService.instance.value
                ?: return@withContext SmsResult.SERVICE_OFF
            val approved = ConfirmationGate.request(
                service,
                ConfirmationRequest(
                    level = ConfirmLevel.MANUAL,
                    appLabel = "SMS",
                    target = "",
                    pressesEnter = false,
                    draft = text,
                    heading = "",
                    summary = context.getString(R.string.confirm_sms, number),
                ),
            )
            if (!approved) return@withContext SmsResult.DECLINED
            if (isLocked()) return@withContext SmsResult.LOCKED
            send(number, text)
        }
    }

    private fun send(number: String, text: String): SmsResult {
        val manager = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.S) {
            context.getSystemService(SmsManager::class.java)
        } else {
            @Suppress("DEPRECATION")
            SmsManager.getDefault()
        } ?: return SmsResult.FAILED
        return try {
            manager.sendMultipartTextMessage(number, null, manager.divideMessage(text), null, null)
            SmsResult.SENT
        } catch (e: SecurityException) {
            Log.e(TAG, "SMS refused", e)
            SmsResult.FAILED
        } catch (e: IllegalArgumentException) {
            Log.e(TAG, "SMS rejected", e)
            SmsResult.FAILED
        } catch (e: UnsupportedOperationException) {
            Log.e(TAG, "This device cannot send SMS", e)
            SmsResult.FAILED
        }
    }

    private fun start(from: Context, intent: Intent): Boolean = try {
        from.startActivity(intent)
        true
    } catch (e: ActivityNotFoundException) {
        false
    } catch (e: SecurityException) {
        false
    }

    private companion object {
        const val TAG = "RoutineDevice"
    }
}
