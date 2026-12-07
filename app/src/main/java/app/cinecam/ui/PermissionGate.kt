package app.cinecam.ui

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

private val PERMS = arrayOf(Manifest.permission.CAMERA, Manifest.permission.RECORD_AUDIO)

/**
 * Shows [content] only with camera and mic granted; otherwise an explanation and a retry (Review Focus 3).
 * [resumeCount] changes on every onResume, so a grant made in system settings is picked up on return.
 */
@Composable
fun PermissionGate(resumeCount: Int, content: @Composable () -> Unit) {
    val activity = LocalContext.current as Activity
    fun granted() = PERMS.all { activity.checkSelfPermission(it) == PackageManager.PERMISSION_GRANTED }
    var ok by remember { mutableStateOf(granted()) }
    var asked by remember { mutableStateOf(false) }
    val launcher = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { ok = granted(); asked = true }

    LaunchedEffect(resumeCount) { ok = granted() }
    LaunchedEffect(Unit) { if (!ok) launcher.launch(PERMS) }

    if (ok) return content()
    Column(
        Modifier.fillMaxSize().background(Color.Black),
        verticalArrangement = Arrangement.Center,
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text("O CineCam precisa da câmera e do microfone para gravar.", color = Color.White, fontSize = 18.sp)
        Spacer(Modifier.height(16.dp))
        Button({
            // After a second denial Android stops showing the dialog; only system settings can grant it then.
            val blocked = asked && PERMS.any {
                activity.checkSelfPermission(it) != PackageManager.PERMISSION_GRANTED && !activity.shouldShowRequestPermissionRationale(it)
            }
            if (blocked) activity.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.fromParts("package", activity.packageName, null)))
            else launcher.launch(PERMS)
        }) { Text("Permitir") }
    }
}
