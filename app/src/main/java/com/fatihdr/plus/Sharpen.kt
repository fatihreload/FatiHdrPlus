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
uniform float uAmount, uDenoise, uTemp, uTint, uGamma, uShadow, uHigh, uVib;
uniform float uZoom, uDeband;
uniform vec2 uKeep;
uniform float uBright, uContrast, uSat, uSplit;
varying vec2 vUv;
void main() {
  vec2 uv = (vUv - 0.5) / uZoom + 0.5;
  vec4 c = texture2D(uTex, uv);
  vec3 n = vec3(0.0); vec3 sum = c.rgb; float total = 1.0;
  vec3 mn = c.rgb; vec3 mx = c.rgb;
  for (int i = 0; i < 4; i++) {
    vec2 o = i == 0 ? vec2(1.0, 0.0) : i == 1 ? vec2(-1.0, 0.0) : i == 2 ? vec2(0.0, 1.0) : vec2(0.0, -1.0);
    vec3 p = texture2D(uTex, uv + o * uStep).rgb;
    float w = max(0.0, 1.0 - distance(p, c.rgb) * 6.0);
    mn = min(mn, p); mx = max(mx, p); n += p; sum += p * w; total += w;
  }
  vec3 rgb = mix(c.rgb, sum / total, uDenoise) + (c.rgb * 4.0 - n) * uAmount * (1.0 - clamp(mx - mn, 0.0, 0.8));
  if (uAmount > 0.0) rgb = clamp(rgb, mn - 0.03, mx + 0.03);
  if (uDeband > 0.0) {
    vec3 avg = vec3(0.0); float far = 0.0;
    for (int i = 0; i < 4; i++) {
      vec2 o = i == 0 ? vec2(8.0, 8.0) : i == 1 ? vec2(-8.0, 8.0) : i == 2 ? vec2(8.0, -8.0) : vec2(-8.0, -8.0);
      vec3 p = texture2D(uTex, uv + o * uStep).rgb;
      avg += p * 0.25; far = max(far, distance(p, c.rgb));
    }
    float flatness = 1.0 - smoothstep(0.03, 0.08, far);
    float noise = fract(sin(dot(uv, vec2(12.9898, 78.233))) * 43758.5453) - 0.5;
    rgb = mix(rgb, avg + noise / 255.0, uDeband * flatness);
  }
  rgb += uBright;
  rgb = (rgb - 0.5) * ((1.0 + uContrast) / (1.0001 - uContrast)) + 0.5;
  rgb = mix(vec3(dot(rgb, vec3(0.2126, 0.7152, 0.0722))), rgb, 1.0 + uSat);
  rgb *= vec3(1.0 + 0.2 * uTemp, 1.0, 1.0 - 0.2 * uTemp);
  rgb *= vec3(1.0 + 0.1 * uTint, 1.0 - 0.15 * uTint, 1.0 + 0.1 * uTint);
  float l = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
  rgb += 0.25 * uShadow * (1.0 - smoothstep(0.0, 0.5, l)) + 0.25 * uHigh * smoothstep(0.5, 1.0, l);
  rgb = pow(clamp(rgb, 0.0, 1.0), vec3(exp2(-uGamma)));
  float sat = max(rgb.r, max(rgb.g, rgb.b)) - min(rgb.r, min(rgb.g, rgb.b));
  l = dot(rgb, vec3(0.2126, 0.7152, 0.0722));
  rgb = mix(vec3(l), rgb, 1.0 + uVib * (1.0 - sat));
  gl_FragColor = vec4(clamp(rgb, 0.0, 1.0), c.a);
  if (vUv.x < uSplit) gl_FragColor = c;
  if (uSplit > 0.0 && abs(vUv.x - uSplit) < uStep.x * 2.0) gl_FragColor = vec4(1.0);
  if (abs(vUv.x - 0.5) > uKeep.x * 0.5 || abs(vUv.y - 0.5) > uKeep.y * 0.5) gl_FragColor = vec4(0.0, 0.0, 0.0, 1.0);
}
"""

class Enhance(private val get: () -> Settings) : GlEffect {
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
          val s = get()
          for ((name, value) in listOf("uAmount" to s.sharpen, "uDenoise" to s.denoise, "uTemp" to s.temp,
              "uTint" to s.tint, "uGamma" to s.gamma, "uShadow" to s.shadow, "uHigh" to s.highlight, "uVib" to s.vibrance,
              "uBright" to s.brightness, "uContrast" to s.contrast, "uSat" to s.saturation / 100f, "uSplit" to s.split, "uZoom" to s.zoom, "uDeband" to s.deband))
            program.setFloatUniform(name, value)
          val ratio = step[1] / step[0] / (9f / 16f)
          program.setFloatsUniform("uKeep",
            if (s.mask) floatArrayOf(minOf(1f, 1f / ratio), minOf(1f, ratio)) else floatArrayOf(1f, 1f))
          if (s.mask && s.split > 0f)
            program.setFloatUniform("uSplit", 0.5f + (s.split - 0.5f) * minOf(1f, 1f / ratio))
          program.bindAttributesAndUniforms()
          GLES20.glDrawArrays(GLES20.GL_TRIANGLE_STRIP, 0, 4)
        } catch (e: GlUtil.GlException) { throw VideoFrameProcessingException(e, presentationTimeUs) }
      }
      override fun release() { super.release(); program.delete() }
    }
}
