package com.zeldanotes.offline

import android.content.Context
import com.zeldanotes.core.AssetSource

class AndroidAssetSource(private val context: Context, private val base: String) : AssetSource {
    override fun read(path: String): ByteArray? {
        val clean = path.trimStart('/')
        if (clean.contains("..") || clean.startsWith("/")) return null
        return try {
            context.assets.open("$base/$clean").use { it.readBytes() }
        } catch (_: Exception) {
            null
        }
    }

    override fun exists(path: String): Boolean = read(path) != null
}
