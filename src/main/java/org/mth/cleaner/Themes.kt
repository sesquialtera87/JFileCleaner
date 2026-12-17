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

package org.mth.cleaner

import com.formdev.flatlaf.FlatDarkLaf
import com.formdev.flatlaf.FlatLightLaf
import com.formdev.flatlaf.util.SystemInfo
import org.tinylog.Logger
import java.io.File
import java.util.concurrent.TimeUnit

/**
 * The theme chosen by the user, saved in the preferences
 */
enum class ThemeChoice(val id: String) {
    SYSTEM("system"), // NON-NLS
    LIGHT("light"), // NON-NLS
    DARK("dark"), // NON-NLS
    ;

    companion object {
        @JvmStatic
        fun of(id: String?): ThemeChoice = entries.firstOrNull { it.id == id } ?: SYSTEM
    }
}

object Themes {

    var choice: ThemeChoice = ThemeChoice.SYSTEM
        private set

    /**
     * Installs the light or dark look and feel for [choice]; the custom colours come from
     * FlatLaf.properties plus FlatLightLaf.properties or FlatDarkLaf.properties
     */
    @JvmStatic
    fun install(choice: ThemeChoice) {
        this.choice = choice
        val dark = when (choice) {
            ThemeChoice.SYSTEM -> systemIsDark()
            ThemeChoice.LIGHT -> false
            ThemeChoice.DARK -> true
        }
        Logger.debug { "Theme: $choice, dark: $dark" } // NON-NLS
        if (dark) FlatDarkLaf.setup() else FlatLightLaf.setup()
    }

    /**
     * Best effort detection of the dark mode of the operating system: false when it cannot be told
     */
    @Suppress("HardCodedStringLiteral", "SpellCheckingInspection")
    fun systemIsDark(): Boolean = try {
        when {
            SystemInfo.isWindows ->
                run("reg", "query", "HKCU\\Software\\Microsoft\\Windows\\CurrentVersion\\Themes\\Personalize", "/v", "AppsUseLightTheme")
                    ?.let { Regex("""AppsUseLightTheme\s+REG_DWORD\s+0x0\b""").containsMatchIn(it) } ?: false

            SystemInfo.isMacOS ->
                run("defaults", "read", "-g", "AppleInterfaceStyle")?.trim().equals("Dark", ignoreCase = true)

            SystemInfo.isLinux ->
                run("gsettings", "get", "org.gnome.desktop.interface", "color-scheme")?.contains("dark") == true ||
                    run("gsettings", "get", "org.gnome.desktop.interface", "gtk-theme")?.contains("dark", ignoreCase = true) == true

            else -> false
        }
    } catch (e: Exception) {
        Logger.debug { "Cannot detect the system theme: ${e.message}" }
        false
    }

    /**
     * Output of a command, or null if it fails or takes more than two seconds.
     * The output goes to a temp file: a daemon spawned by the command could keep a pipe open forever.
     */
    private fun run(vararg command: String): String? {
        val out = File.createTempFile("jfc-theme", ".txt")
        try {
            val process = ProcessBuilder(*command)
                .redirectErrorStream(true)
                .redirectOutput(out)
                .start()
            if (!process.waitFor(2, TimeUnit.SECONDS)) {
                process.destroyForcibly()
                return null
            }
            return if (process.exitValue() == 0) out.readText() else null
        } finally {
            out.delete()
        }
    }
}
