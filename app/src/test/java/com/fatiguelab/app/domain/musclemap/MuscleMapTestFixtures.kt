package com.fatiguelab.app.domain.musclemap

import java.io.File

internal object MuscleMapTestFixtures {
    fun assetFile(name: String): File {
        val candidates = listOf(
            File("src/main/assets/$name"),
            File("app/src/main/assets/$name"),
        )
        return candidates.firstOrNull { it.exists() }
            ?: error("Test asset'i bulunamadı: $name (çalışma dizini: ${File(".").absolutePath})")
    }

    fun muscleMapJson(): String = assetFile("muscle_map_paths.json").readText()

    fun muscleMapPaths(): MuscleMapPaths = MuscleMapPathsParser.parse(muscleMapJson())

    fun catalogJson(): String = assetFile("opengym_exercises.json").readText()

    /** Path'in içinde kesin bir nokta bulur (bbox içinde scanline). */
    fun interiorPoint(path: SvgPath): SvgPoint {
        val bounds = path.bounds
        for (yFraction in listOf(0.5f, 0.25f, 0.75f, 0.1f, 0.9f)) {
            val y = bounds.minY + bounds.height * yFraction
            val steps = 80
            for (i in 1 until steps) {
                val x = bounds.minX + bounds.width * i / steps
                if (path.contains(x, y)) return SvgPoint(x, y)
            }
        }
        error("Path içinde nokta bulunamadı: bounds=$bounds")
    }
}
