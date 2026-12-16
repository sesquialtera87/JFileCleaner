/*
 * Copyright (c) 2025 Mattia Marelli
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

package org.mth.cleaner.ui

import org.mth.history.DeletionRecord
import org.mth.history.HistoryStore
import org.tinylog.Logger
import java.awt.Desktop
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.time.Instant
import java.util.concurrent.atomic.AtomicBoolean
import javax.swing.SwingWorker

/**
 * Removes exactly the given [files]: the ones shown in the preview, nothing is matched again here.
 *
 * [onProgress] and [onFinished] are called on the event dispatch thread. [stop] ends the job after the current
 * file: the files already removed are saved in the history anyway.
 */
class DeletionJob(
    private val files: List<File>,
    private val toTrash: Boolean,
    private val onProgress: (done: Int, total: Int, current: File) -> Unit,
    private val onFinished: (Result) -> Unit,
) : SwingWorker<DeletionJob.Result, DeletionJob.Progress>() {

    class Progress(val done: Int, val current: File)

    data class Result(val removed: Int, val failed: Int, val stopped: Boolean, val toTrash: Boolean)

    private val stopRequested = AtomicBoolean(false)

    fun stop() = stopRequested.set(true)

    override fun doInBackground(): Result {
        val instant = Instant.now()
        val records = mutableListOf<DeletionRecord>()
        var failed = 0

        for ((index, file) in files.withIndex()) {
            if (stopRequested.get()) {
                Logger.info { "Job stopped" } // NON-NLS
                break
            }

            publish(Progress(index + 1, file))

            // never follow a link that replaced the file after the scan
            if (Files.isSymbolicLink(file.toPath()) || !file.isFile) {
                Logger.warn { "Skipped, no longer a regular file: $file" } // NON-NLS
                failed++
                continue
            }

            val record = remove(file, instant)
            if (record != null) records += record else failed++
        }

        try {
            HistoryStore.append(records)
        } catch (e: IOException) {
            Logger.error(e, "Cannot save the deletion history") // NON-NLS
        }

        return Result(records.size, failed, stopRequested.get(), toTrash)
    }

    override fun process(chunks: List<Progress>) {
        val last = chunks.last()
        onProgress(last.done, files.size, last.current)
    }

    override fun done() {
        val result = try {
            get()
        } catch (e: Exception) {
            Logger.error(e, "Deletion job failed") // NON-NLS
            Result(0, files.size, false, toTrash)
        }
        onFinished(result)
    }

    private fun remove(file: File, instant: Instant): DeletionRecord? {
        return try {
            val record = DeletionRecord(file.absolutePath, file.extension, Files.size(file.toPath()), toTrash, instant.toEpochMilli())
            val succeeded = if (toTrash) Desktop.getDesktop().moveToTrash(file) else file.delete()

            if (succeeded) {
                Logger.debug { "Removed: $file" } // NON-NLS
                record
            } else {
                Logger.warn { "Cannot remove: $file" } // NON-NLS
                null
            }
        } catch (e: IOException) {
            Logger.error(e, "Cannot remove: $file") // NON-NLS
            null
        } catch (e: SecurityException) {
            Logger.error(e, "Cannot remove: $file") // NON-NLS
            null
        }
    }
}
