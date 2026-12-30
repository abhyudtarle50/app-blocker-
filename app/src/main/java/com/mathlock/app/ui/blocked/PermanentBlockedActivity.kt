package com.mathlock.app.ui.blocked

import android.content.Intent
import android.os.Bundle
import android.text.format.DateFormat
import androidx.activity.ComponentActivity
import androidx.activity.OnBackPressedCallback
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Block
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.mathlock.app.domain.model.PermanentBlockPolicy
import com.mathlock.app.ui.theme.MathLockTheme
import java.util.Date

/**
 * Full-screen message shown when the user tries to open an app under
 * irreversible "Permanent Block" mode. Never launches ChallengeActivity or
 * consumes math challenge attempts.
 */
class PermanentBlockedActivity : ComponentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        onBackPressedDispatcher.addCallback(
            this,
            object : OnBackPressedCallback(true) {
                override fun handleOnBackPressed() {
                    navigateHome()
                }
            }
        )

        val targetPackage = intent?.getStringExtra(EXTRA_TARGET_PACKAGE).orEmpty()
        val displayName = intent?.getStringExtra(EXTRA_DISPLAY_NAME)
            ?.takeIf { it.isNotBlank() }
            ?: targetPackage.ifBlank { "This app" }
        val blockedUntilEpochMs = intent?.getLongExtra(EXTRA_BLOCKED_UNTIL_EPOCH_MS, 0L) ?: 0L

        enableEdgeToEdge()
        setContent {
            MathLockTheme {
                val context = LocalContext.current
                val formattedUntil = remember(blockedUntilEpochMs, context) {
                    if (blockedUntilEpochMs > 0L) {
                        val date = Date(blockedUntilEpochMs)
                        val dateStr = DateFormat.getMediumDateFormat(context).format(date)
                        val timeStr = DateFormat.getTimeFormat(context).format(date)
                        "$dateStr, $timeStr"
                    } else {
                        "later"
                    }
                }
                val remainingText = remember(blockedUntilEpochMs) {
                    PermanentBlockPolicy.formatRemaining(
                        untilEpochMs = blockedUntilEpochMs,
                        nowEpochMs = System.currentTimeMillis()
                    )
                }

                Surface(
                    modifier = Modifier.fillMaxSize(),
                    color = MaterialTheme.colorScheme.background
                ) {
                    Column(
                        modifier = Modifier
                            .fillMaxSize()
                            .padding(24.dp),
                        verticalArrangement = Arrangement.Center,
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Card(
                            modifier = Modifier.fillMaxWidth(),
                            shape = MaterialTheme.shapes.extraLarge,
                            colors = CardDefaults.cardColors(
                                containerColor = MaterialTheme.colorScheme.surface
                            )
                        ) {
                            Column(
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(24.dp),
                                horizontalAlignment = Alignment.CenterHorizontally,
                                verticalArrangement = Arrangement.spacedBy(12.dp)
                            ) {
                                Icon(
                                    imageVector = Icons.Default.Block,
                                    contentDescription = "Blocked",
                                    tint = MaterialTheme.colorScheme.error,
                                    modifier = Modifier.size(48.dp)
                                )
                                Text(
                                    text = "App Permanently Blocked",
                                    style = MaterialTheme.typography.headlineSmall,
                                    fontWeight = FontWeight.Bold,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    textAlign = TextAlign.Center
                                )
                                Text(
                                    text = "$displayName is permanently blocked until $formattedUntil.\n($remainingText)",
                                    style = MaterialTheme.typography.bodyLarge,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                                    textAlign = TextAlign.Center
                                )
                                Spacer(modifier = Modifier.height(8.dp))
                                Button(
                                    onClick = ::navigateHome,
                                    modifier = Modifier.fillMaxWidth()
                                ) {
                                    Text(text = "Back to Home")
                                }
                            }
                        }
                    }
                }
            }
        }
    }

    private fun navigateHome() {
        val homeIntent = Intent(Intent.ACTION_MAIN).apply {
            addCategory(Intent.CATEGORY_HOME)
            flags = Intent.FLAG_ACTIVITY_NEW_TASK
        }
        runCatching { startActivity(homeIntent) }
        finish()
    }

    companion object {
        const val EXTRA_TARGET_PACKAGE = "com.mathlock.app.extra.PERMANENT_TARGET_PACKAGE"
        const val EXTRA_DISPLAY_NAME = "com.mathlock.app.extra.PERMANENT_DISPLAY_NAME"
        const val EXTRA_BLOCKED_UNTIL_EPOCH_MS = "com.mathlock.app.extra.PERMANENT_BLOCKED_UNTIL"
    }
}
