/*
 * Copyright (c) 2026 Mattia Marelli
 *
 * Permission is hereby granted, free of charge, to any person
 * obtaining a copy of this software and associated documentation
 * files (the "Software"), to deal in the Software without
 * restriction, including without limitation the rights to use,
 * copy, modify, merge, publish, distribute, sublicense, and/or sell
 * copies of the Software, and to permit persons to whom the
 * Software is furnished to do so, subject to the following
 * conditions:
 *
 * The above copyright notice and this permission notice shall be
 * included in all copies or substantial portions of the Software.
 *
 * THE SOFTWARE IS PROVIDED "AS IS", WITHOUT WARRANTY OF ANY KIND,
 * EXPRESS OR IMPLIED, INCLUDING BUT NOT LIMITED TO THE WARRANTIES
 * OF MERCHANTABILITY, FITNESS FOR A PARTICULAR PURPOSE AND
 * NONINFRINGEMENT. IN NO EVENT SHALL THE AUTHORS OR COPYRIGHT
 * HOLDERS BE LIABLE FOR ANY CLAIM, DAMAGES OR OTHER LIABILITY,
 * WHETHER IN AN ACTION OF CONTRACT, TORT OR OTHERWISE, ARISING
 * FROM, OUT OF OR IN CONNECTION WITH THE SOFTWARE OR THE USE OR
 * OTHER DEALINGS IN THE SOFTWARE.
 */

package org.mth.history

import org.mth.cleaner.ApplicationContext
import org.tinylog.Logger
import java.io.IOException
import java.nio.charset.StandardCharsets.UTF_8
import java.nio.file.Files
import java.nio.file.Path
import java.nio.file.StandardCopyOption.ATOMIC_MOVE
import java.nio.file.StandardCopyOption.REPLACE_EXISTING
import java.nio.file.StandardOpenOption.APPEND
import java.nio.file.StandardOpenOption.CREATE
import kotlin.io.path.exists

/**
 * Deletion history stored as a tab-separated text file, one line per file:
 *
 * ```
 * timestamp <TAB> trashed (0|1) <TAB> size <TAB> extension <TAB> path
 * ```
 *
 * In the text fields, `%`, tab, LF and CR are percent-encoded.
 */
object HistoryStore {

    private val file: Path = ApplicationContext.APP_FOLDER.resolve("history.tsv")

    @Synchronized
    @Throws(IOException::class)
    fun append(records: Collection<DeletionRecord>) {
        if (records.isEmpty()) return

        Files.newBufferedWriter(file, UTF_8, CREATE, APPEND).use { writer ->
            records.forEach {
                writer.write(encode(it))
                writer.write("\n")
            }
        }
    }

    @Synchronized
    @Throws(IOException::class)
    fun readAll(): List<DeletionRecord> {
        if (!file.exists()) return emptyList()

        return Files.readAllLines(file, UTF_8)
            .filter { it.isNotBlank() }
            .mapNotNull { line ->
                decode(line).also { if (it == null) Logger.warn { "Malformed history line: $line" } } // NON-NLS
            }
    }

    /**
     * Removes the records matching [predicate] and returns how many were removed.
     */
    @Synchronized
    @Throws(IOException::class)
    fun removeIf(predicate: (DeletionRecord) -> Boolean): Int {
        val (removed, kept) = readAll().partition(predicate)
        if (removed.isEmpty()) return 0

        val tmp = Files.createTempFile(file.parent, "history", ".tmp") // NON-NLS
        try {
            Files.write(tmp, kept.map(::encode), UTF_8)
            Files.move(tmp, file, REPLACE_EXISTING, ATOMIC_MOVE)
        } finally {
            Files.deleteIfExists(tmp)
        }
        return removed.size
    }

    private fun encode(r: DeletionRecord): String =
        listOf(r.timestamp, if (r.trashed) 1 else 0, r.size, escape(r.extension), escape(r.path)).joinToString("\t")

    private fun decode(line: String): DeletionRecord? {
        val f = line.split('\t')
        if (f.size != 5) return null

        return DeletionRecord(
            path = unescape(f[4]),
            extension = unescape(f[3]),
            size = f[2].toLongOrNull() ?: return null,
            trashed = f[1] == "1",
            timestamp = f[0].toLongOrNull() ?: return null,
        )
    }

    private fun escape(s: String) = s
        .replace("%", "%25")
        .replace("\t", "%09")
        .replace("\n", "%0A")
        .replace("\r", "%0D")

    private fun unescape(s: String) = s
        .replace("%09", "\t")
        .replace("%0A", "\n")
        .replace("%0D", "\r")
        .replace("%25", "%")
}
