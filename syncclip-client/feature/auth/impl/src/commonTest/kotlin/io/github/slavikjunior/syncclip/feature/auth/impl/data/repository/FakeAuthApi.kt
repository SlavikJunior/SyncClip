package io.github.slavikjunior.syncclip.feature.auth.impl.data.repository

import io.github.slavikjunior.syncclip.feature.auth.impl.data.remote.AuthApi
import io.github.slavikjunior.syncclip.feature.auth.impl.data.remote.AuthTokensDto
import io.github.slavikjunior.syncclip.feature.auth.impl.data.remote.FcmRegisterRequestDto
import io.github.slavikjunior.syncclip.feature.auth.impl.data.remote.FirebaseLoginRequestDto
import io.github.slavikjunior.syncclip.feature.auth.impl.data.remote.GuestExchangeDto
import io.github.slavikjunior.syncclip.feature.auth.impl.data.remote.GuestExchangeRequestDto
import io.github.slavikjunior.syncclip.feature.auth.impl.data.remote.PasswordAuthRequestDto

internal class FakeAuthApi(
    var loginResult: Result<AuthTokensDto> = Result.success(
        AuthTokensDto(
            userId = "server-user-1",
            accessToken = "access-token",
            refreshToken = "refresh-token",
        ),
    ),
) : AuthApi {
    var lastLogin: FirebaseLoginRequestDto? = null
    var registeredTokens: MutableList<FcmRegisterRequestDto> = mutableListOf()

    var loginPasswordResult: Result<AuthTokensDto> = loginResult
    var registerPasswordResult: Result<AuthTokensDto> = loginResult
    var lastPasswordLogin: PasswordAuthRequestDto? = null
    var lastPasswordRegister: PasswordAuthRequestDto? = null

    override suspend fun login(request: FirebaseLoginRequestDto): Result<AuthTokensDto> {
        lastLogin = request
        return loginResult
    }

    override suspend fun loginPassword(request: PasswordAuthRequestDto): Result<AuthTokensDto> {
        lastPasswordLogin = request
        return loginPasswordResult
    }

    override suspend fun registerPassword(request: PasswordAuthRequestDto): Result<AuthTokensDto> {
        lastPasswordRegister = request
        return registerPasswordResult
    }

    override suspend fun registerFcmToken(request: FcmRegisterRequestDto): Result<Unit> {
        registeredTokens += request
        return Result.success(Unit)
    }

    var guestResult: Result<GuestExchangeDto> = Result.success(
        GuestExchangeDto(
            userId = "guest-user",
            deviceId = "guest-device",
            accessToken = "guest-access",
            expiresAt = "2026-11-29T12:00:00Z",
        ),
    )
    var lastGuestRequest: GuestExchangeRequestDto? = null

    override suspend fun exchangeGuest(
        request: GuestExchangeRequestDto,
    ): Result<GuestExchangeDto> {
        lastGuestRequest = request
        return guestResult
    }
}
