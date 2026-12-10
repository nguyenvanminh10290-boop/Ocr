package com.example.editor

import android.content.Context
import android.graphics.Typeface
import android.net.Uri
import android.provider.OpenableColumns
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.core.content.res.ResourcesCompat
import com.example.R
import java.io.File
import java.io.IOException

object FontLibraryManager {

    private const val CUSTOM_FONTS_DIR = "custom_fonts"

    val builtInFonts: List<EditorFontItem> = listOf(
        EditorFontItem(
            id = "builtin_be_vietnam_pro",
            displayName = "Be Vietnam Pro",
            category = "CapCut Sans",
            resId = R.font.be_vietnam_pro
        ),
        EditorFontItem(
            id = "builtin_montserrat",
            displayName = "Montserrat",
            category = "CapCut Sans",
            resId = R.font.montserrat
        ),
        EditorFontItem(
            id = "builtin_oswald",
            displayName = "Oswald (Short Cao)",
            category = "CapCut Sans",
            resId = R.font.oswald
        ),
        EditorFontItem(
            id = "builtin_plus_jakarta",
            displayName = "Plus Jakarta Sans",
            category = "CapCut Sans",
            resId = R.font.plus_jakarta_sans
        ),
        EditorFontItem(
            id = "builtin_space_grotesk",
            displayName = "Space Grotesk",
            category = "CapCut Sans",
            resId = R.font.space_grotesk
        ),
        EditorFontItem(
            id = "builtin_playfair",
            displayName = "Playfair Display",
            category = "Điện ảnh Serif",
            resId = R.font.playfair_display
        ),
        EditorFontItem(
            id = "builtin_merriweather",
            displayName = "Merriweather",
            category = "Điện ảnh Serif",
            resId = R.font.merriweather
        ),
        EditorFontItem(
            id = "builtin_lobster",
            displayName = "Lobster",
            category = "Nghệ thuật",
            resId = R.font.lobster
        ),
        EditorFontItem(
            id = "builtin_dancing_script",
            displayName = "Dancing Script",
            category = "Nghệ thuật",
            resId = R.font.dancing_script
        ),
        EditorFontItem(
            id = "builtin_jetbrains_mono",
            displayName = "JetBrains Mono",
            category = "Kỹ thuật",
            resId = R.font.jetbrains_mono
        )
    )

    fun loadAllFonts(context: Context): List<EditorFontItem> {
        val customFonts = loadCustomFonts(context)
        return customFonts + builtInFonts
    }

    fun loadCustomFonts(context: Context): List<EditorFontItem> {
        val dir = File(context.filesDir, CUSTOM_FONTS_DIR)
        if (!dir.exists() || !dir.isDirectory) return emptyList()
        return dir.listFiles()
            ?.filter { file ->
                file.isFile && (file.extension.equals("ttf", ignoreCase = true) ||
                    file.extension.equals("otf", ignoreCase = true))
            }
            ?.sortedByDescending { it.lastModified() }
            ?.map { file ->
                val rawName = file.nameWithoutExtension
                    .replace(Regex("^[0-9]+_"), "")
                    .replace('_', ' ')
                    .trim()
                    .ifBlank { file.nameWithoutExtension }
                EditorFontItem(
                    id = "custom_${file.name}",
                    displayName = rawName,
                    category = "Font .TTF đã nhập",
                    customFilePath = file.absolutePath,
                    isCustom = true
                )
            }
            .orEmpty()
    }

    fun importCustomFont(context: Context, uri: Uri): Result<EditorFontItem> {
        return runCatching {
            val originalName = resolveDisplayName(context, uri)
            val ext = originalName.substringAfterLast('.', "").lowercase()
            if (ext !in setOf("ttf", "otf")) {
                // Still verify header bytes in case document URI didn't carry filename extension
                if (!hasValidFontHeader(context, uri)) {
                    throw IOException("Tệp đã chọn không phải font .TTF hoặc .OTF hợp lệ.")
                }
            }

            val dir = File(context.filesDir, CUSTOM_FONTS_DIR).apply { mkdirs() }
            val safeBase = originalName.substringBeforeLast('.')
                .replace(Regex("[^a-zA-Z0-9_\\-\\p{L} ]"), "_")
                .trim()
                .replace(' ', '_')
                .ifBlank { "Custom_Font" }
            val finalExt = if (ext == "otf") "otf" else "ttf"
            val targetFile = File(dir, "${System.currentTimeMillis()}_${safeBase}.$finalExt")

            context.contentResolver.openInputStream(uri)?.use { input ->
                targetFile.outputStream().use { output ->
                    val copied = input.copyTo(output)
                    if (copied < 64L) {
                        throw IOException("Tệp font quá nhỏ hoặc bị hỏng.")
                    }
                }
            } ?: throw IOException("Không thể đọc tệp font từ bộ nhớ.")

            // Validate that Android font engine can parse this TTF/OTF binary
            val checkHeader = targetFile.inputStream().use { stream ->
                val buf = ByteArray(4)
                val read = stream.read(buf)
                read == 4 && isValidSfntSignature(buf)
            }
            if (!checkHeader) {
                targetFile.delete()
                throw IOException("Định dạng font TTF/OTF không hợp lệ.")
            }

            val parsedTypeface = runCatching { Typeface.createFromFile(targetFile) }.getOrNull()
            if (parsedTypeface == null) {
                targetFile.delete()
                throw IOException("Hệ thống không thể nạp tệp font này.")
            }

            val cleanDisplayName = safeBase.replace('_', ' ')
            EditorFontItem(
                id = "custom_${targetFile.name}",
                displayName = cleanDisplayName,
                category = "Font .TTF đã nhập",
                customFilePath = targetFile.absolutePath,
                isCustom = true
            )
        }
    }

    fun deleteCustomFont(fontItem: EditorFontItem): Boolean {
        val path = fontItem.customFilePath ?: return false
        return runCatching { File(path).delete() }.getOrDefault(false)
    }

    fun resolveComposeFontFamily(context: Context, fontItem: EditorFontItem): FontFamily {
        val customPath = fontItem.customFilePath
        if (customPath != null) {
            val file = File(customPath)
            if (file.exists()) {
                val tf = runCatching { Typeface.createFromFile(file) }.getOrNull()
                if (tf != null) {
                    return FontFamily(androidx.compose.ui.text.font.Typeface(tf))
                }
            }
        }
        val resId = fontItem.resId
        if (resId != null) {
            return FontFamily(
                Font(resId, FontWeight.Normal),
                Font(resId, FontWeight.Bold)
            )
        }
        return FontFamily.SansSerif
    }

    fun resolveAndroidTypeface(context: Context, fontItem: EditorFontItem): Typeface {
        val customPath = fontItem.customFilePath
        if (customPath != null) {
            val file = File(customPath)
            if (file.exists()) {
                runCatching { Typeface.createFromFile(file) }.getOrNull()?.let { return it }
            }
        }
        val resId = fontItem.resId
        if (resId != null) {
            runCatching { ResourcesCompat.getFont(context, resId) }.getOrNull()?.let { return it }
        }
        return Typeface.DEFAULT_BOLD
    }

    private fun hasValidFontHeader(context: Context, uri: Uri): Boolean {
        return runCatching {
            context.contentResolver.openInputStream(uri)?.use { stream ->
                val header = ByteArray(4)
                stream.read(header) == 4 && isValidSfntSignature(header)
            } ?: false
        }.getOrDefault(false)
    }

    fun isValidSfntSignature(header: ByteArray): Boolean {
        if (header.size < 4) return false
        val b0 = header[0].toInt() and 0xFF
        val b1 = header[1].toInt() and 0xFF
        val b2 = header[2].toInt() and 0xFF
        val b3 = header[3].toInt() and 0xFF

        // TrueType (0x00010000) or Apple 'true' or Type1 'typ1'
        val isTtf = b0 == 0x00 && b1 == 0x01 && b2 == 0x00 && b3 == 0x00
        val tag = String(byteArrayOf(header[0], header[1], header[2], header[3]), Charsets.US_ASCII)
        return isTtf || tag == "OTTO" || tag == "true" || tag == "ttcf" || tag == "typ1"
    }

    private fun resolveDisplayName(context: Context, uri: Uri): String {
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    if (cursor.moveToFirst()) {
                        val idx = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                        if (idx >= 0) {
                            val name = cursor.getString(idx)
                            if (!name.isNullOrBlank()) return name
                        }
                    }
                }
        }
        return uri.lastPathSegment?.substringAfterLast('/') ?: "custom_font.ttf"
    }
}
