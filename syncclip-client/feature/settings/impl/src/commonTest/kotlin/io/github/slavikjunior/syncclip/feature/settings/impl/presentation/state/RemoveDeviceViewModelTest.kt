package io.github.slavikjunior.syncclip.feature.settings.impl.presentation.state

import io.github.slavikjunior.syncclip.feature.settings.impl.data.repository.FakeDeviceRepository
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.DeviceItem
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.model.DeviceKind
import io.github.slavikjunior.syncclip.feature.settings.impl.domain.usecase.ValidateDeviceNameUseCase
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * FR-5.4: удаление устройства из аккаунта.
 *
 * Каталог на экране настроек раньше только рос: «фантомные» устройства от
 * переустановок оставались навсегда, потому что кнопки удаления не было.
 */
@OptIn(ExperimentalCoroutinesApi::class)
internal class RemoveDeviceViewModelTest {

    private val dispatcher = StandardTestDispatcher()

    private val current = DeviceItem(
        id = "current",
        name = "MacBook",
        icon = DeviceKind.DESKTOP,
        platform = "macOS",
        isCurrent = true,
    )
    private val other = DeviceItem(
        id = "other",
        name = "Old Mac",
        icon = DeviceKind.LAPTOP,
        platform = "macOS",
        isCurrent = false,
    )

    @BeforeTest
    fun setUp() {
        Dispatchers.setMain(dispatcher)
    }

    @AfterTest
    fun tearDown() {
        Dispatchers.resetMain()
    }

    private fun viewModel(repository: FakeDeviceRepository) = DeviceManagementViewModel(
        repository = repository,
        validateName = ValidateDeviceNameUseCase(),
        autoStart = null,
        settings = null,
    )

    @Test
    fun `removing another device asks for confirmation and drops the row`() = runTest(dispatcher) {
        val repository = FakeDeviceRepository(Result.success(listOf(current, other)))
        val viewModel = viewModel(repository)
        viewModel.handleIntent(DeviceIntent.Load)
        advanceUntilIdle()

        viewModel.handleIntent(DeviceIntent.OpenRemoveDevice("other"))
        assertEquals(other, viewModel.state.value.removeDevice)

        viewModel.handleIntent(DeviceIntent.ConfirmRemoveDevice)
        advanceUntilIdle()

        assertEquals(listOf("other"), repository.deletedIds)
        assertEquals(listOf(current), viewModel.state.value.devices)
        assertNull(viewModel.state.value.removeDevice)
        assertTrue(viewModel.state.value.isRemoving.not())
    }

    @Test
    fun `failed removal keeps the device and reports the error`() = runTest(dispatcher) {
        val repository = FakeDeviceRepository(Result.success(listOf(current, other)))
        repository.deleteResult = Result.failure(IllegalStateException("network is down"))
        val viewModel = viewModel(repository)
        viewModel.handleIntent(DeviceIntent.Load)
        advanceUntilIdle()

        viewModel.handleIntent(DeviceIntent.OpenRemoveDevice("other"))
        viewModel.handleIntent(DeviceIntent.ConfirmRemoveDevice)
        advanceUntilIdle()

        assertEquals(listOf("other"), repository.deletedIds)
        assertEquals(listOf(current, other), viewModel.state.value.devices)
        assertNull(viewModel.state.value.removeDevice)
    }

    @Test
    fun `current device cannot be removed`() = runTest(dispatcher) {
        val repository = FakeDeviceRepository(Result.success(listOf(current, other)))
        val viewModel = viewModel(repository)
        viewModel.handleIntent(DeviceIntent.Load)
        advanceUntilIdle()

        viewModel.handleIntent(DeviceIntent.OpenRemoveDevice("current"))
        advanceUntilIdle()

        assertNull(viewModel.state.value.removeDevice)
        assertNotNull(viewModel.state.value.devices.firstOrNull { it.isCurrent })
        assertTrue(repository.deletedIds.isEmpty())
    }
}
