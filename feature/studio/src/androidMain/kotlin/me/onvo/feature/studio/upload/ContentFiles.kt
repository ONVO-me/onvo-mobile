package me.onvo.feature.studio.upload

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import android.provider.DocumentsContract.Document
import android.provider.OpenableColumns
import java.io.FileNotFoundException
import java.io.IOException
import java.io.InputStream
import me.onvo.upload.PickedFiles
import me.onvo.upload.SourceOpener
import me.onvo.upload.files.FileIntake
import me.onvo.upload.files.GameSource
import me.onvo.upload.files.SourceFile

/** Reads what the system pickers and other apps hand over. */
internal class ContentFiles(
    private val resolver: ContentResolver,
) : SourceOpener {
    override fun open(files: PickedFiles): GameSource {
        val addresses = files.addresses.map(Uri::parse)
        // An app could hand over the address of a file of ONVO itself.
        if (addresses.isEmpty() || addresses.any { it.scheme != ContentResolver.SCHEME_CONTENT }) throw FileNotFoundException()
        return when {
            files.isFolder -> Tree(addresses.first())
            addresses.size == 1 -> GameSource.Single(file(addresses.first()))
            else -> addresses.map(::file).let { GameSource.Several(it.first().path, it) }
        }
    }

    private fun file(address: Uri): SourceFile {
        var name: String? = null
        var size: Long? = null
        query(address, arrayOf(OpenableColumns.DISPLAY_NAME, OpenableColumns.SIZE)) { row ->
            name = row.getString(0)
            size = if (row.isNull(1)) null else row.getLong(1)
        }
        return SourceFile(name?.substringAfterLast('/')?.ifBlank { null } ?: "game", size) { stream(address) }
    }

    private fun stream(address: Uri): InputStream = guarded { resolver.openInputStream(address) } ?: throw FileNotFoundException()

    private fun query(
        address: Uri,
        columns: Array<String>,
        onRow: (android.database.Cursor) -> Unit,
    ) = guarded {
        resolver.query(address, columns, null, null, null)?.use { while (it.moveToNext()) onRow(it) }
    }

    /** Providers answer with all kinds of exceptions. For the check a file that can not be read is just that. */
    private inline fun <T> guarded(work: () -> T): T = try {
        work()
    } catch (error: IOException) {
        throw error
    } catch (error: RuntimeException) {
        throw IOException(error)
    }

    private inner class Tree(
        private val root: Uri,
    ) : GameSource.Folder {
        private val start = guarded { DocumentsContract.getTreeDocumentId(root) }

        override val name: String by lazy {
            var name: String? = null
            query(
                DocumentsContract.buildDocumentUriUsingTree(root, start),
                arrayOf(Document.COLUMN_DISPLAY_NAME),
            ) { name = it.getString(0) }
            name?.ifBlank { null } ?: "game"
        }

        /** One level after the other, so the entry page near the top is found before thousands of files below it. */
        override fun files(path: String): Sequence<SourceFile> = sequence {
            val below = folder(path.trim('/')) ?: return@sequence
            val waiting = ArrayDeque(listOf(path.trim('/') to below))
            while (waiting.isNotEmpty()) {
                val (place, id) = waiting.removeFirst()
                for (child in children(id)) {
                    val inside = if (place.isEmpty()) child.name else "$place/${child.name}"
                    if (child.isFolder) {
                        if (!FileIntake.isHidden(child.name)) waiting += inside to child.id
                    } else {
                        val address = DocumentsContract.buildDocumentUriUsingTree(root, child.id)
                        yield(SourceFile(inside, child.size) { stream(address) })
                    }
                }
            }
        }

        private fun folder(path: String): String? = path.split('/').filter { it.isNotEmpty() }.fold(start as String?) { id, name ->
            id?.let { parent -> children(parent).firstOrNull { it.isFolder && it.name == name }?.id }
        }

        private fun children(id: String): List<Child> = buildList {
            query(DocumentsContract.buildChildDocumentsUriUsingTree(root, id), childColumns) { row ->
                val name = row.getString(1).orEmpty()
                // A name that leads somewhere else is no name.
                if (name.isEmpty() || '/' in name) return@query
                val isFolder = row.getString(2) == Document.MIME_TYPE_DIR
                add(Child(row.getString(0), name, isFolder, if (row.isNull(3)) null else row.getLong(3)))
            }
        }.sortedBy { it.name }
    }

    private class Child(
        val id: String,
        val name: String,
        val isFolder: Boolean,
        val size: Long?,
    )

    private companion object {
        val childColumns =
            arrayOf(Document.COLUMN_DOCUMENT_ID, Document.COLUMN_DISPLAY_NAME, Document.COLUMN_MIME_TYPE, Document.COLUMN_SIZE)
    }
}
