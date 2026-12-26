package me.onvo.platform.push

import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.flowOf

actual class PushTokenProviderFactory {
    actual fun create(): PushTokenProvider = NoPushTokens
}

private object NoPushTokens : PushTokenProvider {
    override val isConfigured = false

    override suspend fun currentToken(): String? = null

    override fun tokenStream(): Flow<String?> = flowOf(null)

    override suspend fun forget() = true
}

actual class PushPermissionFactory {
    actual fun create(tokens: PushTokenProvider): PushPermission = NoPushPermission
}

private object NoPushPermission : PushPermission {
    override val access: StateFlow<PushAccess> = MutableStateFlow(PushAccess.Unavailable)

    override fun refresh() = Unit

    override suspend fun request() = PushAccess.Unavailable

    override fun openSettings() = Unit
}
