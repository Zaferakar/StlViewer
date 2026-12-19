package com.example.stlviewer

import android.opengl.GLES20
import android.opengl.GLSurfaceView
import android.opengl.Matrix
import java.nio.ByteBuffer
import java.nio.ByteOrder
import javax.microedition.khronos.egl.EGLConfig
import javax.microedition.khronos.opengles.GL10

class StlRenderer : GLSurfaceView.Renderer {

    @Volatile var rotX = -90f   // STL genelde Z-yukarı
    @Volatile var rotY = 0f
    @Volatile var zoom = 4f
    @Volatile var wireframe = false
    @Volatile var showGrid = true
    @Volatile var color = floatArrayOf(0.35f, 0.65f, 0.95f)

    private var solidProg = 0
    private var lineProg = 0
    private var posBuf = 0
    private var nrmBuf = 0
    private var wireBuf = 0
    private var gridBuf = 0
    private var axesBuf = 0
    private var vertexCount = 0
    private var wireCount = 0
    private var gridCount = 0
    private var current: StlModel? = null

    private val proj = FloatArray(16)
    private val view = FloatArray(16)
    private val model = FloatArray(16)
    private val mv = FloatArray(16)
    private val mvp = FloatArray(16)

    private val solidVs = """
        uniform mat4 uMVP;
        uniform mat4 uMV;
        attribute vec3 aPos;
        attribute vec3 aNormal;
        varying vec3 vN;
        void main() {
            vN = vec3(uMV * vec4(aNormal, 0.0));
            gl_Position = uMVP * vec4(aPos, 1.0);
        }
    """.trimIndent()

    private val solidFs = """
        precision mediump float;
        varying vec3 vN;
        uniform vec3 uColor;
        void main() {
            vec3 n = normalize(vN);
            if (!gl_FrontFacing) n = -n;
            float d = max(dot(n, normalize(vec3(0.3, 0.5, 1.0))), 0.0);
            float l = 0.25 + 0.75 * d;
            gl_FragColor = vec4(uColor * l, 1.0);
        }
    """.trimIndent()

    private val lineVs = """
        uniform mat4 uMVP;
        attribute vec3 aPos;
        void main() { gl_Position = uMVP * vec4(aPos, 1.0); }
    """.trimIndent()

    private val lineFs = """
        precision mediump float;
        uniform vec3 uColor;
        void main() { gl_FragColor = vec4(uColor, 1.0); }
    """.trimIndent()

    override fun onSurfaceCreated(gl: GL10?, config: EGLConfig?) {
        GLES20.glClearColor(0.12f, 0.13f, 0.15f, 1f)
        GLES20.glEnable(GLES20.GL_DEPTH_TEST)
        solidProg = link(compile(GLES20.GL_VERTEX_SHADER, solidVs), compile(GLES20.GL_FRAGMENT_SHADER, solidFs))
        lineProg = link(compile(GLES20.GL_VERTEX_SHADER, lineVs), compile(GLES20.GL_FRAGMENT_SHADER, lineFs))
        // GL bağlamı yenilendiyse eski buffer id'leri geçersizdir
        posBuf = 0; nrmBuf = 0; wireBuf = 0; gridBuf = 0; axesBuf = 0
        vertexCount = 0; wireCount = 0
        current?.let { uploadModel(it) }
    }

    override fun onSurfaceChanged(gl: GL10?, w: Int, h: Int) {
        GLES20.glViewport(0, 0, w, h)
        Matrix.perspectiveM(proj, 0, 45f, w.toFloat() / h, 0.1f, 100f)
    }

    override fun onDrawFrame(gl: GL10?) {
        GLES20.glClear(GLES20.GL_COLOR_BUFFER_BIT or GLES20.GL_DEPTH_BUFFER_BIT)
        val m = current ?: return
        if (vertexCount == 0) return

        Matrix.setIdentityM(view, 0)
        Matrix.translateM(view, 0, 0f, 0f, -zoom)
        Matrix.setIdentityM(model, 0)
        Matrix.rotateM(model, 0, rotX, 1f, 0f, 0f)
        Matrix.rotateM(model, 0, rotY, 0f, 0f, 1f)
        Matrix.multiplyMM(mv, 0, view, 0, model, 0)
        Matrix.multiplyMM(mvp, 0, proj, 0, mv, 0)

        val c = color
        if (wireframe) {
            if (wireBuf == 0) buildWire(m)
            drawLines(wireBuf, 0, wireCount, c[0], c[1], c[2])
        } else {
            drawSolid(c)
        }

        if (showGrid) {
            drawLines(gridBuf, 0, gridCount, 0.32f, 0.35f, 0.40f)
            drawLines(axesBuf, 0, 2, 0.95f, 0.30f, 0.30f)  // X kırmızı
            drawLines(axesBuf, 2, 2, 0.30f, 0.85f, 0.35f)  // Y yeşil
            drawLines(axesBuf, 4, 2, 0.35f, 0.55f, 1.00f)  // Z mavi
        }
    }

    private fun drawSolid(c: FloatArray) {
        GLES20.glUseProgram(solidProg)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(solidProg, "uMVP"), 1, false, mvp, 0)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(solidProg, "uMV"), 1, false, mv, 0)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(solidProg, "uColor"), c[0], c[1], c[2])

        val aPos = GLES20.glGetAttribLocation(solidProg, "aPos")
        val aNrm = GLES20.glGetAttribLocation(solidProg, "aNormal")
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, posBuf)
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 0, 0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, nrmBuf)
        GLES20.glEnableVertexAttribArray(aNrm)
        GLES20.glVertexAttribPointer(aNrm, 3, GLES20.GL_FLOAT, false, 0, 0)
        GLES20.glDrawArrays(GLES20.GL_TRIANGLES, 0, vertexCount)
        GLES20.glDisableVertexAttribArray(aPos)
        GLES20.glDisableVertexAttribArray(aNrm)
    }

    private fun drawLines(buf: Int, first: Int, count: Int, r: Float, g: Float, b: Float) {
        if (buf == 0 || count == 0) return
        GLES20.glUseProgram(lineProg)
        GLES20.glUniformMatrix4fv(GLES20.glGetUniformLocation(lineProg, "uMVP"), 1, false, mvp, 0)
        GLES20.glUniform3f(GLES20.glGetUniformLocation(lineProg, "uColor"), r, g, b)
        val aPos = GLES20.glGetAttribLocation(lineProg, "aPos")
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, buf)
        GLES20.glEnableVertexAttribArray(aPos)
        GLES20.glVertexAttribPointer(aPos, 3, GLES20.GL_FLOAT, false, 0, 0)
        GLES20.glLineWidth(2f)
        GLES20.glDrawArrays(GLES20.GL_LINES, first, count)
        GLES20.glDisableVertexAttribArray(aPos)
    }

    /** GL thread'inde çağrılmalı (GLSurfaceView.queueEvent). */
    fun setModel(m: StlModel) {
        current = m
        uploadModel(m)
        rotX = -90f; rotY = 0f; zoom = 4f
    }

    private fun uploadModel(m: StlModel) {
        val old = intArrayOf(posBuf, nrmBuf, wireBuf, gridBuf, axesBuf).filter { it != 0 }.toIntArray()
        if (old.isNotEmpty()) GLES20.glDeleteBuffers(old.size, old, 0)
        wireBuf = 0; wireCount = 0

        val ids = IntArray(4)
        GLES20.glGenBuffers(4, ids, 0)
        posBuf = ids[0]; nrmBuf = ids[1]; gridBuf = ids[2]; axesBuf = ids[3]
        upload(posBuf, m.vertices)
        upload(nrmBuf, m.normals)
        vertexCount = m.vertices.size / 3

        // Izgara: modelin tabanında (min Z), XY düzleminde
        val half = 1.5f
        val step = 0.25f
        val n = (2 * half / step).toInt() + 1
        val grid = FloatArray(n * 12)
        var o = 0
        for (i in 0 until n) {
            val p = -half + i * step
            grid[o++] = p;     grid[o++] = -half; grid[o++] = m.minZ
            grid[o++] = p;     grid[o++] = half;  grid[o++] = m.minZ
            grid[o++] = -half; grid[o++] = p;     grid[o++] = m.minZ
            grid[o++] = half;  grid[o++] = p;     grid[o++] = m.minZ
        }
        upload(gridBuf, grid)
        gridCount = n * 4

        // Eksenler: modelin alt köşesinden
        val l = 0.6f
        val ox = m.minX; val oy = m.minY; val oz = m.minZ
        upload(axesBuf, floatArrayOf(
            ox, oy, oz, ox + l, oy, oz,
            ox, oy, oz, ox, oy + l, oz,
            ox, oy, oz, ox, oy, oz + l
        ))
    }

    /** Her üçgenin 3 kenarı → 6 köşe (GL_LINES). Yalnızca ilk kullanımda üretilir. */
    private fun buildWire(m: StlModel) {
        val v = m.vertices
        val out = FloatArray(v.size * 2)
        var o = 0
        for (t in v.indices step 9) {
            for (e in 0 until 3) {
                val a = t + e * 3
                val b = t + ((e + 1) % 3) * 3
                out[o++] = v[a]; out[o++] = v[a + 1]; out[o++] = v[a + 2]
                out[o++] = v[b]; out[o++] = v[b + 1]; out[o++] = v[b + 2]
            }
        }
        val id = IntArray(1)
        GLES20.glGenBuffers(1, id, 0)
        wireBuf = id[0]
        upload(wireBuf, out)
        wireCount = out.size / 3
    }

    private fun upload(id: Int, data: FloatArray) {
        val fb = ByteBuffer.allocateDirect(data.size * 4).order(ByteOrder.nativeOrder()).asFloatBuffer()
        fb.put(data).position(0)
        GLES20.glBindBuffer(GLES20.GL_ARRAY_BUFFER, id)
        GLES20.glBufferData(GLES20.GL_ARRAY_BUFFER, data.size * 4, fb, GLES20.GL_STATIC_DRAW)
    }

    private fun compile(type: Int, src: String): Int {
        val s = GLES20.glCreateShader(type)
        GLES20.glShaderSource(s, src)
        GLES20.glCompileShader(s)
        return s
    }

    private fun link(v: Int, f: Int): Int {
        val p = GLES20.glCreateProgram()
        GLES20.glAttachShader(p, v)
        GLES20.glAttachShader(p, f)
        GLES20.glLinkProgram(p)
        return p
    }
}
