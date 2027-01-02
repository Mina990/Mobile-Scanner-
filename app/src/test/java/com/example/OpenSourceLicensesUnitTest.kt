package com.example

import com.example.core.util.LicenseCategory
import com.example.core.util.OpenSourceLicenses
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class OpenSourceLicensesUnitTest {

  @Test
  fun allDeclaredComponents_areFreePermissiveOfflineAndAttributed() {
    assertTrue("Registry must not be empty", OpenSourceLicenses.entries.isNotEmpty())
    assertTrue("All entries must be free, non-copyleft, and offline", OpenSourceLicenses.allFreeAndPermissive)

    val ids = OpenSourceLicenses.entries.map { it.id }.toSet()
    assertEquals("Component IDs must be unique", OpenSourceLicenses.entries.size, ids.size)

    OpenSourceLicenses.entries.forEach { item ->
      assertTrue("${item.id} must allow commercial use", item.freeForCommercialUse)
      assertFalse("${item.id} must not be copyleft/GPL/AGPL", item.hasCopyleft)
      assertFalse("${item.id} must not require network", item.requiresNetwork)
      assertTrue("${item.id} must declare version", item.version.isNotBlank())
      assertTrue("${item.id} must declare artifact", item.artifact.isNotBlank())
      assertTrue("${item.id} must declare licenseName", item.licenseName.isNotBlank())
      assertTrue("${item.id} must declare copyrightHolder", item.copyrightHolder.isNotBlank())
      assertTrue("${item.id} must declare sourceUrl", item.sourceUrl.startsWith("https://"))
    }
  }

  @Test
  fun registry_coversCoreEnginesTransitivesAndBundledFonts() {
    val ids = OpenSourceLicenses.entries.map { it.id }.toSet()
    // Direct core engines
    assertTrue("opencv" in ids)
    assertTrue("pdfbox_android" in ids)
    assertTrue("zxing_core" in ids)
    assertTrue("tesseract4android" in ids)
    assertTrue("tessdata_fast" in ids)
    assertTrue("font_ibm_plex_sans_arabic" in ids)
    // Key transitive dependencies in releaseRuntimeClasspath
    assertTrue("bouncycastle" in ids)
    assertTrue("okio" in ids)
    assertTrue("androidx_external_protobuf" in ids)
    // Bundled fonts in res/font
    assertTrue("font_inter" in ids)
    assertTrue("font_space_grotesk" in ids)
    assertTrue("font_jetbrains_mono" in ids)
    assertEquals(3, OpenSourceLicenses.entries.count { it.category == LicenseCategory.FONT })
  }

  @Test
  fun noticesText_exportsCompleteAttributionsAndLicenseTexts() {
    val text = OpenSourceLicenses.toPlainTextNotices()
    assertTrue(text.contains("100% Free & Unrestricted"))
    assertTrue(text.contains("Zero Paid Features"))
    assertTrue(text.contains("OpenCV Android SDK (4.13.0)"))
    assertTrue(text.contains("PdfBox-Android (2.0.27.0)"))
    assertTrue(text.contains("Bouncy Castle Crypto APIs (1.72)"))
    assertTrue(text.contains("ZXing Core (3.5.4)"))
    assertTrue(text.contains("Tesseract4Android (4.9.0)"))
    assertTrue(text.contains("tessdata_fast"))
    assertTrue(text.contains("IBM Plex Sans Arabic"))
    assertTrue(text.contains("Inter Font Family"))
    assertTrue(text.contains("Space Grotesk Font Family"))
    assertTrue(text.contains("JetBrains Mono Font Family"))
    assertTrue(text.contains("Apache License, Version 2.0"))
    assertTrue(text.contains("Bouncy Castle License"))
    assertTrue(text.contains("BSD 3-Clause License"))
    assertTrue(text.contains("SIL Open Font License, Version 1.1"))
    assertFalse(text.contains("License  : GPL"))
    assertFalse(text.contains("License  : AGPL"))
  }
}
