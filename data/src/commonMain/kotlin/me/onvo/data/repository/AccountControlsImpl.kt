package me.onvo.data.repository

import io.ktor.client.HttpClient
import io.ktor.http.HttpMethod
import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlinx.serialization.json.*
import me.onvo.core.result.map
import me.onvo.domain.repository.*

class AccountControlsImpl(private val client: HttpClient) : AccountControls {
    override suspend fun emailStatus() = client.v3<Details>("settings").map {
        EmailStatus(it.user.email, it.user.emailVerified)
    }
    override suspend fun resendVerification() = client.ack("auth/verify/request", HttpMethod.Post)

    override suspend fun devices() = client.v3<List<Device>>("devices").map { rows ->
        rows.map { DeviceSession(it.id, it.model.orEmpty(), it.platform, it.lastSeen, it.current, it.ipAddress) }
    }
    override suspend fun revoke(id: String) = client.ack("devices/$id", HttpMethod.Delete)

    override suspend fun blockedWords() = client.v3<Words>("settings/safety/blocked-words").map { it.words }
    override suspend fun saveBlockedWords(words: List<String>) =
        client.v3<Words>("settings/safety/blocked-words", HttpMethod.Post, buildJsonObject {
            put("words", JsonArray(words.map(::JsonPrimitive)))
        }).map { it.words }

    override suspend fun linkCard() = client.v3<Details>("settings").map {
        val og = it.preferences?.og
        LinkCard(og?.accent.orEmpty(), og?.tagline.orEmpty())
    }
    override suspend fun saveLinkCard(card: LinkCard) =
        client.ack("settings/og", HttpMethod.Put, buildJsonObject {
            put("accent", card.accent.trim())
            put("tagline", card.tagline.trim())
        })
    override suspend fun gender() = client.v3<Details>("settings").map { it.user.gender.orEmpty() }
    override suspend fun saveGender(value: String) =
        client.ack("settings/gender", HttpMethod.Post, buildJsonObject { put("gender", value.trim()) })

    override suspend fun schedules(type: ScheduleType) = client.v3<List<Schedule>>("settings/schedules").map { rows ->
        rows.filter { it.type == type.wire }.map { DailyWindow(it.id, it.starts.orEmpty().take(5), it.ends.orEmpty().take(5)) }
    }
    override suspend fun addHours(type: ScheduleType, start: String, end: String) =
        client.v3<Created>("settings/schedules", HttpMethod.Post, buildJsonObject {
            put("type", type.wire)
            put("starts_at", start)
            put("ends_at", end)
        }).map { it.id }
    override suspend fun removeHours(id: String) = client.ack("settings/schedules/$id", HttpMethod.Delete)

    @Serializable private data class Device(
        val id: String,
        val platform: String,
        @SerialName("device_model") val model: String? = null,
        @SerialName("last_seen_at") val lastSeen: String,
        @SerialName("is_current") val current: Boolean = false,
        @SerialName("ip_address") val ipAddress: String? = null,
    )
    @Serializable private data class Words(@SerialName("blocked_words") val words: List<String>)
    @Serializable private data class Details(val user: Account, val preferences: Preferences? = null)
    @Serializable private data class Account(
        val gender: String? = null,
        val email: String? = null,
        @SerialName("email_verified") val emailVerified: Boolean = false,
    )
    @Serializable private data class Preferences(val og: Card? = null)
    @Serializable private data class Card(val accent: String? = null, val tagline: String? = null)
    @Serializable private data class Created(val id: String)
    @Serializable private data class Schedule(
        val id: String, val type: String,
        @SerialName("starts_at") val starts: String? = null,
        @SerialName("ends_at") val ends: String? = null,
    )
}
