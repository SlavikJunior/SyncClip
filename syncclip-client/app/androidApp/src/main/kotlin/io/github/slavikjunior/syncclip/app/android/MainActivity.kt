package io.github.slavikjunior.syncclip.app.android

import android.Manifest
import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.result.contract.ActivityResultContracts
import androidx.core.content.ContextCompat
import io.github.slavikjunior.syncclip.app.android.documents.ActivityDocumentGatewayProvider
import io.github.slavikjunior.syncclip.app.android.documents.AndroidDocumentGateway
import io.github.slavikjunior.syncclip.app.android.security.AndroidBiometricAuthenticator
import io.github.slavikjunior.syncclip.app.common.ui.SyncClipApp
import io.github.slavikjunior.syncclip.core.firebase.AndroidFirebaseAuthGateway
import io.github.slavikjunior.syncclip.core.platform.AppLog
import io.github.slavikjunior.syncclip.core.platform.BiometricAuthenticator
import org.koin.core.context.loadKoinModules
import org.koin.dsl.module

class MainActivity : ComponentActivity() {

    private val notificationPermission =
        registerForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
            // Состояние не блокирует вход, но в логах нужно: иначе «push не
            // приходят» разбирается вслепую.
            AppLog.i("MainActivity", "notification permission result", "granted" to granted)
        }

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge()
        super.onCreate(savedInstanceState)
        AppLog.i("MainActivity", "onCreate", "restored" to (savedInstanceState != null))

        // Платформенные реализации, которым нужна Activity: диалог файлов
        // (SAF) и подтверждение личности (Keyguard). Регистрируются до
        // STARTED — этого требуют launcher'ы Activity Result API.
        val documents = AndroidDocumentGateway(this)
        // Файловый диалог живёт за стабильным фасадом: ViewModel переживает
        // поворот, а launcher — нет.
        ActivityDocumentGatewayProvider.attach(documents)
        // Credential Manager показывает системный диалог только из Activity.
        AndroidFirebaseAuthGateway.attachActivity(this)
        val biometrics = AndroidBiometricAuthenticator(this)
        loadKoinModules(
            module {
                single<BiometricAuthenticator> { biometrics }
            },
        )

        requestNotificationPermission()

        setContent {
            SyncClipApp()
        }
    }

    override fun onDestroy() {
        AndroidFirebaseAuthGateway.detachActivity(this)
        super.onDestroy()
    }

    /** Android 13+: без разрешения FCM-уведомления не показываются (FR-1.5). */
    private fun requestNotificationPermission() {
        if (Build.VERSION.SDK_INT < Build.VERSION_CODES.TIRAMISU) return
        val granted = ContextCompat.checkSelfPermission(
            this,
            Manifest.permission.POST_NOTIFICATIONS,
        ) == PackageManager.PERMISSION_GRANTED
        AppLog.d("MainActivity", "notification permission state", "granted" to granted)
        if (!granted) {
            notificationPermission.launch(Manifest.permission.POST_NOTIFICATIONS)
        }
    }
}
