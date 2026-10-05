/*
 * ANKA Browser — dosya paylaşım sağlayıcısı (ContentProvider)
 *
 * Bildirimde `android:authorities="com.anka.browser.files"` ile tanımlıdır.
 * AndroidX kullanılmadığı için FileProvider'ın yerini alan, bağımlılıksız ve
 * kısıtlı bir uygulamadır: yalnızca paylaşım dizini (cacheDir/shared) ve
 * indirilenler dizini (filesDir/downloads) altındaki dosyaları, salt okunur
 * biçimde, yol doğrulaması yaparak sunar.
 *
 * SPDX-License-Identifier: GPL-3.0-or-later
 */
package com.anka.browser

import android.content.ContentProvider
import android.content.ContentValues
import android.content.Context
import android.database.Cursor
import android.database.MatrixCursor
import android.net.Uri
import android.os.ParcelFileDescriptor
import android.provider.OpenableColumns
import android.util.Log
import java.io.File
import java.io.FileNotFoundException

class AnkaFileProvider : ContentProvider() {

    override fun onCreate(): Boolean = true

    override fun getType(uri: Uri): String? {
        val file = resolve(uri) ?: return null
        return MimeTypes.forPath(file.name)
    }

    override fun query(
        uri: Uri,
        projection: Array<out String>?,
        selection: String?,
        selectionArgs: Array<out String>?,
        sortOrder: String?
    ): Cursor? {
        val file = resolve(uri) ?: return null
        val columns = projection ?: arrayOf(
            OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)
        val cursor = MatrixCursor(columns, 1)
        val row = cursor.newRow()
        for (column in columns) {
            when (column) {
                OpenableColumns.DISPLAY_NAME -> row.add(file.name)
                OpenableColumns.SIZE -> row.add(file.length())
                "_data" -> row.add(file.absolutePath)
                else -> row.add(null)
            }
        }
        return cursor
    }

    override fun openFile(uri: Uri, mode: String): ParcelFileDescriptor {
        if (mode.contains('w') || mode.contains('a')) {
            throw FileNotFoundException("ANKA paylaşım sağlayıcısı salt okunurdur: $uri")
        }
        val file = resolve(uri) ?: throw FileNotFoundException("Dosya bulunamadı: $uri")
        if (!file.exists()) throw FileNotFoundException("Dosya yok: ${file.absolutePath}")
        return ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }

    override fun insert(uri: Uri, values: ContentValues?): Uri? =
        throw UnsupportedOperationException("ANKA paylaşım sağlayıcısı ekleme desteklemez")

    override fun delete(uri: Uri, selection: String?, selectionArgs: Array<out String>?): Int =
        throw UnsupportedOperationException("ANKA paylaşım sağlayıcısı silme desteklemez")

    override fun update(
        uri: Uri,
        values: ContentValues?,
        selection: String?,
        selectionArgs: Array<out String>?
    ): Int = throw UnsupportedOperationException("ANKA paylaşım sağlayıcısı güncelleme desteklemez")

    /**
     * İçerik URI'sini gerçek dosyaya çözer. `../` gibi kaçış denemeleri
     * kanonik yol karşılaştırmasıyla reddedilir.
     */
    private fun resolve(uri: Uri): File? {
        val context = context ?: return null
        val name = uri.lastPathSegment ?: return null
        if (name.isEmpty() || name.contains('/') || name.contains('\\') ||
            name == "." || name == "..") {
            Log.w(TAG, "geçersiz paylaşım isteği: $uri")
            return null
        }
        for (root in roots(context)) {
            val candidate = File(root, name)
            val canonicalRoot = try { root.canonicalFile } catch (e: Exception) { root }
            val canonicalFile = try { candidate.canonicalFile } catch (e: Exception) { candidate }
            if (!canonicalFile.path.startsWith(canonicalRoot.path + File.separator)) continue
            if (canonicalFile.isFile) return canonicalFile
        }
        Log.w(TAG, "paylaşım dizini dışında dosya istendi: $name")
        return null
    }

    companion object {
        const val TAG = "AnkaFileProvider"
        const val AUTHORITY = "com.anka.browser.files"

        fun roots(context: Context): List<File> = listOf(
            File(context.cacheDir, "shared"),
            File(context.filesDir, "downloads")
        )

        /** Dosyayı paylaşım dizinine kopyalar ve içerik URI'si üretir. */
        fun uriFor(context: Context, source: File, displayName: String? = null): Uri? {
            if (!source.isFile) return null
            val shared = File(context.cacheDir, "shared").apply { mkdirs() }
            val name = (displayName ?: source.name).substringAfterLast('/').ifEmpty { "dosya" }
            val target = File(shared, name)
            return try {
                source.inputStream().use { input ->
                    target.outputStream().use { output -> input.copyTo(output) }
                }
                builder(target)
            } catch (e: Exception) {
                Log.w(TAG, "dosya paylaşıma hazırlanamadı: ${e.message}")
                null
            }
        }

        private fun builder(file: File): Uri = Uri.Builder()
            .scheme("content")
            .authority(AUTHORITY)
            .appendPath(file.name)
            .build()
    }
}
