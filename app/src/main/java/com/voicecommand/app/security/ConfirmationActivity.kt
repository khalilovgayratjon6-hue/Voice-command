package com.voicecommand.app.security

import android.os.Build
import android.os.Bundle
import androidx.activity.compose.setContent
import androidx.biometric.BiometricManager
import androidx.biometric.BiometricManager.Authenticators
import androidx.biometric.BiometricPrompt
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.fragment.app.FragmentActivity
import com.voicecommand.app.R
import com.voicecommand.app.agent.ConfirmLevel
import com.voicecommand.app.ui.theme.VoiceCommandTheme

/** Shows exactly what is about to happen and collects a tap or a biometric check. */
class ConfirmationActivity : FragmentActivity() {

    private var requestId: String? = null
    private var authenticating = false

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val id = ConfirmationGate.idFrom(intent)
        val request = id?.let(ConfirmationGate::find)
        if (id == null || request == null) {
            finish()
            return
        }
        requestId = id
        // Ignore touches while another window covers this one.
        window.decorView.filterTouchesWhenObscured = true
        setFinishOnTouchOutside(false)
        ConfirmationGate.onClosed(id) { runOnUiThread { finish() } }
        val needsBiometric = request.level == ConfirmLevel.BIOMETRIC
        val canVerify = !needsBiometric ||
            BiometricManager.from(this).canAuthenticate(authenticators()) ==
            BiometricManager.BIOMETRIC_SUCCESS
        setContent {
            VoiceCommandTheme {
                Box(modifier = Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Prompt(
                        request = request,
                        canVerify = canVerify,
                        onAllow = { if (needsBiometric) authenticate() else decide(true) },
                        onCancel = { decide(false) },
                    )
                }
            }
        }
    }

    override fun onStop() {
        // Leaving the dialog is a refusal. The system credential screen is the one exception.
        if (!isChangingConfigurations && !authenticating) decide(false)
        super.onStop()
    }

    private fun decide(approved: Boolean) {
        requestId?.let { ConfirmationGate.answer(it, approved) }
        finish()
    }

    private fun authenticate() {
        if (authenticating) return
        authenticating = true
        val callback = object : BiometricPrompt.AuthenticationCallback() {
            override fun onAuthenticationSucceeded(result: BiometricPrompt.AuthenticationResult) {
                authenticating = false
                decide(true)
            }

            override fun onAuthenticationError(errorCode: Int, errString: CharSequence) {
                authenticating = false
                decide(false)
            }
        }
        val info = BiometricPrompt.PromptInfo.Builder()
            .setTitle(getString(R.string.confirm_title))
            .setAllowedAuthenticators(authenticators())
            .build()
        BiometricPrompt(this, ContextCompat.getMainExecutor(this), callback).authenticate(info)
    }

    private fun authenticators(): Int =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
            Authenticators.BIOMETRIC_STRONG or Authenticators.DEVICE_CREDENTIAL
        } else {
            Authenticators.BIOMETRIC_WEAK or Authenticators.DEVICE_CREDENTIAL
        }
}

@Composable
private fun Prompt(
    request: ConfirmationRequest,
    canVerify: Boolean,
    onAllow: () -> Unit,
    onCancel: () -> Unit,
) {
    Surface(shape = RoundedCornerShape(28.dp), modifier = Modifier.padding(20.dp)) {
        Column(modifier = Modifier.padding(24.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
            Text(stringResource(R.string.confirm_title), style = MaterialTheme.typography.titleLarge)
            Text(
                request.summary ?: if (request.pressesEnter) {
                    stringResource(R.string.confirm_enter, request.appLabel)
                } else {
                    stringResource(
                        R.string.confirm_tap,
                        request.target.ifBlank { stringResource(R.string.confirm_unnamed) },
                        request.appLabel,
                    )
                },
            )
            Column(
                modifier = Modifier.heightIn(max = 200.dp).verticalScroll(rememberScrollState()),
                verticalArrangement = Arrangement.spacedBy(8.dp),
            ) {
                if (request.heading.isNotBlank()) Text(request.heading)
                if (request.draft.isNotBlank()) {
                    Text(request.draft, color = MaterialTheme.colorScheme.primary)
                }
            }
            if (!canVerify) {
                Text(stringResource(R.string.confirm_no_lock), color = MaterialTheme.colorScheme.error)
            }
            Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.End,
                verticalAlignment = Alignment.CenterVertically,
            ) {
                TextButton(onClick = onCancel) { Text(stringResource(R.string.confirm_cancel)) }
                Button(enabled = canVerify, onClick = onAllow) {
                    Text(
                        stringResource(
                            if (request.level == ConfirmLevel.BIOMETRIC) R.string.confirm_verify
                            else R.string.confirm_allow,
                        ),
                    )
                }
            }
        }
    }
}
