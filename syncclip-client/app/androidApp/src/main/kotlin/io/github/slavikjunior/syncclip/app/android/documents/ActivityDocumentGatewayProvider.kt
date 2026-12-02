package io.github.slavikjunior.syncclip.app.android.documents

import io.github.slavikjunior.syncclip.core.platform.DocumentGateway
import io.github.slavikjunior.syncclip.core.platform.FileOpenResult
import io.github.slavikjunior.syncclip.core.platform.FileSaveResult
import io.github.slavikjunior.syncclip.core.platform.UnsupportedDocumentGateway

/**
 * Стабильная точка доступа к диалогу файлов для графа объектов (US-018, US-024).
 *
 * `Activity Result API` привязывает launcher'ы к конкретной `Activity`, а
 * `ViewModel` переживает поворот экрана. Если бы вью-модель держала
 * `AndroidDocumentGateway` напрямую, после первого поворота экспорт/импорт
 * запускал бы launcher уничтоженной активности — диалог не открывался бы, а
 * корутина ожидания висела бы вечно.
 *
 * Поэтому в Koin регистрируется этот фасад (один на процесс), а `MainActivity`
 * подставляет в него gateway текущей активности в `onCreate`.
 */
internal object ActivityDocumentGatewayProvider : DocumentGateway {

    @Volatile
    private var delegate: DocumentGateway = UnsupportedDocumentGateway

    fun attach(gateway: DocumentGateway) {
        delegate = gateway
    }

    override val isSupported: Boolean
        get() = delegate.isSupported

    override suspend fun save(
        fileName: String,
        content: String,
        mimeType: String,
    ): FileSaveResult = delegate.save(fileName = fileName, content = content, mimeType = mimeType)

    override suspend fun open(mimeTypes: List<String>): FileOpenResult = delegate.open(mimeTypes)
}
