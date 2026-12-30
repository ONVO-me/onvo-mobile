@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package me.onvo.platform.auth

import kotlin.coroutines.resume
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.addressOf
import kotlinx.cinterop.reinterpret
import kotlinx.cinterop.usePinned
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import platform.AuthenticationServices.ASAuthorization
import platform.AuthenticationServices.ASAuthorizationAppleIDCredential
import platform.AuthenticationServices.ASAuthorizationAppleIDProvider
import platform.AuthenticationServices.ASAuthorizationController
import platform.AuthenticationServices.ASAuthorizationControllerDelegateProtocol
import platform.AuthenticationServices.ASAuthorizationControllerPresentationContextProvidingProtocol
import platform.AuthenticationServices.ASAuthorizationScopeEmail
import platform.AuthenticationServices.ASAuthorizationScopeFullName
import platform.AuthenticationServices.ASPresentationAnchor
import platform.AuthenticationServices.ASWebAuthenticationPresentationContextProvidingProtocol
import platform.AuthenticationServices.ASWebAuthenticationSession
import platform.CoreCrypto.CC_SHA256
import platform.CoreCrypto.CC_SHA256_DIGEST_LENGTH
import platform.Foundation.NSData
import platform.Foundation.NSError
import platform.Foundation.NSURL
import platform.Foundation.NSURLComponents
import platform.Foundation.NSURLQueryItem
import platform.Security.SecRandomCopyBytes
import platform.Security.errSecSuccess
import platform.Security.kSecRandomDefault
import platform.UIKit.UIApplication
import platform.UIKit.UISceneActivationStateForegroundActive
import platform.UIKit.UIWindow
import platform.UIKit.UIWindowScene
import platform.darwin.NSObject
import platform.posix.memcpy

/**
 * ASWebAuthenticationSession bridge with `prefersEphemeralWebBrowserSession = false` so Safari SSO
 * cookies can be reused, matching shipping iOS.
 */
class IosWebOAuthLauncher : WebOAuthLauncher {
    override suspend fun launch(
        authorizationUrl: String,
        callbackScheme: String,
    ): OAuthLaunchResult = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { cont ->
            val url =
                NSURL.URLWithString(authorizationUrl) ?: run {
                    cont.resume(OAuthLaunchResult.Failed("Invalid authorization URL"))
                    return@suspendCancellableCoroutine
                }
            val anchor = WebAuthPresentationProvider()
            var session: ASWebAuthenticationSession? = null
            val webSession =
                ASWebAuthenticationSession(
                    uRL = url,
                    callbackURLScheme = callbackScheme,
                    completionHandler = { redirectUrl: NSURL?, error: NSError? ->
                        @Suppress("UNUSED_EXPRESSION")
                        anchor
                        session = null
                        val result =
                            when {
                                error != null -> {
                                    if (error.code == 1L) {
                                        OAuthLaunchResult.Cancelled
                                    } else {
                                        OAuthLaunchResult.Failed(error.localizedDescription)
                                    }
                                }
                                redirectUrl != null -> {
                                    val components =
                                        NSURLComponents.componentsWithURL(
                                            redirectUrl,
                                            resolvingAgainstBaseURL = false,
                                        )
                                    val items =
                                        components
                                            ?.queryItems
                                            ?.filterIsInstance<NSURLQueryItem>()
                                            .orEmpty()

                                    fun param(name: String): String? = items.firstOrNull { it.name == name }?.value
                                    oauthLaunchResult(
                                        ott = param("ott"),
                                        nonce = param("nonce"),
                                        error = param("error"),
                                        cancelled = param("cancelled"),
                                    )
                                }
                                else -> OAuthLaunchResult.Cancelled
                            }
                        if (cont.isActive) cont.resume(result)
                    },
                )
            session = webSession
            webSession.presentationContextProvider = anchor
            webSession.prefersEphemeralWebBrowserSession = false
            if (!webSession.start()) {
                session = null
                cont.resume(OAuthLaunchResult.Failed("ASWebAuthenticationSession failed to start"))
            }
            cont.invokeOnCancellation {
                session?.cancel()
                session = null
            }
        }
    }
}

/**
 * Native Sign in with Apple bridge with cryptographically secure SHA-256 `nonce`.
 */
class IosAppleSignInLauncher : AppleSignInLauncher {
    override val isAvailable: Boolean = true

    override suspend fun launch(): AppleSignInResult = withContext(Dispatchers.Main) {
        suspendCancellableCoroutine { cont ->
            val rawNonce = generateRandomNonce(32)
            val request =
                ASAuthorizationAppleIDProvider().createRequest().apply {
                    requestedScopes = listOf(ASAuthorizationScopeFullName, ASAuthorizationScopeEmail)
                    nonce = sha256Hex(rawNonce)
                }
            val controller = ASAuthorizationController(authorizationRequests = listOf(request))
            val presentationProvider = AppleSignInPresentationProvider()
            var strongRefs: Triple<ASAuthorizationController, AppleSignInDelegate, AppleSignInPresentationProvider>? = null
            val delegate =
                AppleSignInDelegate { result ->
                    strongRefs = null
                    if (cont.isActive) cont.resume(result)
                }
            strongRefs = Triple(controller, delegate, presentationProvider)
            controller.delegate = delegate
            controller.presentationContextProvider = presentationProvider
            controller.performRequests()
            cont.invokeOnCancellation {
                @Suppress("UNUSED_VALUE")
                strongRefs = null
            }
        }
    }
}

private class AppleSignInDelegate(
    private val onResult: (AppleSignInResult) -> Unit,
) : NSObject(), ASAuthorizationControllerDelegateProtocol {
    override fun authorizationController(
        controller: ASAuthorizationController,
        didCompleteWithAuthorization: ASAuthorization,
    ) {
        val credential = didCompleteWithAuthorization.credential as? ASAuthorizationAppleIDCredential
        val tokenData = credential?.identityToken
        if (credential == null || tokenData == null) {
            onResult(AppleSignInResult.Failed("Missing Apple identity token"))
            return
        }
        val token = tokenData.decodeUtf8String()
        if (token.isEmpty()) {
            onResult(AppleSignInResult.Failed("Empty Apple identity token"))
            return
        }
        val given = credential.fullName?.givenName?.trim().orEmpty()
        val family = credential.fullName?.familyName?.trim().orEmpty()
        val fullName = listOf(given, family).filter(String::isNotEmpty).joinToString(" ").ifEmpty { null }
        onResult(
            AppleSignInResult.Success(
                identityToken = token,
                email = credential.email?.takeIf(String::isNotBlank),
                fullName = fullName,
            ),
        )
    }

    override fun authorizationController(
        controller: ASAuthorizationController,
        didCompleteWithError: NSError,
    ) {
        // ASAuthorizationErrorCanceled = 1001
        if (didCompleteWithError.code == 1001L) {
            onResult(AppleSignInResult.Cancelled)
        } else {
            onResult(AppleSignInResult.Failed(didCompleteWithError.localizedDescription))
        }
    }
}

private class WebAuthPresentationProvider :
    NSObject(), ASWebAuthenticationPresentationContextProvidingProtocol {
    override fun presentationAnchorForWebAuthenticationSession(session: ASWebAuthenticationSession): ASPresentationAnchor =
        activePresentationWindow()
}

private class AppleSignInPresentationProvider :
    NSObject(), ASAuthorizationControllerPresentationContextProvidingProtocol {
    override fun presentationAnchorForAuthorizationController(controller: ASAuthorizationController): ASPresentationAnchor =
        activePresentationWindow()
}

private fun activePresentationWindow(): UIWindow {
    val scenes = UIApplication.sharedApplication.connectedScenes.filterIsInstance<UIWindowScene>()
    val active = scenes.firstOrNull { it.activationState == UISceneActivationStateForegroundActive } ?: scenes.firstOrNull()
    val windows = active?.windows?.filterIsInstance<UIWindow>().orEmpty()
    return windows.firstOrNull { it.isKeyWindow() }
        ?: windows.firstOrNull()
        ?: UIWindow()
}

private const val NONCE_CHARSET = "0123456789ABCDEFGHIJKLMNOPQRSTUVXYZabcdefghijklmnopqrstuvwxyz-._"

private fun generateRandomNonce(length: Int): String {
    val randomBytes = ByteArray(length)
    val status =
        randomBytes.usePinned { pinned ->
            SecRandomCopyBytes(kSecRandomDefault, length.toULong(), pinned.addressOf(0))
        }
    check(status == errSecSuccess) { "SecRandomCopyBytes failed with status $status" }
    return buildString(length) {
        for (b in randomBytes) {
            val idx = (b.toInt() and 0xFF) % NONCE_CHARSET.length
            append(NONCE_CHARSET[idx])
        }
    }
}

private fun sha256Hex(input: String): String {
    val inputBytes = input.encodeToByteArray()
    val digest = ByteArray(CC_SHA256_DIGEST_LENGTH)
    inputBytes.usePinned { inPinned ->
        digest.usePinned { outPinned ->
            CC_SHA256(
                inPinned.addressOf(0),
                inputBytes.size.toUInt(),
                outPinned.addressOf(0).reinterpret(),
            )
        }
    }
    return buildString(digest.size * 2) {
        for (b in digest) {
            val v = b.toInt() and 0xFF
            append("0123456789abcdef"[v ushr 4])
            append("0123456789abcdef"[v and 0x0F])
        }
    }
}

private fun NSData.decodeUtf8String(): String {
    val len = length.toInt()
    if (len <= 0) return ""
    val out = ByteArray(len)
    out.usePinned { pinned ->
        memcpy(pinned.addressOf(0), bytes, length)
    }
    return out.decodeToString()
}

actual class WebOAuthLauncherFactory {
    actual fun create(): WebOAuthLauncher = IosWebOAuthLauncher()
}

actual class AppleSignInLauncherFactory {
    actual fun create(): AppleSignInLauncher = IosAppleSignInLauncher()
}
