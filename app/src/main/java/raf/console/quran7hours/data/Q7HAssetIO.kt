package raf.console.quran7hours.data

import android.content.Context
import android.graphics.Typeface
import java.io.File
import java.io.FileNotFoundException
import java.io.InputStream

/** One canonical resolver for both tiny retained APK assets and downloaded release resources. */
object Q7HAssetIO {
    fun file(context: Context, path: String): File? {
        if (path.startsWith('/') || path.contains('\\') ||
            path.split('/').any { it == ".." || it == "." || it.isEmpty() }) return null
        return File(AssetPackManager.storageRoot(context.applicationContext), path)
            .takeIf { it.isFile }
    }
    fun open(context: Context, path: String): InputStream = file(context, path)?.inputStream()
        ?: Q7HPackedAssetStore.open(context, path)
        ?: context.assets.open(path)
    fun list(context: Context, path: String): Array<String> =
        (fileDirectory(context, path)?.list().orEmpty().toList() +
            Q7HPackedAssetStore.list(context, path) +
            context.assets.list(path).orEmpty().toList()).distinct().toTypedArray()
    fun typeface(context: Context, path: String): Typeface = file(context, path)?.let {
        Typeface.createFromFile(it)
    } ?: Q7HPackedAssetStore.typeface(context, path)
        ?: Typeface.createFromAsset(context.assets, path)
    private fun fileDirectory(context: Context, path: String): File? {
        if (path.startsWith('/') || path.contains('\\') || path.split('/').any { it == ".." || it == "." || it.isEmpty() }) return null
        return File(AssetPackManager.storageRoot(context.applicationContext),path).takeIf { it.isDirectory }
    }
}
