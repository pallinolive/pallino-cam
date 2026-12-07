package it.enricogalli.pallinocam

// Filtro "bolla": ruota l'immagine della fotocamera di pochi gradi per raddrizzarla quando il telefono
// è un po' storto, e la ingrandisce quanto basta perché non si vedano gli angoli neri.
// È una copia semplificata di RotationFilterRender della libreria, con l'angolo in decimi di grado
// e lo zoom automatico. Va messo PRIMA del filtro dell'overlay, così la fascia resta dritta.

import android.content.Context
import android.opengl.GLES20
import android.opengl.Matrix
import com.pedro.encoder.R
import com.pedro.encoder.input.gl.render.filters.BaseFilterRender
import com.pedro.encoder.utils.gl.GlUtil
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.abs
import kotlin.math.cos
import kotlin.math.sin

class FiltroBolla : BaseFilterRender() {

    /** Gradi in senso antiorario (positivi) o orario (negativi). */
    @Volatile var angolo = 0f

    private val vertici = floatArrayOf(
        // X, Y, Z, U, V
        -1f, -1f, 0f, 0f, 0f,
        1f, -1f, 0f, 1f, 0f,
        -1f, 1f, 0f, 0f, 1f,
        1f, 1f, 0f, 1f, 1f,
    )
    private var programma = -1
    private var aPosizione = -1
    private var aTexture = -1
    private var uMVP = -1
    private var uST = -1
    private var uSampler = -1

    init {
        squareVertex = ByteBuffer.allocateDirect(vertici.size * FLOAT_SIZE_BYTES)
            .order(ByteOrder.nativeOrder()).asFloatBuffer()
        squareVertex.put(vertici).position(0)
        Matrix.setIdentityM(MVPMatrix, 0)
        Matrix.setIdentityM(STMatrix, 0)
    }

    override fun initGlFilter(context: Context) {
        val vs = GlUtil.getStringFromRaw(context, R.raw.simple_vertex)
        val fs = GlUtil.getStringFromRaw(context, R.raw.simple_fragment)
        programma = GlUtil.createProgram(vs, fs)
        aPosizione = GLES20.glGetAttribLocation(programma, "aPosition")
        aTexture = GLES20.glGetAttribLocation(programma, "aTextureCoord")
        uMVP = GLES20.glGetUniformLocation(programma, "uMVPMatrix")
        uST = GLES20.glGetUniformLocation(programma, "uSTMatrix")
        uSampler = GLES20.glGetUniformLocation(programma, "uSampler")
    }

    override fun drawFilter() {
        aggiornaMatrice()
        GLES20.glClearColor(0f, 0f, 0f, 1f)
        GLES20.glClear(GLES20.GL_DEPTH_BUFFER_BIT or GLES20.GL_COLOR_BUFFER_BIT)
        GLES20.glUseProgram(programma)

        squareVertex.position(SQUARE_VERTEX_DATA_POS_OFFSET)
        GLES20.glVertexAttribPointer(aPosizione, 3, GLES20.GL_FLOAT, false, SQUARE_VERTEX_DATA_STRIDE_BYTES, squareVertex)
        GLES20.glEnableVertexAttribArray(aPosizione)
        squareVertex.position(SQUARE_VERTEX_DATA_UV_OFFSET)
        GLES20.glVertexAttribPointer(aTexture, 2, GLES20.GL_FLOAT, false, SQUARE_VERTEX_DATA_STRIDE_BYTES, squareVertex)
        GLES20.glEnableVertexAttribArray(aTexture)

        GLES20.glUniformMatrix4fv(uMVP, 1, false, MVPMatrix, 0)
        GLES20.glUniformMatrix4fv(uST, 1, false, STMatrix, 0)
        GLES20.glUniform1i(uSampler, 0)
        GLES20.glActiveTexture(GLES20.GL_TEXTURE0)
        GLES20.glBindTexture(GLES20.GL_TEXTURE_2D, previousTexId)
    }

    /**
     * Rotazione senza deformare un'immagine 16:9: si "allarga" a quadrato (×a), si ruota, si torna 16:9 (÷a).
     * Ingrandimento minimo per coprire tutto lo schermo: cos θ + a·sin θ (a = larghezza/altezza).
     */
    private fun aggiornaMatrice() {
        val a = if (height > 0) width.toFloat() / height else 16f / 9f
        val rad = Math.toRadians(angolo.toDouble())
        val ingrandimento = (cos(abs(rad)) + a * sin(abs(rad))).toFloat()
        Matrix.setIdentityM(MVPMatrix, 0)
        Matrix.scaleM(MVPMatrix, 0, 1f / a, 1f, 1f)
        Matrix.rotateM(MVPMatrix, 0, angolo, 0f, 0f, 1f)
        Matrix.scaleM(MVPMatrix, 0, a, 1f, 1f)
        Matrix.scaleM(MVPMatrix, 0, ingrandimento, ingrandimento, 1f)
    }

    override fun disableResources() {
        GlUtil.disableResources(aTexture, aPosizione)
    }

    override fun release() {
        GLES20.glDeleteProgram(programma)
    }
}
