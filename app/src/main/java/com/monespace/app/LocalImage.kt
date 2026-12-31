package com.monespace.app

import android.util.LruCache
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** Images déjà lues, 48 Mo au plus : une liste revue s'affiche sans clignoter. */
private val cache = object : LruCache<String, ImageBitmap>(48 * 1024) {
    override fun sizeOf(key: String, value: ImageBitmap) = maxOf(1, value.width * value.height * 4 / 1024)
}

@Composable
fun LocalImage(
    id: String,
    files: DrawingFiles,
    maxSide: Int,
    description: String?,
    modifier: Modifier,
    scale: ContentScale = ContentScale.Fit,
) {
    val key = "$id/$maxSide"
    var image by remember(key) { mutableStateOf(cache.get(key)) }
    LaunchedEffect(key) {
        if (image == null) {
            image = withContext(Dispatchers.IO) { files.load(id, maxSide)?.asImageBitmap() }
                ?.also { cache.put(key, it) }
        }
    }
    Box(modifier.clip(MaterialTheme.shapes.small).background(MaterialTheme.colorScheme.surfaceVariant)) {
        image?.let { Image(it, description, Modifier.fillMaxSize(), contentScale = scale) }
    }
}
