package com.serenity.downloader

import android.Manifest
import android.content.ClipboardManager
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.core.content.ContextCompat
import com.serenity.downloader.ui.PendingDownloadDraft
import com.serenity.downloader.ui.SerenityScreen
import com.serenity.downloader.ui.SerenityViewModel
import com.serenity.downloader.ui.theme.SerenityTheme

class MainActivity : ComponentActivity() {

    private val viewModel: SerenityViewModel by viewModels {
        val app = application as SerenityApplication
        SerenityViewModel.Factory(app.coordinator, app.preferences)
    }

    private val notificationPermissionLauncher = registerForActivityResult(
        ActivityResultContracts.RequestPermission()
    ) { /* Notification permission handled gracefully */ }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        requestNotificationPermissionIfNeeded()
        handleIncomingIntent(intent)

        setContent {
            val uiState by viewModel.uiState.collectAsState()
            SerenityTheme(dynamicColor = uiState.settings.dynamicColors) {
                SerenityScreen(viewModel = viewModel)
            }
        }
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleIncomingIntent(intent)
    }

    override fun onWindowFocusChanged(hasFocus: Boolean) {
        super.onWindowFocusChanged(hasFocus)
        if (hasFocus) {
            checkClipboardForUrl()
        }
    }

    private fun checkClipboardForUrl() {
        val app = application as SerenityApplication
        if (!app.preferences.settings.value.clipboardDetection) return
        val clipboard = getSystemService(Context.CLIPBOARD_SERVICE) as ClipboardManager
        val clip = clipboard.primaryClip ?: return
        if (clip.itemCount == 0) return
        val text = clip.getItemAt(0)?.coerceToText(this)?.toString()?.trim()
        if (!text.isNullOrBlank() && isSupportedUri(text)) {
            viewModel.setClipboardUrl(text)
        }
    }

    private fun handleIncomingIntent(intent: Intent?) {
        if (intent?.action == Intent.ACTION_VIEW && intent.data != null) {
            val uriStr = intent.data.toString()
            if (isSupportedUri(uriStr)) {
                viewModel.openDraft(PendingDownloadDraft(url = uriStr))
                return
            }
        }
        if (intent?.action == Intent.ACTION_SEND && intent.type == "text/plain") {
            val sharedText = intent.getStringExtra(Intent.EXTRA_TEXT)?.trim()
            if (!sharedText.isNullOrBlank() && isSupportedUri(sharedText)) {
                viewModel.openDraft(PendingDownloadDraft(url = sharedText))
            }
        }
    }

    private fun isSupportedUri(text: String): Boolean {
        return text.startsWith("http://", true) ||
            text.startsWith("https://", true) ||
            text.startsWith("magnet:", true)
    }

    private fun requestNotificationPermissionIfNeeded() {
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            val granted = ContextCompat.checkSelfPermission(
                this,
                Manifest.permission.POST_NOTIFICATIONS
            ) == PackageManager.PERMISSION_GRANTED
            if (!granted) {
                notificationPermissionLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
            }
        }
    }
}
