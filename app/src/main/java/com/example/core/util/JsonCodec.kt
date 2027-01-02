package com.example.core.util

import com.example.core.model.AnnotationTool
import com.example.core.model.DocumentQuad
import com.example.core.model.NormPoint
import com.example.core.model.VectorAnnotation
import com.example.engine.image.ImageAdjustments
import org.json.JSONArray
import org.json.JSONObject

/** Dependency-free JSON persistence using Android platform org.json (no Moshi/OkHttp/Reflection). */
object JsonCodec {

  fun encodeQuad(quad: DocumentQuad): String {
    val arr = JSONArray()
    quad.asList().forEach { pt ->
      arr.put(JSONObject().put("x", pt.x.toDouble()).put("y", pt.y.toDouble()))
    }
    return arr.toString()
  }

  fun decodeQuad(json: String?): DocumentQuad? {
    if (json.isNullOrBlank()) return null
    return runCatching {
      val arr = JSONArray(json)
      if (arr.length() != 4) return null
      val pts = (0 until 4).map { i ->
        val obj = arr.getJSONObject(i)
        NormPoint(obj.getDouble("x").toFloat(), obj.getDouble("y").toFloat())
      }
      DocumentQuad.fromList(pts)
    }.getOrNull()
  }

  fun encodeAnnotations(items: List<VectorAnnotation>): String {
    val arr = JSONArray()
    items.forEach { ann ->
      val ptsArr = JSONArray()
      ann.points.forEach { pt ->
        ptsArr.put(JSONObject().put("x", pt.x.toDouble()).put("y", pt.y.toDouble()))
      }
      val obj = JSONObject()
        .put("id", ann.id)
        .put("tool", ann.tool.name)
        .put("color", ann.colorHex)
        .put("width", ann.strokeWidthNorm.toDouble())
        .put("alpha", ann.alpha.toDouble())
        .put("points", ptsArr)
        .put("rl", ann.rectLeft.toDouble())
        .put("rt", ann.rectTop.toDouble())
        .put("rr", ann.rectRight.toDouble())
        .put("rb", ann.rectBottom.toDouble())
      if (ann.text != null) obj.put("text", ann.text)
      if (ann.stampLabel != null) obj.put("stamp", ann.stampLabel)
      arr.put(obj)
    }
    return arr.toString()
  }

  fun decodeAnnotations(json: String?): List<VectorAnnotation> {
    if (json.isNullOrBlank()) return emptyList()
    return runCatching {
      val arr = JSONArray(json)
      buildList {
        for (i in 0 until arr.length()) {
          val obj = arr.getJSONObject(i)
          val toolName = obj.optString("tool", AnnotationTool.PEN.name)
          val tool = runCatching { AnnotationTool.valueOf(toolName) }.getOrDefault(AnnotationTool.PEN)
          val ptsArr = obj.optJSONArray("points")
          val pts = if (ptsArr != null) {
            (0 until ptsArr.length()).map { j ->
              val p = ptsArr.getJSONObject(j)
              NormPoint(p.getDouble("x").toFloat(), p.getDouble("y").toFloat())
            }
          } else emptyList()
          add(
            VectorAnnotation(
              id = obj.getString("id"),
              tool = tool,
              colorHex = obj.getLong("color"),
              strokeWidthNorm = obj.optDouble("width", 0.006).toFloat(),
              alpha = obj.optDouble("alpha", 1.0).toFloat(),
              points = pts,
              text = if (obj.has("text")) obj.getString("text") else null,
              stampLabel = if (obj.has("stamp")) obj.getString("stamp") else null,
              rectLeft = obj.optDouble("rl", 0.0).toFloat(),
              rectTop = obj.optDouble("rt", 0.0).toFloat(),
              rectRight = obj.optDouble("rr", 0.0).toFloat(),
              rectBottom = obj.optDouble("rb", 0.0).toFloat(),
            )
          )
        }
      }
    }.getOrDefault(emptyList())
  }
  fun encodeAdjustments(adj: ImageAdjustments): String {
    val c = adj.clamped()
    return JSONObject()
      .put("shadow", c.shadowRemoval.toDouble())
      .put("brightness", c.brightness.toDouble())
      .put("contrast", c.contrast.toDouble())
      .put("sharpness", c.sharpness.toDouble())
      .put("saturation", c.saturation.toDouble())
      .put("glare", c.glareCalm.toDouble())
      .put("dewarp", c.dewarp.toDouble())
      .toString()
  }

  fun decodeAdjustments(json: String?): ImageAdjustments {
    if (json.isNullOrBlank()) return ImageAdjustments.NEUTRAL
    return runCatching {
      val obj = JSONObject(json)
      ImageAdjustments(
        shadowRemoval = obj.optDouble("shadow", 0.0).toFloat(),
        brightness = obj.optDouble("brightness", 0.0).toFloat(),
        contrast = obj.optDouble("contrast", 0.0).toFloat(),
        sharpness = obj.optDouble("sharpness", 0.0).toFloat(),
        saturation = obj.optDouble("saturation", 0.0).toFloat(),
        glareCalm = obj.optDouble("glare", 0.0).toFloat(),
        dewarp = obj.optDouble("dewarp", 0.0).toFloat(),
      ).clamped()
    }.getOrDefault(ImageAdjustments.NEUTRAL)
  }
}
