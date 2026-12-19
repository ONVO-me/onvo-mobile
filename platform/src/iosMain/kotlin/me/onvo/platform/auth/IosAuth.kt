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
 * ASWebAuthenticationSession bridge matching shipping iOS:
 * - `prefersEphemeralWebBrowserSession = false` so Safari SSO cookies can be reused
 * - Modern `connectedScenes` presentation anchor (no deprecated `UIApplication.keyWindow`)
 * - Strict `onvo://oauth/{provider}/callback?nonce=...&ott=...` validation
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
            session =
                ASWebAuthenticationSession(
                    uRL = url,
                    callbackURLScheme = callbackScheme,
                    completionHandler = { redirectUrl: NSURL?, error: NSError? ->
                        @Suppress("UNUSED_EXPRESSION")
                        anchor // Retain weak presentationContextProvider until callback fires.
                        session = null
                        val result =
                            when {
                                error != null -> {
                                    // ASWebAuthenticationSessionErrorCodeCanceledLogin = 1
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
                                            ?.map { it.name to it.value }
                                            .orEmpty()
                                    val hasUserInfoOrPort =
                                        components?.user != null ||
                                            components?.password != null ||
                                            components?.port != null
                                    parseAndValidateOAuthCallback(
                                        scheme = components?.scheme,
                                        host = components?.host,
                                        path = components?.path,
                                        hasUserInfoOrPort = hasUserInfoOrPort,
                                        queryItems = items,
                                        expectedScheme = callbackScheme,
                                    )
                                }
                                else -> OAuthLaunchResult.Cancelled
                            }
                        if (cont.isActive) cont.resume(result)
                    },
                )
            session?.presentationContextProvider = anchor
            session?.prefersEphemeralWebBrowserSession = false
            if (session?.start() != true) {
                session = null
                if (cont.isActive) {
                    cont.resume(OAuthLaunchResult.Failed("ASWebAuthenticationSession failed to start"))
                }
            }
            cont.invokeOnCancellation {
                session?.cancel()
                session = null
            }
        }
    }
}

private class WebAuthPresentationProvider :
    NSObject(),
    ASWebAuthenticationPresentationContextProvidingProtocol {
    override fun presentationAnchorForWebAuthenticationSession(session: ASWebAuthenticationSession): ASPresentationAnchor =
        activeKeyWindow()
}

/**
 * Native Sign in with Apple via `ASAuthorizationController` with a cryptographically random
 * 32-byte nonce hashed with SHA-256 (fixes the shipping iOS missing-nonce bug).
 */
class IosAppleSignInLauncher : AppleSignInLauncher {
    override suspend fun launch(): AppleSignInResult = withContext(Dispatchers.Main) {
        val rawNonce = generateRandomNonce(32)
        val hashedNonce = sha256Hex(rawNonce)

        suspendCancellableCoroutine { cont ->
            val provider = ASAuthorizationAppleIDProvider()
            val request =
                provider.createRequest().apply {
                    requestedScopes = listOf(ASAuthorizationScopeFullName, ASAuthorizationScopeEmail)
                    nonce = hashedNonce
                }

            var retainedDelegate: AppleAuthDelegate? = null
            val delegate =
                AppleAuthDelegate(
                    onComplete = { result ->
                        retainedDelegate = null
                        if (cont.isActive) cont.resume(result)
                    },
                    rawNonce = rawNonce,
                )
            retainedDelegate = delegate

            val controller = ASAuthorizationController(authorizationRequests = listOf(request))
            controller.delegate = delegate
            controller.presentationContextProvider = delegate
            cont.invokeOnCancellation {
                retainedDelegate = null
            }
            controller.performRequests()
            // Keep reference live until callback clears it.
            @Suppress("UNUSED_EXPRESSION")
            retainedDelegate
        }
    }
}

private class AppleAuthDelegate(
    private val onComplete: (AppleSignInResult) -> Unit,
    private val rawNonce: String,
) : NSObject(),
    ASAuthorizationControllerDelegateProtocol,
    ASAuthorizationControllerPresentationContextProvidingProtocol {
    override fun authorizationController(
        controller: ASAuthorizationController,
        didCompleteWithAuthorization: ASAuthorization,
    ) {
        val credential = didCompleteWithAuthorization.credential as? ASAuthorizationAppleIDCredential
        val tokenData = credential?.identityToken
        if (credential == null || tokenData == null) {
            onComplete(AppleSignInResult.Failed("Apple Sign-In returned no identity token"))
            return
        }
        val identityToken = tokenData.decodeUtf8String()
        if (identityToken.isEmpty()) {
            onComplete(AppleSignInResult.Failed("Apple Sign-In identity token was empty"))
            return
        }
        val nameParts = credential.fullName
        val given = (nameParts?.givenName ?: "").trim()
        val family = (nameParts?.familyName ?: "").trim()
        val fullName = listOf(given, family).filter(String::isNotEmpty).joinToString(" ").ifEmpty { null }
        onComplete(
            AppleSignInResult.Success(
                identityToken = identityToken,
                email = credential.email,
                fullName = fullName,
                rawNonce = rawNonce,
            ),
        )
    }

    override fun authorizationController(
        controller: ASAuthorizationController,
        didCompleteWithError: NSError,
    ) {
        // ASAuthorizationErrorCanceled = 1001
        val result =
            if (didCompleteWithError.code == 1001L) {
                AppleSignInResult.Cancelled
            } else {
                AppleSignInResult.Failed(didCompleteWithError.localizedDescription)
            }
        onComplete(result)
    }

    override fun presentationAnchorForAuthorizationController(controller: ASAuthorizationController): ASPresentationAnchor =
        activeKeyWindow()
}

private fun activeKeyWindow(): UIWindow {
    val scenes =
        UIApplication.sharedApplication.connectedScenes
            .mapNotNull { it as? UIWindowScene }
    val preferredScene =
        scenes.firstOrNull { it.activationState == UISceneActivationStateForegroundActive }
            ?: scenes.firstOrNull()
    val windows = preferredScene?.windows?.filterIsInstance<UIWindow>().orEmpty()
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
