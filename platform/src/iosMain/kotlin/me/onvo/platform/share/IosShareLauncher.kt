@file:OptIn(ExperimentalForeignApi::class, BetaInteropApi::class)

package me.onvo.platform.share

import kotlin.coroutines.resume
import kotlinx.cinterop.BetaInteropApi
import kotlinx.cinterop.ExperimentalForeignApi
import kotlinx.cinterop.allocArrayOf
import kotlinx.cinterop.memScoped
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withContext
import me.onvo.platform.system.topMostViewController
import platform.Foundation.NSBundle
import platform.Foundation.NSData
import platform.Foundation.NSDate
import platform.Foundation.NSURL
import platform.Foundation.create
import platform.Foundation.dateWithTimeIntervalSinceNow
import platform.Photos.PHAccessLevelAddOnly
import platform.Photos.PHAssetChangeRequest
import platform.Photos.PHAuthorizationStatusAuthorized
import platform.Photos.PHAuthorizationStatusDenied
import platform.Photos.PHAuthorizationStatusLimited
import platform.Photos.PHAuthorizationStatusRestricted
import platform.Photos.PHPhotoLibrary
import platform.UIKit.UIActivityViewController
import platform.UIKit.UIApplication
import platform.UIKit.UIImage
import platform.UIKit.UIPasteboard
import platform.UIKit.UIPasteboardOptionExpirationDate

private class IosShareLauncher : ShareLauncher {
    override suspend fun share(
        text: String,
        title: String?,
        picture: ByteArray?,
    ): Boolean = withContext(Dispatchers.Main) {
        val presenter = topMostViewController() ?: return@withContext false
        val items = mutableListOf<Any>(text)
        if (picture != null && picture.isNotEmpty()) {
            picture.toUiImage()?.let { items.add(it) }
        }
        val vc = UIActivityViewController(activityItems = items, applicationActivities = null)
        presenter.presentViewController(vc, animated = true, completion = null)
        true
    }

    override suspend fun sharePicture(
        png: ByteArray,
        title: String?,
    ): Boolean = withContext(Dispatchers.Main) {
        val image = png.toUiImage() ?: return@withContext false
        val presenter = topMostViewController() ?: return@withContext false
        val vc = UIActivityViewController(activityItems = listOf(image), applicationActivities = null)
        presenter.presentViewController(vc, animated = true, completion = null)
        true
    }

    override fun has(app: ShareApp): Boolean {
        val scheme =
            when (app) {
                ShareApp.Instagram -> "instagram-stories://share"
                ShareApp.Snapchat -> "snapchat://"
            }
        val url = NSURL.URLWithString(scheme) ?: return false
        return UIApplication.sharedApplication.canOpenURL(url)
    }

    override suspend fun sendPicture(
        png: ByteArray,
        app: ShareApp,
    ): Boolean = withContext(Dispatchers.Main) {
        if (png.isEmpty()) return@withContext false
        when (app) {
            ShareApp.Instagram -> {
                val fbAppId = (NSBundle.mainBundle.objectForInfoDictionaryKey("ONVO_FB_APP_ID") as? String)?.trim().orEmpty()
                val rawUrl =
                    if (fbAppId.isNotEmpty()) {
                        "instagram-stories://share?source_application=$fbAppId"
                    } else {
                        "instagram-stories://share"
                    }
                val url = NSURL.URLWithString(rawUrl) ?: return@withContext false
                if (!UIApplication.sharedApplication.canOpenURL(url)) return@withContext false
                val data = png.toNsData()
                val pasteboardItem = mapOf<Any?, Any>("com.instagram.sharedSticker.backgroundImage" to data)
                val options = mapOf<Any?, Any>(UIPasteboardOptionExpirationDate to NSDate.dateWithTimeIntervalSinceNow(300.0))
                UIPasteboard.generalPasteboard.setItems(listOf(pasteboardItem), options = options)
                UIApplication.sharedApplication.openURL(url, options = emptyMap<Any?, Any>(), completionHandler = null)
                true
            }
            ShareApp.Snapchat -> sharePicture(png, title = null)
        }
    }

    override suspend fun savePicture(
        png: ByteArray,
        name: String,
    ): SaveResult {
        val image = png.toUiImage() ?: return SaveResult.Failed
        val status =
            suspendCancellableCoroutine { cont ->
                PHPhotoLibrary.requestAuthorizationForAccessLevel(PHAccessLevelAddOnly) { s ->
                    if (cont.isActive) cont.resume(s)
                }
            }
        if (status == PHAuthorizationStatusDenied || status == PHAuthorizationStatusRestricted) {
            return SaveResult.Denied
        }
        if (status != PHAuthorizationStatusAuthorized && status != PHAuthorizationStatusLimited) {
            return SaveResult.Failed
        }
        val saved =
            suspendCancellableCoroutine { cont ->
                PHPhotoLibrary.sharedPhotoLibrary().performChanges(
                    { PHAssetChangeRequest.creationRequestForAssetFromImage(image) },
                    completionHandler = { ok, _ -> if (cont.isActive) cont.resume(ok) },
                )
            }
        return if (saved) SaveResult.Saved else SaveResult.Failed
    }
}

private fun ByteArray.toNsData(): NSData = memScoped {
    NSData.create(bytes = allocArrayOf(this@toNsData), length = size.toULong())
}

private fun ByteArray.toUiImage(): UIImage? =
    if (isEmpty()) null else UIImage.imageWithData(toNsData())

actual fun shareLauncher(): ShareLauncher = IosShareLauncher()
