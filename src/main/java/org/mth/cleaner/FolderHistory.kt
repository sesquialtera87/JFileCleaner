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

package org.mth.cleaner

import java.nio.file.Path

/**
 * Folders opened recently, most recent first
 */
class FolderHistory {

    class Entry(val path: Path, var timestamp: Long)

    private val items = mutableListOf<Entry>()

    /** The folders, most recent first */
    val entries: List<Entry> get() = items

    /** Records that [path] was opened now, or at [timestamp] */
    fun add(path: Path, timestamp: Long = System.currentTimeMillis()) {
        val entry = items.firstOrNull { it.path == path }
        if (entry == null) items += Entry(path, timestamp) else entry.timestamp = timestamp
        items.sortByDescending { it.timestamp }
    }
}
