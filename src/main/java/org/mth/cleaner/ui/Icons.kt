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

package org.mth.cleaner.ui

import com.formdev.flatlaf.extras.FlatSVGIcon
import java.awt.Color
import java.awt.Image
import java.awt.RenderingHints
import java.awt.image.BufferedImage
import javax.swing.UIManager

/**
 * The icons of the application: outline icons from Tabler (https://tabler.io/icons, MIT license),
 * kept in `org/mth/cleaner/icons`. Only the icons actually used are there: to add one, copy it from the
 * Tabler package, replace `currentColor` with `#000000` and set `stroke-width` to 1.75.
 * The filled variants are named `<name>-filled`: they are used on buttons with a coloured background.
 *
 * Icons are monochrome and recoloured while painting, so they follow the current theme.
 */
object Icons {

    private const val FOLDER = "org/mth/cleaner/icons/" // NON-NLS

    /** The icon [name], painted with the colour [colorKey] of the look and feel, e.g. `primaryColor` */
    fun get(name: String, size: Int, colorKey: String): FlatSVGIcon =
        get(name, size) { UIManager.getColor(colorKey) ?: Color.GRAY }

    /** The icon [name], painted with [color] */
    fun get(name: String, size: Int, color: Color): FlatSVGIcon = get(name, size) { color }

    /**
     * The Residue logo: the document in `Logo.foreground`, the fragments in `Logo.accent`.
     * Up to 24 pixels a variant with fewer, larger fragments is used.
     */
    fun logo(size: Int): FlatSVGIcon {
        val name = if (size <= 24) "residue-small" else "residue" // NON-NLS
        return FlatSVGIcon("$FOLDER$name.svg", size, size).apply {
            colorFilter = FlatSVGIcon.ColorFilter { c ->
                val key = if (c.red > 200 && c.green < 50) "Logo.accent" else "Logo.foreground" // NON-NLS
                UIManager.getColor(key) ?: c
            }
        }
    }

    /**
     * The application icon, with its own fixed colours, at the sizes used by window managers and taskbars
     */
    fun windowImages(): List<Image> = listOf(16, 20, 24, 32, 40, 48, 64, 128, 256).map { size ->
        val name = if (size <= 24) "app-icon-small" else "app-icon" // NON-NLS
        val icon = FlatSVGIcon("org/mth/cleaner/$name.svg", size, size) // NON-NLS
        BufferedImage(size, size, BufferedImage.TYPE_INT_ARGB).apply {
            val g = createGraphics()
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
            icon.paintIcon(null, g, 0, 0)
            g.dispose()
        }
    }

    private fun get(name: String, size: Int, color: () -> Color) = FlatSVGIcon("$FOLDER$name.svg", size, size).apply { // NON-NLS
        colorFilter = FlatSVGIcon.ColorFilter { color() }
    }
}
