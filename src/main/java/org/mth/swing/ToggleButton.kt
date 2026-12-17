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

package org.mth.swing

import java.awt.AlphaComposite
import java.awt.Color
import java.awt.Dimension
import java.awt.Graphics
import java.awt.Graphics2D
import java.awt.Insets
import java.awt.Rectangle
import java.awt.RenderingHints
import java.awt.event.MouseAdapter
import java.awt.event.MouseEvent
import java.awt.geom.Area
import java.awt.geom.Ellipse2D
import java.awt.geom.RoundRectangle2D
import java.awt.image.BufferedImage
import javax.swing.JComponent
import javax.swing.SwingUtilities
import javax.swing.Timer
import javax.swing.UIManager

/**
 * An animated on/off switch. The track and thumb colours come from the theme keys
 * `Switch.trackColor` and `Switch.thumbColor`, the "on" colour from the foreground.
 */
class ToggleButton : JComponent() {

    private var selected = false

    /** Position of the thumb: 0 is off, 1 is on */
    private var animate = 0f

    private var mousePress = false
    private var mouseHover = false
    private var imageShadow: BufferedImage? = null
    private val shadowSize = Insets(2, 5, 8, 5)
    private val events = mutableListOf<ToggleListener>()

    private val animator = Timer(10) { animationStep() }
    private var animationStart = 0L
    private var startFraction = 0f

    /** Changes the state without animation and without notifying the listeners */
    var isSelected: Boolean
        get() = selected
        set(value) {
            if (selected != value) {
                selected = value
                animate = if (value) 1f else 0f
                repaint()
            }
        }

    init {
        preferredSize = Dimension(60, 35)
        background = Color(255, 255, 255)
        foreground = Color(156, 63, 243)
        addMouseListener(object : MouseAdapter() {
            override fun mouseEntered(e: MouseEvent) {
                mouseHover = true
            }

            override fun mouseExited(e: MouseEvent) {
                mouseHover = false
            }

            override fun mousePressed(e: MouseEvent) {
                if (SwingUtilities.isLeftMouseButton(e)) mousePress = true
            }

            override fun mouseReleased(e: MouseEvent) {
                if (SwingUtilities.isLeftMouseButton(e)) {
                    if (mousePress && mouseHover) setSelected(!selected, true)
                    mousePress = false
                }
            }
        })
    }

    /** Changes the state notifying the listeners, with the animation if [animated] */
    fun setSelected(selected: Boolean, animated: Boolean) {
        if (this.selected == selected) return

        this.selected = selected
        events.forEach { it.onSelected(selected) }
        if (animated) {
            startAnimation()
        } else {
            animate = if (selected) 1f else 0f
            repaint()
        }
    }

    fun addEventToggleSelected(event: ToggleListener) {
        events += event
    }

    /** Fraction of the animation done, from 0 to 1: linear in time, starting from [startFraction] */
    private fun timingFraction(): Float {
        val elapsed = (System.nanoTime() - animationStart) / 1_000_000f
        return minOf(1f, startFraction + elapsed / ANIMATION_MS)
    }

    private fun startAnimation() {
        // reversing a running animation starts from where it is
        startFraction = if (animator.isRunning) 1f - timingFraction() else 0f
        animator.stop()
        animationStart = System.nanoTime()
        animator.start()
    }

    private fun animationStep() {
        val fraction = timingFraction()
        animate = if (selected) fraction else 1f - fraction
        repaint()
        events.forEach { it.onAnimated(animate) }
        if (fraction >= 1f) animator.stop()
    }

    override fun paint(g: Graphics) {
        val g2 = g.create() as Graphics2D
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)

        if (isOpaque) {
            g2.color = background
            g2.fill(Rectangle(0, 0, width, height))
        }

        val trackWidth = (width - (shadowSize.left + shadowSize.right)).toDouble()
        val thumbSize = (height - (shadowSize.top + shadowSize.bottom)).toDouble()
        val h = thumbSize * 0.7
        val x = shadowSize.left.toDouble()
        val y = shadowSize.top + (thumbSize - h) / 2

        g2.translate(0, 3)
        // track, off colour
        g2.color = themeColor("Switch.trackColor", Color(210, 210, 210)) // NON-NLS
        g2.fill(RoundRectangle2D.Double(x, y, trackWidth, h, h, h))

        // track, on colour: up to 50% when selected
        g2.color = foreground
        g2.composite = AlphaComposite.getInstance(AlphaComposite.SRC_OVER, animate * 0.5f)
        g2.fill(RoundRectangle2D.Double(x, y, trackWidth, h, h, h))

        // thumb shadow, down to 50% when selected
        g2.composite = AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1f - animate * 0.5f)
        val location = shadowSize.left + (trackWidth - thumbSize) * animate
        g2.drawImage(imageShadow, location.toInt() - shadowSize.left, 0, null)

        // thumb, off colour fading into the on colour
        g2.color = themeColor("Switch.thumbColor", Color.WHITE) // NON-NLS
        g2.composite = AlphaComposite.getInstance(AlphaComposite.SRC_OVER, 1f - animate)
        val area = Area(Ellipse2D.Double(location, shadowSize.top.toDouble(), thumbSize, thumbSize))
        g2.fill(area)

        g2.color = foreground
        g2.composite = AlphaComposite.getInstance(AlphaComposite.SRC_OVER, animate)
        g2.fill(area)
        g2.dispose()

        super.paint(g)
    }

    override fun setBounds(x: Int, y: Int, width: Int, height: Int) {
        super.setBounds(x, y, width, height)
        imageShadow = BufferedImage(height, height, BufferedImage.TYPE_INT_ARGB).apply {
            val g2 = createGraphics()
            g2.drawImage(createShadow(height), 0, 0, null)
            g2.dispose()
        }
    }

    private fun createShadow(size: Int): BufferedImage {
        val width = size - (shadowSize.left + shadowSize.right)
        val height = size - (shadowSize.top + shadowSize.bottom)
        val img = BufferedImage(width, height, BufferedImage.TYPE_INT_ARGB)
        val g2 = img.createGraphics()
        g2.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON)
        g2.fill(Ellipse2D.Double(0.0, 0.0, width.toDouble(), height.toDouble()))
        g2.dispose()
        return ShadowRenderer(5, 0.5f, Color(50, 50, 50)).createShadow(img)
    }

    private companion object {
        /** Duration of a full switch animation, in milliseconds */
        const val ANIMATION_MS = 350

        fun themeColor(key: String, fallback: Color): Color = UIManager.getColor(key) ?: fallback
    }
}
