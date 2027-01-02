package me.onvo.composeApp

import androidx.lifecycle.SavedStateHandle
import kotlin.reflect.KClass
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertTrue
import kotlin.time.Instant
import kotlinx.collections.immutable.persistentListOf
import me.onvo.composeApp.di.appModules
import me.onvo.composeApp.shell.Screens
import me.onvo.data.config.BaseUrlProvider
import me.onvo.data.config.LocalBackend
import me.onvo.data.config.StaticBaseUrlProvider
import org.koin.core.KoinApplication
import org.koin.core.annotation.KoinInternalApi
import org.koin.core.parameter.ParametersHolder
import org.koin.core.qualifier.Qualifier
import org.koin.dsl.koinApplication
import org.koin.dsl.module

/**
 * Builds everything the app is made of once, so that a missing binding fails here and not on a
 * phone. What a screen hands to its view model is made up by [SampleParameters].
 */
@OptIn(KoinInternalApi::class)
class DiGraphTest {
    private val app: KoinApplication =
        koinApplication(createEagerInstances = false) {
            // Nobody listens on this port: view models that load at once must not reach a real server.
            val nowhere = module { single<BaseUrlProvider> { StaticBaseUrlProvider(LocalBackend.forHost("127.0.0.1", port = 9)) } }
            modules(appModules() + module { single { SavedStateHandle() } } + nowhere)
        }

    @AfterTest
    fun close() = app.close()

    @Test
    fun everyBindingCanBeMade() {
        val koin = app.koin
        val root = koin.scopeRegistry.rootScope.scopeQualifier
        val scopes = mutableMapOf<Qualifier, org.koin.core.scope.Scope>()
        val definitions =
            koin.instanceRegistry.instances.values
                .map { it.beanDefinition }
                .distinct()
        assertTrue(definitions.size > 50, "the modules are there")
        val missing =
            definitions.mapNotNull { definition ->
                val scope =
                    if (definition.scopeQualifier == root) {
                        koin.scopeRegistry.rootScope
                    } else {
                        scopes.getOrPut(
                            definition.scopeQualifier,
                        ) { koin.createScope(definition.scopeQualifier.value, definition.scopeQualifier) }
                    }
                runCatching { scope.get<Any>(definition.primaryType, definition.qualifier) { SampleParameters() } }
                    .exceptionOrNull()
                    ?.let { "${definition.primaryType.simpleName}: ${generateSequence(it) { error -> error.cause }.last().message}" }
            }
        if (missing.isNotEmpty()) println("DiGraphTest missing bindings:\n" + missing.joinToString("\n"))
        assertEquals(emptyList(), missing, missing.joinToString("\n"))
    }

    @Test
    fun screensRegisterWithoutDuplicates() {
        val screens = Screens(features)
        assertTrue(screens.slots.isNotEmpty(), "feature slots are registered")
    }

    @Test
    fun composableInjectedPlatformBridgesAreBound() {
        val koin = app.koin
        assertTrue(koin.get<me.onvo.platform.media.MediaFiles>() === me.onvo.platform.media.PlatformMedia.files)
        assertTrue(koin.get<me.onvo.platform.media.MediaExporter>() === me.onvo.platform.media.PlatformMedia.exporter)
        assertTrue(koin.getOrNull<me.onvo.domain.crew.CrewRepository>() != null, "CrewRepository is bound")
        assertTrue(koin.getOrNull<me.onvo.domain.membership.GiftsRepository>() != null, "GiftsRepository is bound")
        assertTrue(koin.getOrNull<me.onvo.domain.build.BuilderRepository>() != null, "BuilderRepository is bound")
        assertTrue(koin.getOrNull<me.onvo.domain.build.MindwireChatClient>() != null, "MindwireChatClient is bound")
        assertTrue(koin.getOrNull<me.onvo.feature.studio.chat.BuildDesk>() != null, "BuildDesk is bound")
    }
}

/** Gives a definition whatever plain values it asks for. Services are never made up. */
private class SampleParameters : ParametersHolder() {
    override fun <T> elementAt(
        i: Int,
        clazz: KClass<*>,
    ): T = getOrNull(clazz) ?: error("No sample of $clazz")

    @Suppress("UNCHECKED_CAST")
    override fun <T> getOrNull(clazz: KClass<*>): T? = sample(clazz.java) as T?

    private fun sample(type: Class<*>): Any? = when {
        type == String::class.java -> "1"
        type == Boolean::class.java || type == java.lang.Boolean::class.java -> false
        type == Int::class.java || type == Integer::class.java -> 1
        type == Long::class.java || type == java.lang.Long::class.java -> 1L
        type == Float::class.java || type == java.lang.Float::class.java -> 0f
        type == Double::class.java || type == java.lang.Double::class.java -> 0.0
        type == Instant::class.java -> Instant.fromEpochSeconds(0)
        type.isEnum -> type.enumConstants.first()
        List::class.java.isAssignableFrom(type) -> persistentListOf<Any>()
        type.fields.any { it.name == "INSTANCE" } -> type.getField("INSTANCE").get(null)
        type.isSealed -> type.permittedSubclasses.firstNotNullOfOrNull(::sample)
        type.methods.any { it.name == "component1" } || type.name == "me.onvo.feature.studio.handoff.Handoff" -> record(type)
        else -> null
    }

    private fun record(type: Class<*>): Any? = type.constructors
        .filterNot { it.isSynthetic }
        .maxByOrNull { it.parameterCount }
        // Null for what may be missing. A value that must be there makes its class refuse, and then it gets samples.
        ?.let { make -> make.newInstance(*make.parameterTypes.map(::sample).toTypedArray()) }
}
