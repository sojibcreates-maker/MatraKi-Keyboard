package com.sojib.matraki

import java.io.File

/** v3.13: shipped assets (incl. the generated *.bin) live in src/main/assets, the text dictionary sources in src/dictsrc. */
object TestAssets {
    fun file(name: String): File = File("src/dictsrc", name).takeIf { it.exists() } ?: File("src/main/assets", name)
    val open: (String) -> java.io.InputStream = { file(it).inputStream() }
    /** Memory-maps a file the way the keyboard maps an uncompressed asset. */
    val map: (String) -> java.nio.ByteBuffer = { DictBin.mapFile(file(it)) }
}
