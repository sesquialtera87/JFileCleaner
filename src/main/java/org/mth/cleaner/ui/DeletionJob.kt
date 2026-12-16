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

import org.mth.cleaner.ApplicationContext
import org.mth.cleaner.ApplicationContext.i18nString
import org.mth.history.DeletionRecord
import org.mth.history.HistoryStore
import org.tinylog.Logger
import java.awt.Desktop
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.time.Instant
import javax.swing.SwingWorker

/**
 * Removes exactly the given [files]: the ones shown in the preview, nothing is matched again here.
 */
class DeletionJob(
    private val directory: File,
    private val files: List<File>,
    private val toTrash: Boolean,
    private val dialog: ProgressPopup,
) :
    SwingWorker<Unit, Void>() {

    private val instant: Instant = Instant.now()
    private val info = mutableListOf<DeletionRecord>()

    override fun doInBackground() {
        Logger.debug { "doInBackground" }

        for (file in files) {
            if (isCancelled) {
                Logger.info { "Task canceled" } // NON-NLS
                break
            }

            // never follow a link that replaced the file after the scan
            if (Files.isSymbolicLink(file.toPath()) || !file.isFile) {
                Logger.warn { "Skipped, no longer a regular file: $file" } // NON-NLS
                continue
            }

            remove(file)
        }

        message(i18nString("job.deletionCompleted").format(info.size))
        Thread.sleep(1400)

        if (info.isNotEmpty()) {
            try {
                HistoryStore.append(info)
            } catch (e: IOException) {
                Logger.error(e, "Cannot save the deletion history") // NON-NLS
            }

            ApplicationContext.fire("job-done", '1', '0')
        }
    }

    private fun message(text: String) = org.mth.execute { dialog.message(text) }

    private fun remove(file: File) {
        try {
            message(i18nString("job.deleting").format(file.relativeTo(directory)))

            val record = DeletionRecord(file.absolutePath, file.extension, Files.size(file.toPath()), toTrash, instant.toEpochMilli())
            val succeeded = if (toTrash) Desktop.getDesktop().moveToTrash(file) else file.delete()

            if (succeeded) {
                Logger.debug { "Removed: $file" } // NON-NLS
                info.add(record)
            } else
                Logger.warn { "Cannot remove: $file" } // NON-NLS
        } catch (e: IOException) {
            Logger.error(e, "Cannot remove: $file") // NON-NLS
        } catch (e: SecurityException) {
            Logger.error(e, "Cannot remove: $file") // NON-NLS
        }
    }
}
