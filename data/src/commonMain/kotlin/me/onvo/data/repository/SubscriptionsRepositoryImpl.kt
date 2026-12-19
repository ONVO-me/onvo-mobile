package me.onvo.data.repository

import io.ktor.client.HttpClient
import io.ktor.http.HttpMethod
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.buildJsonObject
import kotlinx.serialization.json.put
import me.onvo.core.error.AppError
import me.onvo.core.result.AppResult
import me.onvo.core.result.map
import me.onvo.data.config.ApiV3
import me.onvo.domain.repository.PlusStatus
import me.onvo.domain.repository.SubscriptionsRepository

/** `/v3` implementation of [SubscriptionsRepository] (`subscriptions/{me,portal,apple}`). */
class SubscriptionsRepositoryImpl(
    private val http: HttpClient,
) : SubscriptionsRepository {
    override suspend fun me(): AppResult<PlusStatus, AppError> =
        http.v3<PlusStatusV3Dto>(ApiV3.SubscriptionsMe).map { it.toDomain() }

    override suspend fun portal(): AppResult<String, AppError> =
        http.v3<PortalUrlV3Dto>(ApiV3.SubscriptionsPortal, HttpMethod.Post).map { it.url }

    override suspend fun linkAppleTransaction(signedTransaction: String): AppResult<PlusStatus, AppError> {
        if (signedTransaction.isBlank()) {
            return AppResult.failure(AppError.Network.ClientError(400, "Missing signed_transaction"))
        }
        return http.v3<PlusStatusV3Dto>(
            path = ApiV3.SubscriptionsApple,
            method = HttpMethod.Post,
            body = buildJsonObject { put("signed_transaction", signedTransaction) },
        ).map { it.toDomain() }
    }

    @Serializable
    private data class PlusStatusV3Dto(
        @SerialName("plus_active") val plusActive: Boolean = false,
        @SerialName("apple_available") val appleAvailable: Boolean = false,
        val plan: String? = null,
        val state: String? = null,
        val provider: String? = null,
        @SerialName("current_period_end") val currentPeriodEnd: String? = null,
    ) {
        fun toDomain(): PlusStatus = PlusStatus(
            plusActive = plusActive,
            appleAvailable = appleAvailable,
            plan = plan,
            state = state,
            provider = provider,
            currentPeriodEnd = currentPeriodEnd,
        )
    }

    @Serializable
    private data class PortalUrlV3Dto(
        val url: String = "",
    )
}
