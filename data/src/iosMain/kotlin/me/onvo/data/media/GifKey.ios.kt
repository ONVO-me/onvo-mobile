package me.onvo.data.media

import platform.Foundation.NSBundle

actual fun gifKey(): String = (NSBundle.mainBundle.objectForInfoDictionaryKey("ONVO_GIPHY_KEY") as? String)?.trim().orEmpty()
