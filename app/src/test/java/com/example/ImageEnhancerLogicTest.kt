package com.example

import com.example.core.model.EnhanceProfile
import com.example.engine.image.ImageAdjustments
import com.example.engine.image.ImageEnhancer
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class ImageEnhancerLogicTest {

  @Test
  fun neutralAdjustments_andClamping_workProperly() {
    assertTrue(ImageAdjustments.NEUTRAL.isNeutral)
    assertFalse(ImageAdjustments(shadowRemoval = 0.2f).isNeutral)
    assertFalse(ImageAdjustments(brightness = -0.1f).isNeutral)

    val clamped = ImageAdjustments(
      shadowRemoval = 2.0f,
      brightness = -3.0f,
      contrast = 4.0f,
      sharpness = -1.0f,
      saturation = 2.5f,
      glareCalm = 1.9f,
    ).clamped()
    assertEquals(1.0f, clamped.shadowRemoval, 0.001f)
    assertEquals(-1.0f, clamped.brightness, 0.001f)
    assertEquals(1.0f, clamped.contrast, 0.001f)
    assertEquals(0.0f, clamped.sharpness, 0.001f)
    assertEquals(1.0f, clamped.saturation, 0.001f)
    assertEquals(1.0f, clamped.glareCalm, 0.001f)
  }

  @Test
  fun autoCleanPreset_isStrongerForDocumentsThanIdCardsAndPhotos() {
    val doc = ImageAdjustments.autoCleanPreset(EnhanceProfile.DOCUMENT)
    val id = ImageAdjustments.autoCleanPreset(EnhanceProfile.ID_CARD)
    val photo = ImageAdjustments.autoCleanPreset(EnhanceProfile.PHOTO)

    assertTrue(doc.shadowRemoval > id.shadowRemoval)
    assertTrue(id.shadowRemoval > photo.shadowRemoval)
    assertTrue(id.glareCalm > doc.glareCalm)
  }

  @Test
  fun contrastLut_expandsSymmetricallyAroundMidGray128() {
    val neutral = ImageEnhancer.buildContrastLut(0f)
    assertEquals(0, neutral[0].toInt() and 0xFF)
    assertEquals(128, neutral[128].toInt() and 0xFF)
    assertEquals(255, neutral[255].toInt() and 0xFF)

    val boosted = ImageEnhancer.buildContrastLut(0.5f)
    assertEquals(128, boosted[128].toInt() and 0xFF)
    assertTrue("Highlights should rise", (boosted[180].toInt() and 0xFF) > 180)
    assertTrue("Shadows should deepen", (boosted[76].toInt() and 0xFF) < 76)
  }

  @Test
  fun shadowPaperLiftLut_preservesDarkInkAndLiftsFaintGrayPaper() {
    val lut = ImageEnhancer.buildShadowPaperLiftLut(0.85f, EnhanceProfile.DOCUMENT)
    // Dark ink stays untouched
    assertEquals(40, lut[40].toInt() and 0xFF)
    assertEquals(95, lut[95].toInt() and 0xFF)
    // Faint residual shadow paper gets lifted brighter
    assertTrue("Mid-light paper should lift", (lut[210].toInt() and 0xFF) > 210)
    assertEquals(255, lut[255].toInt() and 0xFF)
  }

  @Test
  fun glareCalmLut_compressesSpecularHighlightsWithoutDarkeningText() {
    val lut = ImageEnhancer.buildGlareCalmLut(0.8f)
    assertEquals(50, lut[50].toInt() and 0xFF)
    assertEquals(190, lut[190].toInt() and 0xFF)
    assertTrue("Blown specular white should calm gently", (lut[250].toInt() and 0xFF) < 250)
  }

  @Test
  fun dewarpAdjustment_respectsNeutralClampingAndIdCardLock() {
    assertFalse(ImageAdjustments(dewarp = 0.25f).isNeutral)
    assertEquals(1.0f, ImageAdjustments(dewarp = 2.4f).clamped().dewarp, 0.001f)
    assertEquals(0.0f, ImageAdjustments(dewarp = -0.6f).clamped().dewarp, 0.001f)

    assertTrue(ImageAdjustments.autoCleanPreset(EnhanceProfile.DOCUMENT).dewarp > 0.5f)
    assertEquals(0.0f, ImageAdjustments.autoCleanPreset(EnhanceProfile.ID_CARD).dewarp, 0.001f)
    assertEquals(0.0f, ImageAdjustments.autoCleanPreset(EnhanceProfile.PHOTO).dewarp, 0.001f)
  }

  @Test
  fun documentLevelsLut_mapsBlackAndWhitePointsSmoothly() {
    val lut = ImageEnhancer.buildDocumentLevelsLut(blackPoint = 30, whitePoint = 225, gamma = 0.92)
    assertEquals(0, lut[0].toInt() and 0xFF)
    assertEquals(0, lut[30].toInt() and 0xFF)
    assertEquals(255, lut[225].toInt() and 0xFF)
    assertEquals(255, lut[255].toInt() and 0xFF)
    assertTrue("Midtone should lift monotonically", (lut[140].toInt() and 0xFF) > (lut[100].toInt() and 0xFF))
  }

  @Test
  fun softBwLut_isAntiAliasedNotJaggedBinary() {
    val lut = ImageEnhancer.buildSoftBwLut(blackCutoff = 90, whiteCutoff = 190)
    assertEquals(0, lut[70].toInt() and 0xFF)
    assertEquals(255, lut[210].toInt() and 0xFF)
    val mid = lut[140].toInt() and 0xFF
    assertTrue("Transition band must stay smooth anti-aliased (got $mid)", mid in 90..165)
    assertTrue("Curve must be strictly non-decreasing", (lut[150].toInt() and 0xFF) >= mid)
  }

  @Test
  fun inkSaverLut_liftsPaperToPureWhiteAndSoftensSolidBlack() {
    val lut = ImageEnhancer.buildInkSaverLut()
    assertTrue("Solid ink softened to save toner", (lut[0].toInt() and 0xFF) in 25..50)
    assertEquals(255, lut[205].toInt() and 0xFF)
    assertEquals(255, lut[255].toInt() and 0xFF)
  }
}
