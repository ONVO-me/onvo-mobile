package me.onvo.data.media

actual fun gifKey(): String = System.getProperty("onvo.giphyKey").orEmpty()
