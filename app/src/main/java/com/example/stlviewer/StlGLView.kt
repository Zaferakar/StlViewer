package com.example.stlviewer

import android.content.Context
import android.opengl.GLSurfaceView
import android.view.MotionEvent
import android.view.ScaleGestureDetector

class StlGLView(context: Context) : GLSurfaceView(context) {

    val renderer = StlRenderer()
    private var lastX = 0f
    private var lastY = 0f

    private val scaleDetector = ScaleGestureDetector(context,
        object : ScaleGestureDetector.SimpleOnScaleGestureListener() {
            override fun onScale(d: ScaleGestureDetector): Boolean {
                renderer.zoom = (renderer.zoom / d.scaleFactor).coerceIn(1.5f, 15f)
                requestRender()
                return true
            }
        })

    init {
        setEGLContextClientVersion(2)
        preserveEGLContextOnPause = true
        setRenderer(renderer)
        renderMode = RENDERMODE_WHEN_DIRTY
    }

    fun showModel(m: StlModel) {
        queueEvent { renderer.setModel(m); requestRender() }
    }

    override fun onTouchEvent(e: MotionEvent): Boolean {
        scaleDetector.onTouchEvent(e)
        when (e.actionMasked) {
            MotionEvent.ACTION_DOWN -> { lastX = e.x; lastY = e.y }
            MotionEvent.ACTION_POINTER_UP -> {
                val i = if (e.actionIndex == 0) 1 else 0
                lastX = e.getX(i); lastY = e.getY(i)
            }
            MotionEvent.ACTION_MOVE -> if (e.pointerCount == 1 && !scaleDetector.isInProgress) {
                renderer.rotY += (e.x - lastX) * 0.5f
                renderer.rotX += (e.y - lastY) * 0.5f
                lastX = e.x; lastY = e.y
                requestRender()
            }
        }
        return true
    }
}
