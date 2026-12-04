package com.example.nerf_ciws

enum class Part { HEAD, UPPER, LOWER }

data class Box(val left: Float, val top: Float, val right: Float, val bottom: Float) {
    val centerX get() = (left + right) / 2f
    val centerY get() = (top + bottom) / 2f
}

data class Parts(
    val head: Box?,
    val upper: Box?,
    val lower: Box?,
    val width: Int,
    val height: Int
) {
    operator fun get(part: Part): Box? = when (part) {
        Part.HEAD -> head
        Part.UPPER -> upper
        Part.LOWER -> lower
    }
}