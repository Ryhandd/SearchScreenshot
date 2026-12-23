package com.ryhandd.searchscreenshot.core

/** Chooses the part of a screenshot that the result list shows. */
object Crop {

    /** Height of a strip for every pixel of its width: room for about four lines of text. */
    const val RATIO = 0.31f

    /** The strip with the most matches in it, centred on them. The topmost one wins a tie. */
    fun strip(width: Int, height: Int, marks: List<Box>): Box {
        // A landscape screenshot is narrowed too, otherwise its text would be far too small to read.
        val w = minOf(width, height).coerceAtLeast(1)
        val h = (w * RATIO).toInt().coerceIn(1, height.coerceAtLeast(1))
        val target = densest(marks, h)
        val left = ((target?.centerX ?: (w / 2)) - w / 2).coerceIn(0, maxOf(0, width - w))
        val top = ((target?.centerY ?: (h / 2)) - h / 2).coerceIn(0, maxOf(0, height - h))
        return Box(left, top, left + w, top + h)
    }

    private fun densest(marks: List<Box>, window: Int): Box? {
        val sorted = marks.sortedBy { it.top }
        var best = sorted.firstOrNull() ?: return null
        var most = 1
        for (i in sorted.indices) {
            var group = sorted[i]
            var count = 1
            for (j in i + 1 until sorted.size) {
                if (sorted[j].top > sorted[i].top + window) break
                if (sorted[j].bottom > sorted[i].top + window) continue
                group = group.union(sorted[j])
                count++
            }
            if (count > most) {
                most = count
                best = group
            }
        }
        return best
    }
}
