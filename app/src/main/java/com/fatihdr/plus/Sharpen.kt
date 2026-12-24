@file:androidx.annotation.OptIn(androidx.media3.common.util.UnstableApi::class)
package com.fatihdr.plus

import android.content.Context
import android.opengl.GLES20
import androidx.media3.common.VideoFrameProcessingException
import androidx.media3.common.util.GlProgram
import androidx.media3.common.util.GlUtil
import androidx.media3.common.util.Size
import androidx.media3.effect.*

private const val VERTEX = """
attribute vec4 aFramePosition;
varying vec2 vUv;
void main() { gl_Position = aFramePosition; vUv = aFramePosition.xy * 0.5 + 0.5; }
"""
private const val FRAGMENT = """
precision mediump float;
uniform sampler2D uTex;
uniform vec2 uStep;
uniform float uAmount;
varying vec2 vUv;
void main() {
  vec4 c = texture2D(uTex, vUv);
  vec3 n = texture2D(uTex, vUv + vec2(uStep.x, 0.0)).rgb + texture2D(uTex, vUv - vec2(uStep.x, 0.0)).rgb
         + texture2D(uTex, vUv + vec2(0.0, uStep.y)).rgb + texture2D(uTex, vUv - vec2(0.0, uStep.y)).rgb;
  gl_FragColor = vec4(clamp(c.rgb + (c.rgb * 4.0 - n) * uAmount, 0.0, 1.0), c.a);
}
"""

class Sharpen(private val amount: Float) : GlEffect {
  override fun toGlShaderProgram(context: Context, useHdr: Boolean): GlShaderProgram =
    object : BaseGlShaderProgram(useHdr, 1) {
      private val program = GlProgram(VERTEX, FRAGMENT).apply {
        setBufferAttribute("aFramePosition", GlUtil.getNormalizedCoordinateBounds(), GlUtil.HOMOGENEOUS_COORDINATE_VECTOR_SIZE)
      }
      private var step = floatArrayOf(0f, 0f)
      override fun configure(inputWidth: Int, inputHeight: Int): Size {
        step = floatArrayOf(1f / inputWidth, 1f / inputHeight)
        return Size(inputWidth, inputHeight)
      }
      override fun drawFrame(inputTexId: Int, presentationTimeUs: Long) {
        try {
          program.use()
          program.setSamplerTexIdUniform("uTex", inputTexId, 0)
          program.setFloatsUniform("uStep", step)
          program.setFloatUniform("uAmount", amount)
          program.bindAttributesAndUniforms()
          GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        } catch (e: GlUtil.GlException) { throw VideoFrameProcessingException(e, presentationTimeUs) }
      }
      override fun release() { super.release(); program.delete() }
    }
}
