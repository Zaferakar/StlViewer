package com.example.stlviewer

import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.sqrt

/** Merkezlenmiş ve [-1,1] aralığına ölçeklenmiş model. Her 3 float = 1 köşe. */
class StlModel(
    val vertices: FloatArray,
    val normals: FloatArray,
    val triangleCount: Int,
    /** Orijinal birimlerde boyutlar (genelde mm) */
    val sizeX: Float, val sizeY: Float, val sizeZ: Float,
    /** Orijinal birimlerde hacim (genelde mm³) */
    val volume: Double,
    /** Normalize edilmiş modelin alt-sol-arka köşesi (ızgara/eksen için) */
    val minX: Float, val minY: Float, val minZ: Float
)

object StlParser {

    fun parse(bytes: ByteArray): StlModel {
        val raw = if (isBinary(bytes)) parseBinary(bytes) else parseAscii(bytes)
        require(raw.isNotEmpty()) { "Dosyada üçgen bulunamadı" }
        return normalize(raw)
    }

    private fun isBinary(b: ByteArray): Boolean {
        if (b.size < 84) return false
        val n = ByteBuffer.wrap(b, 80, 4).order(ByteOrder.LITTLE_ENDIAN).int.toLong() and 0xFFFFFFFFL
        return 84L + n * 50L == b.size.toLong()
    }

    private fun parseBinary(b: ByteArray): FloatArray {
        val buf = ByteBuffer.wrap(b).order(ByteOrder.LITTLE_ENDIAN)
        val n = buf.getInt(80)
        val out = FloatArray(n * 9)
        var pos = 84
        var o = 0
        repeat(n) {
            pos += 12 // dosyadaki normali atla, kendimiz hesaplayacağız
            for (i in 0 until 9) {
                out[o++] = buf.getFloat(pos)
                pos += 4
            }
            pos += 2 // attribute byte count
        }
        return out
    }

    private class FloatList {
        var a = FloatArray(4096)
        var n = 0
        fun add(f: Float) {
            if (n == a.size) a = a.copyOf(n * 2)
            a[n++] = f
        }
        fun toArray(): FloatArray = a.copyOf(n - n % 9)
    }

    private fun parseAscii(b: ByteArray): FloatArray {
        val ws = Regex("\\s+")
        val list = FloatList()
        String(b, Charsets.US_ASCII).lineSequence().forEach { line ->
            val t = line.trim()
            if (t.startsWith("vertex")) {
                val p = t.split(ws)
                if (p.size >= 4) {
                    list.add(p[1].toFloat()); list.add(p[2].toFloat()); list.add(p[3].toFloat())
                }
            }
        }
        return list.toArray()
    }

    private fun normalize(v: FloatArray): StlModel {
        val min = floatArrayOf(Float.MAX_VALUE, Float.MAX_VALUE, Float.MAX_VALUE)
        val maxV = floatArrayOf(-Float.MAX_VALUE, -Float.MAX_VALUE, -Float.MAX_VALUE)
        for (i in v.indices) {
            val c = i % 3
            if (v[i] < min[c]) min[c] = v[i]
            if (v[i] > maxV[c]) maxV[c] = v[i]
        }
        val cx = (min[0] + maxV[0]) / 2
        val cy = (min[1] + maxV[1]) / 2
        val cz = (min[2] + maxV[2]) / 2
        val extent = max(maxV[0] - min[0], max(maxV[1] - min[1], maxV[2] - min[2]))
        val s = if (extent > 0f) 2f / extent else 1f

        // Hacim (işaretli dörtyüzlü toplamı), orijinal birimlerde
        var vol = 0.0
        for (t in v.indices step 9) {
            val ax = (v[t] - cx).toDouble();     val ay = (v[t + 1] - cy).toDouble(); val az = (v[t + 2] - cz).toDouble()
            val bx = (v[t + 3] - cx).toDouble(); val by = (v[t + 4] - cy).toDouble(); val bz = (v[t + 5] - cz).toDouble()
            val qx = (v[t + 6] - cx).toDouble(); val qy = (v[t + 7] - cy).toDouble(); val qz = (v[t + 8] - cz).toDouble()
            vol += ax * (by * qz - bz * qy) - ay * (bx * qz - bz * qx) + az * (bx * qy - by * qx)
        }
        vol = abs(vol / 6.0)

        for (i in v.indices step 3) {
            v[i] = (v[i] - cx) * s
            v[i + 1] = (v[i + 1] - cy) * s
            v[i + 2] = (v[i + 2] - cz) * s
        }

        val normals = FloatArray(v.size)
        for (t in v.indices step 9) {
            val ux = v[t + 3] - v[t]; val uy = v[t + 4] - v[t + 1]; val uz = v[t + 5] - v[t + 2]
            val wx = v[t + 6] - v[t]; val wy = v[t + 7] - v[t + 1]; val wz = v[t + 8] - v[t + 2]
            var nx = uy * wz - uz * wy
            var ny = uz * wx - ux * wz
            var nz = ux * wy - uy * wx
            val len = sqrt(nx * nx + ny * ny + nz * nz)
            if (len > 0f) { nx /= len; ny /= len; nz /= len }
            for (k in 0 until 3) {
                normals[t + k * 3] = nx
                normals[t + k * 3 + 1] = ny
                normals[t + k * 3 + 2] = nz
            }
        }
        return StlModel(
            v, normals, v.size / 9,
            maxV[0] - min[0], maxV[1] - min[1], maxV[2] - min[2], vol,
            (min[0] - cx) * s, (min[1] - cy) * s, (min[2] - cz) * s
        )
    }
}
