package com.sanjeevmaharjan.gallery

import android.content.pm.PackageManager
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.compose.setContent
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.view.WindowCompat
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        // Edge-to-edge: photo fills behind the system bars in the
        // immersive viewer; screens pad content with insets helpers.
        WindowCompat.setDecorFitsSystemWindows(window, false)
        setContent {
            GalleryTheme {
                GalleryRoot()
            }
        }
    }
}

@Composable
private fun GalleryRoot() {
    val context = LocalContext.current
    val permissions = remember { MediaRepository.requiredPermissions() }

    fun hasPermission(): Boolean = permissions.any {
        ContextCompat.checkSelfPermission(context, it) == PackageManager.PERMISSION_GRANTED
    }

    var granted by remember { mutableStateOf(hasPermission()) }
    var folders by remember { mutableStateOf<List<MediaFolder>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var reloadTick by remember { mutableStateOf(0) }

    val launcher = rememberLauncherForActivityResult(
        ActivityResultContracts.RequestMultiplePermissions()
    ) { results ->
        granted = results.values.any { it }
    }

    LaunchedEffect(granted, reloadTick) {
        if (granted) {
            loading = true
            folders = withContext(Dispatchers.IO) {
                groupIntoFolders(MediaRepository.loadAll(context))
            }
            loading = false
        }
    }

    if (granted) {
        GalleryApp(folders = folders, loading = loading, onReload = { reloadTick++ })
    } else {
        PermissionScreen(onRequest = { launcher.launch(permissions) })
    }
}

@Composable
private fun PermissionScreen(onRequest: () -> Unit) {
    Column(
        modifier = Modifier
            .fillMaxSize()
            .safeDrawingPadding()
            .padding(32.dp),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        GalleryIcon(
            R.drawable.ic_image, contentDescription = null,
            tint = GalleryColors.Accent, size = 48.dp
        )
        BasicText(
            "Gallery", style = GalleryType.Title,
            modifier = Modifier.padding(top = 12.dp)
        )
        BasicText(
            "This gallery shows the photos and videos already on your phone, " +
                "organized by folder. Nothing leaves the device — there is no " +
                "account, no cloud, and no internet permission.",
            style = GalleryType.Body.copy(textAlign = TextAlign.Center),
            modifier = Modifier.padding(vertical = 16.dp)
        )
        BasicText(
            "Allow photo access",
            style = GalleryType.Button.copy(color = GalleryColors.Background),
            modifier = Modifier
                .clip(RoundedCornerShape(12.dp))
                .background(GalleryColors.Accent)
                .clickable(onClick = onRequest)
                .padding(horizontal = 22.dp, vertical = 14.dp)
        )
    }
}
