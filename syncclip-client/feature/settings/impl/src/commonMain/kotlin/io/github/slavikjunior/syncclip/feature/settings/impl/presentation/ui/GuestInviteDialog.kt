package io.github.slavikjunior.syncclip.feature.settings.impl.presentation.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalClipboardManager
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import io.github.slavikjunior.syncclip.core.designsystem.theme.SyncClipSpacing
import io.github.slavikjunior.syncclip.feature.settings.impl.presentation.qr.QrEncoder
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.GuestInvite
import io.github.slavikjunior.syncclip.feature.settings.impl.presentation.state.DeviceIntent
import org.jetbrains.compose.resources.stringResource
import syncclip.feature.settings.impl.generated.resources.Res
import syncclip.feature.settings.impl.generated.resources.settings_guest_close
import syncclip.feature.settings.impl.generated.resources.settings_guest_copy
import syncclip.feature.settings.impl.generated.resources.settings_guest_hint
import syncclip.feature.settings.impl.generated.resources.settings_guest_qr
import syncclip.feature.settings.impl.generated.resources.settings_guest_title

/**
 * US-025: диалог гостевого доступа с QR-кодом ссылки `syncclip://guest`.
 *
 * QR кодирует ту же ссылку, что отдаёт сервер: гость может отсканировать её
 * системной камерой или скопировать текст вручную.
 */
@Composable
internal fun GuestInviteDialog(
    invite: GuestInvite,
    onIntent: (DeviceIntent) -> Unit,
) {
    val clipboard = LocalClipboardManager.current
    AlertDialog(
        onDismissRequest = { onIntent(DeviceIntent.DismissGuestDialog) },
        title = { Text(text = stringResource(Res.string.settings_guest_title)) },
        text = {
            Column(
                modifier = Modifier.fillMaxWidth(),
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.spacedBy(SyncClipSpacing.sm),
            ) {
                // Кодирование не должно ронять композицию: если ссылка вне
                // диапазона версий, остаётся текст, который можно скопировать.
                val matrix = remember(invite.shareUri) {
                    runCatching { QrEncoder.encode(invite.shareUri) }.getOrNull()
                }
                if (matrix != null) {
                    QrCodeImage(
                        matrix = matrix,
                        contentDescription = stringResource(Res.string.settings_guest_qr),
                    )
                }
                Text(
                    text = stringResource(Res.string.settings_guest_hint),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Text(
                    text = invite.shareUri,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(top = 4.dp),
                )
                TextButton(onClick = { clipboard.setText(AnnotatedString(invite.shareUri)) }) {
                    Text(text = stringResource(Res.string.settings_guest_copy))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onIntent(DeviceIntent.DismissGuestDialog) }) {
                Text(text = stringResource(Res.string.settings_guest_close))
            }
        },
    )
}
