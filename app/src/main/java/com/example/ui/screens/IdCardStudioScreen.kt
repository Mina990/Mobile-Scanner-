package com.example.ui.screens

import android.graphics.Bitmap
import android.graphics.BitmapFactory
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.outlined.PhotoLibrary
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.AddAPhoto
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.Crop
import androidx.compose.material.icons.rounded.DeleteOutline
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.PictureAsPdf
import androidx.compose.material.icons.rounded.Print
import androidx.compose.material.icons.rounded.Refresh
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.SegmentedButton
import androidx.compose.material3.SegmentedButtonDefaults
import androidx.compose.material3.SingleChoiceSegmentedButtonRow
import androidx.compose.material3.Slider
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.example.R
import com.example.core.data.IdCardSessionEntity
import com.example.core.model.CardProfileType
import com.example.core.model.EnhanceProfile
import com.example.core.model.FilterType
import com.example.core.model.IdCardArrangement
import com.example.core.model.IdCardLayout
import com.example.core.model.IdCardMode
import com.example.core.model.IdCardSlotItem
import com.example.core.model.IdCardSpec
import com.example.core.model.IdVerticalAlign
import com.example.core.model.PdfPageSize
import com.example.engine.image.ImageEnhancer
import com.example.engine.scan.DocumentEdgeDetector
import com.example.ui.components.NoticeBanner
import com.example.ui.components.OfflineStatusPill
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.roundToInt

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun IdCardStudioScreen(
  session: IdCardSessionEntity?,
  cards: List<IdCardSlotItem>,
  cardMode: IdCardMode = IdCardMode.DIFFERENT,
  repeatCount: Int = 1,
  paperSize: PdfPageSize = PdfPageSize.A4,
  isLandscape: Boolean = false,
  arrangement: IdCardArrangement = IdCardArrangement.STACKED,
  verticalAlign: IdVerticalAlign = IdVerticalAlign.CENTER,
  selectedFilter: FilterType = FilterType.ORIGINAL,
  paperColor: Float = 1.0f,
  onCardModeChange: (IdCardMode) -> Unit = {},
  onRepeatCountChange: (Int) -> Unit = {},
  onPaperSizeChange: (PdfPageSize) -> Unit = {},
  onOrientationChange: (Boolean) -> Unit = {},
  onArrangementChange: (IdCardArrangement) -> Unit = {},
  onVerticalAlignChange: (IdVerticalAlign) -> Unit = {},
  onFilterChange: (FilterType) -> Unit = {},
  onPaperColorChange: (Float) -> Unit = {},
  onAddCard: () -> Unit = {},
  onRemoveCard: (String) -> Unit = {},
  onToggleIncludeBack: (String) -> Unit = {},
  onCaptureSlot: (String, Boolean) -> Unit = { _, _ -> },
  onImportSlot: (String, Boolean) -> Unit = { _, _ -> },
  onAdjustSlot: (String, Boolean) -> Unit = { _, _ -> },
  onLockedTap: (String) -> Unit = {},
  onUpdateSettings: (CardProfileType, IdCardLayout, Double, Double, Double) -> Unit,
  onNewSession: () -> Unit,
  onSavePdf: () -> Unit,
  onSharePdf: () -> Unit,
  onPrintPdf: () -> Unit,
  hasUnsavedProgress: Boolean = false,
  onBack: () -> Unit = {},
  onSaveAndExit: () -> Unit = {},
  onDiscardAndExit: () -> Unit = {},
  modifier: Modifier = Modifier,
) {
  val profileType = remember(session?.profileType) {
    runCatching { CardProfileType.valueOf(session?.profileType ?: "ID1") }
      .getOrDefault(CardProfileType.ID1)
  }
  val layoutCompat = remember(arrangement) {
    if (arrangement == IdCardArrangement.TWO_PAGES) IdCardLayout.TWO_PAGES else IdCardLayout.ONE_PAGE
  }
  val cardW = session?.customWidthMm ?: IdCardSpec.ID1_WIDTH_MM
  val cardH = session?.customHeightMm ?: IdCardSpec.ID1_HEIGHT_MM
  val cornerR = session?.customCornerRadiusMm ?: IdCardSpec.ID1_CORNER_RADIUS_MM
  val cornerRatio = (cornerR / cardW.coerceAtLeast(1.0)).toFloat()

  val effectiveCards = remember(cards, cardMode, repeatCount) {
    IdCardSpec.expandEffectiveCards(cards, cardMode, repeatCount)
  }

  val availability = remember(effectiveCards, paperSize, cardW, cardH, cornerR) {
    IdCardSpec.computeDynamicAvailability(
      cards = effectiveCards,
      selectedPaperSize = paperSize,
      cardW = cardW,
      cardH = cardH,
      cornerR = cornerR,
    )
  }

  val plan = remember(effectiveCards, paperSize, isLandscape, arrangement, verticalAlign, cardW, cardH, cornerR) {
    IdCardSpec.computeMultiCardPlan(
      cards = effectiveCards,
      pageSize = paperSize,
      isLandscape = isLandscape,
      arrangement = arrangement,
      verticalAlign = verticalAlign,
      cardW = cardW,
      cardH = cardH,
      cornerR = cornerR,
    )
  }

  val displayedCards = remember(cards, cardMode) {
    if (cardMode == IdCardMode.REPEAT) cards.take(1) else cards
  }

  val allImagePaths = remember(effectiveCards) {
    effectiveCards.flatMap { listOfNotNull(it.frontRectifiedPath, it.backRectifiedPath) }.distinct()
  }
  val hasAnyCaptured = allImagePaths.isNotEmpty()

  var showCustomDialog by remember { mutableStateOf(false) }
  var showExitDialog by remember { mutableStateOf(false) }
  var inlineLockNotice by remember { mutableStateOf<String?>(null) }

  fun reportLocked(reason: String) {
    inlineLockNotice = reason
    onLockedTap(reason)
  }

  fun requestExit() {
    if (hasUnsavedProgress) showExitDialog = true else onBack()
  }

  BackHandler { requestExit() }

  // Cached raw & filtered bitmaps for every captured slot image
  val rawBitmaps = remember { mutableStateMapOf<String, Bitmap>() }
  val displayBitmaps = remember { mutableStateMapOf<String, Bitmap>() }
  var filterWarning by remember { mutableStateOf<String?>(null) }
  val filterThumbs = remember { mutableStateMapOf<FilterType, Bitmap>() }
  var thumbAnchorPath by remember { mutableStateOf<String?>(null) }

  LaunchedEffect(allImagePaths) {
    val active = allImagePaths.toSet()
    val stale = rawBitmaps.keys.filter { it !in active }
    stale.forEach {
      rawBitmaps.remove(it)
      displayBitmaps.remove(it)
    }
    for (path in allImagePaths) {
      if (!rawBitmaps.containsKey(path)) {
        val bmp = loadPreviewBitmap(path)
        if (bmp != null) rawBitmaps[path] = bmp
      }
    }
  }

  // Apply selected filter & paper color live to ALL card faces preserving rounded corners
  LaunchedEffect(allImagePaths, rawBitmaps.size, selectedFilter, paperColor, cornerRatio) {
    val snapshot = allImagePaths.mapNotNull { path -> rawBitmaps[path]?.let { path to it } }
    if (snapshot.isEmpty()) {
      filterWarning = null
      return@LaunchedEffect
    }
    val (updated, warn) = withContext(Dispatchers.Default) {
      var warningMsg: String? = null
      val out = HashMap<String, Bitmap>(snapshot.size)
      for ((path, src) in snapshot) {
        if (selectedFilter == FilterType.ORIGINAL) {
          out[path] = src
        } else {
          val res = ImageEnhancer.applyFilter(src, selectedFilter, EnhanceProfile.ID_CARD, paperColor)
          if (warningMsg == null) warningMsg = res.quality.warningMessage
          val masked = DocumentEdgeDetector.applyRoundedCornerMask(res.bitmap, cornerRatio)
          if (masked !== res.bitmap) res.bitmap.recycle()
          out[path] = masked
        }
      }
      out to warningMsg
    }
    displayBitmaps.clear()
    displayBitmaps.putAll(updated)
    filterWarning = warn
  }

  // Generate mini filter preview thumbnails from the first captured card face
  LaunchedEffect(allImagePaths.firstOrNull(), rawBitmaps.size) {
    val anchorPath = allImagePaths.firstOrNull() ?: return@LaunchedEffect
    if (anchorPath == thumbAnchorPath && filterThumbs.size == FilterType.entries.size) return@LaunchedEffect
    val anchor = rawBitmaps[anchorPath] ?: return@LaunchedEffect
    thumbAnchorPath = anchorPath
    filterThumbs.clear()
    withContext(Dispatchers.Default) {
      val tw = 180
      val th = (tw.toFloat() * anchor.height / anchor.width.coerceAtLeast(1)).toInt().coerceIn(90, 150)
      val small = Bitmap.createScaledBitmap(anchor, tw, th, true)
      for (f in FilterType.entries) {
        filterThumbs[f] = ImageEnhancer.applyFilter(small, f, EnhanceProfile.ID_CARD, 1.0f).bitmap
      }
      if (small !== anchor) small.recycle()
    }
  }

  // Clear stale lock notice whenever user changes paper/orientation/cards to a valid setup
  LaunchedEffect(paperSize, isLandscape, arrangement, cards.size) {
    if (plan.fits) inlineLockNotice = null
  }

  LazyColumn(
    modifier = modifier.fillMaxSize(),
    contentPadding = PaddingValues(start = 16.dp, end = 16.dp, top = 12.dp, bottom = 32.dp),
    verticalArrangement = Arrangement.spacedBy(14.dp),
  ) {
    // Header
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        IconButton(
          onClick = { requestExit() },
          modifier = Modifier.testTag("id_back_button"),
        ) {
          Icon(Icons.AutoMirrored.Rounded.ArrowBack, contentDescription = "Back")
        }
        Column(modifier = Modifier.weight(1f)) {
          Text("ID Card Studio", style = MaterialTheme.typography.headlineMedium)
          val orientLabel = if (isLandscape) "Landscape" else "Portrait"
          Text(
            text = if (profileType == CardProfileType.ID1) {
              "ID-1 (85.6×54 mm) • ${paperSize.shortLabel} $orientLabel"
            } else {
              String.format(Locale.US, "Custom %.1f×%.1f mm • %s %s", cardW, cardH, paperSize.shortLabel, orientLabel)
            },
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
        OfflineStatusPill()
      }
    }

    // Card profile & reset bar
    item {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(8.dp),
        verticalAlignment = Alignment.CenterVertically,
      ) {
        SingleChoiceSegmentedButtonRow(modifier = Modifier.weight(1f)) {
          SegmentedButton(
            selected = profileType == CardProfileType.ID1,
            onClick = {
              onUpdateSettings(
                CardProfileType.ID1,
                layoutCompat,
                IdCardSpec.ID1_WIDTH_MM,
                IdCardSpec.ID1_HEIGHT_MM,
                IdCardSpec.ID1_CORNER_RADIUS_MM,
              )
            },
            shape = SegmentedButtonDefaults.itemShape(0, 2),
            modifier = Modifier.testTag("id_profile_id1"),
          ) { Text("ID-1 Standard", maxLines = 1) }
          SegmentedButton(
            selected = profileType == CardProfileType.CUSTOM,
            onClick = { showCustomDialog = true },
            shape = SegmentedButtonDefaults.itemShape(1, 2),
            modifier = Modifier.testTag("id_profile_custom"),
          ) { Text("Custom mm", maxLines = 1) }
        }
        if (profileType == CardProfileType.CUSTOM) {
          IconButton(
            onClick = { showCustomDialog = true },
            modifier = Modifier.testTag("id_edit_custom_button"),
          ) {
            Icon(Icons.Rounded.Tune, contentDescription = "Edit custom card dimensions")
          }
        }
        IconButton(
          onClick = onNewSession,
          modifier = Modifier.testTag("id_new_session_button"),
        ) {
          Icon(Icons.Rounded.Refresh, contentDescription = "Start new ID card session")
        }
      }
    }

    // Paper Size, Orientation, Locked/Tappable Arrangement Pills, Side-by-Side Alignment & Capacity
    item {
      Card(
        shape = MaterialTheme.shapes.large,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
      ) {
        Column(
          modifier = Modifier.padding(14.dp),
          verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.SpaceBetween,
            verticalAlignment = Alignment.CenterVertically,
          ) {
            Text("Paper & Card Placement", style = MaterialTheme.typography.titleSmall)
            Surface(
              color = if (plan.atCapacity) MaterialTheme.colorScheme.errorContainer else MaterialTheme.colorScheme.primaryContainer,
              shape = RoundedCornerShape(999.dp),
            ) {
              Text(
                text = if (plan.arrangement == IdCardArrangement.TWO_PAGES) {
                  "${plan.usedSlots}/${plan.maxDuplexCards} card(s)"
                } else {
                  "${plan.usedSlots}/${plan.maxFaceSlots} face(s)"
                },
                style = MaterialTheme.typography.labelSmall,
                fontWeight = FontWeight.Bold,
                color = if (plan.atCapacity) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onPrimaryContainer,
                modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp),
              )
            }
          }

          // Paper size selector: always shows A4, A5, and A6; locks sizes too small for current cards
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(
              modifier = Modifier.fillMaxWidth(),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              IdCardSpec.ID_PAPER_SIZES.forEach { size ->
                val isAvailable = size in availability.availablePaperSizes
                LockableOptionPill(
                  label = size.shortLabel,
                  selected = paperSize == size && isAvailable,
                  locked = !isAvailable,
                  testTag = "id_paper_${size.shortLabel.lowercase()}",
                  onClick = {
                    if (isAvailable) {
                      inlineLockNotice = null
                      onPaperSizeChange(size)
                    } else {
                      reportLocked(
                        availability.paperHiddenReasons[size]
                          ?: "${size.shortLabel} cannot fit ${effectiveCards.size} card(s) with 1 cm margins."
                      )
                    }
                  },
                  modifier = Modifier.weight(1f),
                )
              }
            }
            if (availability.hiddenPaperSizes.isNotEmpty()) {
              val lockedNames = availability.hiddenPaperSizes.joinToString(", ") { it.shortLabel }
              Text(
                text = "Locked (too small for current cards): $lockedNames",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          // Dynamic Orientation selector: hides Portrait / Landscape when it cannot fit all cards
          Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
            if (availability.availableOrientations.isNotEmpty()) {
              Row(
                modifier = Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
              ) {
                availability.availableOrientations.forEach { land ->
                  val label = if (land) "Landscape" else "Portrait"
                  LockableOptionPill(
                    label = label,
                    selected = isLandscape == land,
                    locked = false,
                    testTag = if (land) "id_orient_landscape" else "id_orient_portrait",
                    onClick = { onOrientationChange(land) },
                    modifier = Modifier.weight(1f),
                  )
                }
              }
            }
            if (availability.hiddenOrientations.isNotEmpty()) {
              val hiddenOrients = availability.hiddenOrientations.joinToString(", ") {
                if (it) "Landscape" else "Portrait"
              }
              val shownOrients = availability.availableOrientations.joinToString(", ") {
                if (it) "Landscape" else "Portrait"
              }
              Text(
                text = if (shownOrients.isNotEmpty()) {
                  "Only $shownOrients fits on ${paperSize.shortLabel} ($hiddenOrients hidden)"
                } else {
                  "No orientation fits on ${paperSize.shortLabel} with 1 cm margins"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
          }

          // Custom tappable Arrangement pills — unavailable options are dimmed & locked,
          // and tapping them explains why paper size is insufficient!
          Row(
            modifier = Modifier.fillMaxWidth(),
            horizontalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            LockableOptionPill(
              label = "Stacked",
              selected = arrangement == IdCardArrangement.STACKED && plan.canStacked,
              locked = !plan.canStacked,
              testTag = "id_arr_stacked",
              onClick = {
                if (plan.canStacked) {
                  inlineLockNotice = null
                  onArrangementChange(IdCardArrangement.STACKED)
                } else {
                  reportLocked(
                    plan.stackedUnavailableReason
                      ?: "Paper size is not enough for Stacked layout in this mode."
                  )
                }
              },
              modifier = Modifier.weight(1f),
            )
            LockableOptionPill(
              label = "Side-by-Side",
              selected = arrangement == IdCardArrangement.SIDE_BY_SIDE && plan.canSideBySide,
              locked = !plan.canSideBySide,
              testTag = "id_arr_side_by_side",
              onClick = {
                if (plan.canSideBySide) {
                  inlineLockNotice = null
                  onArrangementChange(IdCardArrangement.SIDE_BY_SIDE)
                } else {
                  reportLocked(
                    plan.sideBySideUnavailableReason
                      ?: "Paper size is not enough for Side-by-Side layout in this mode."
                  )
                }
              },
              modifier = Modifier.weight(1f),
            )
            LockableOptionPill(
              label = "Double Sided",
              selected = arrangement == IdCardArrangement.TWO_PAGES && plan.canTwoPages,
              locked = !plan.canTwoPages,
              testTag = "id_arr_two_pages",
              onClick = {
                if (plan.canTwoPages) {
                  inlineLockNotice = null
                  onArrangementChange(IdCardArrangement.TWO_PAGES)
                } else {
                  reportLocked(
                    plan.twoPagesUnavailableReason
                      ?: "Paper size is not enough for Double Sided layout in this mode."
                  )
                }
              },
              modifier = Modifier.weight(1f),
            )
          }

          // Vertical alignment selector for Side-by-Side (and Double Sided)
          if (arrangement == IdCardArrangement.SIDE_BY_SIDE || arrangement == IdCardArrangement.TWO_PAGES) {
            Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
              Text(
                text = if (arrangement == IdCardArrangement.SIDE_BY_SIDE) {
                  "Vertical position (Side-by-Side)"
                } else {
                  "Vertical position (mirrored on Page 2)"
                },
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
              SingleChoiceSegmentedButtonRow(modifier = Modifier.fillMaxWidth()) {
                IdVerticalAlign.entries.forEachIndexed { idx, align ->
                  SegmentedButton(
                    selected = verticalAlign == align,
                    onClick = { onVerticalAlignChange(align) },
                    shape = SegmentedButtonDefaults.itemShape(idx, IdVerticalAlign.entries.size),
                    modifier = Modifier.testTag("id_valign_${align.name.lowercase()}"),
                  ) { Text(align.shortLabel, maxLines = 1) }
                }
              }
            }
          }

          // Status / lock warning banner
          val displayError = inlineLockNotice ?: if (!plan.fits) plan.statusMessage else null
          val isWarn = displayError != null || plan.atCapacity
          val statusColor = when {
            displayError != null -> MaterialTheme.colorScheme.error
            plan.atCapacity -> Color(0xFFD97706)
            else -> Color(0xFF15803D)
          }
          val statusBg = when {
            displayError != null -> MaterialTheme.colorScheme.errorContainer.copy(alpha = 0.7f)
            plan.atCapacity -> Color(0xFFF59E0B).copy(alpha = 0.16f)
            else -> Color(0xFF22C55E).copy(alpha = 0.14f)
          }
          val statusText = displayError ?: if (plan.atCapacity) {
            "${plan.statusMessage} • Paper reached max capacity."
          } else {
            plan.statusMessage
          }
          Surface(
            color = statusBg,
            shape = RoundedCornerShape(10.dp),
            modifier = Modifier.fillMaxWidth(),
          ) {
            Row(
              modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              Icon(
                imageVector = if (isWarn) Icons.Rounded.Warning else Icons.Rounded.CheckCircle,
                contentDescription = null,
                tint = statusColor,
                modifier = Modifier.size(18.dp),
              )
              Text(
                text = statusText,
                style = MaterialTheme.typography.labelSmall,
                color = if (displayError != null) MaterialTheme.colorScheme.onErrorContainer else MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f),
              )
              if (!plan.fits && !isLandscape && paperSize == PdfPageSize.A6) {
                TextButton(
                  onClick = { onOrientationChange(true) },
                  contentPadding = PaddingValues(horizontal = 8.dp, vertical = 0.dp),
                  modifier = Modifier.testTag("id_switch_landscape_fix"),
                ) {
                  Text("Use Landscape", style = MaterialTheme.typography.labelSmall, fontWeight = FontWeight.Bold)
                }
              }
            }
          }
        }
      }
    }

    // Live Proportional Multi-Card Blueprint Preview
    item {
      MultiCardBlueprintCard(
        plan = plan,
        bitmapsByPath = displayBitmaps,
      )
    }

    // Card Mode switcher (Different IDs vs Repeat ID 1) + Add ID / Repeat stepper
    item {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          IdCardMode.entries.forEach { mode ->
            LockableOptionPill(
              label = mode.shortLabel,
              selected = cardMode == mode,
              locked = false,
              testTag = "id_mode_${mode.name.lowercase()}",
              onClick = {
                inlineLockNotice = null
                onCardModeChange(mode)
              },
              modifier = Modifier.weight(1f),
            )
          }
        }

        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.SpaceBetween,
          verticalAlignment = Alignment.CenterVertically,
        ) {
          Column(modifier = Modifier.weight(1f)) {
            Text(
              text = if (cardMode == IdCardMode.REPEAT) {
                "Repeat ID 1 (×$repeatCount)"
              } else {
                "ID Cards (${cards.size})"
              },
              style = MaterialTheme.typography.titleMedium,
            )
            Text(
              text = when {
                cardMode == IdCardMode.REPEAT && !plan.canAddFrontOnlyCard ->
                  "Max copies reached for this paper (different IDs locked in Repeat mode)"
                cardMode == IdCardMode.REPEAT ->
                  "Cannot add different cards while Repeat mode is active"
                plan.canAddFrontOnlyCard ->
                  "Add another card or switch Front / Back per card"
                else ->
                  "Maximum capacity reached for this paper"
              },
              style = MaterialTheme.typography.labelSmall,
              color = if (plan.canAddFrontOnlyCard) MaterialTheme.colorScheme.onSurfaceVariant else MaterialTheme.colorScheme.error,
            )
          }

          if (cardMode == IdCardMode.REPEAT) {
            val isA4LandCap = paperSize == PdfPageSize.A4 && isLandscape && arrangement != IdCardArrangement.TWO_PAGES && (cards.firstOrNull()?.includeBack == true)
            val maxCopies = when {
              arrangement == IdCardArrangement.TWO_PAGES -> plan.maxDuplexCards
              isA4LandCap -> minOf(plan.maxFaceSlots / 2, 3)
              cards.firstOrNull()?.includeBack == true -> plan.maxFaceSlots / 2
              else -> plan.maxFaceSlots
            }.coerceAtLeast(1)
            val canInc = repeatCount < maxCopies
            val canDec = repeatCount > 1

            Row(
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(6.dp),
            ) {
              Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (canDec) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.5f),
                modifier = Modifier
                  .size(48.dp)
                  .clip(RoundedCornerShape(10.dp))
                  .clickable(enabled = canDec) { onRepeatCountChange(repeatCount - 1) }
                  .testTag("id_repeat_minus"),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Icon(
                    imageVector = Icons.Rounded.Remove,
                    contentDescription = "Decrease copies",
                    tint = if (canDec) MaterialTheme.colorScheme.onSurface else MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.4f),
                  )
                }
              }
              Text(
                text = "$repeatCount",
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.padding(horizontal = 4.dp),
              )
              Surface(
                shape = RoundedCornerShape(10.dp),
                color = if (canInc) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
                modifier = Modifier
                  .alpha(if (canInc) 1f else 0.5f)
                  .size(48.dp)
                  .clip(RoundedCornerShape(10.dp))
                  .clickable {
                    if (canInc) {
                      inlineLockNotice = null
                      onRepeatCountChange(repeatCount + 1)
                    } else {
                      val capMsg = if (isA4LandCap) {
                        "A4 Landscape allows up to 3 Front & Back cards in Stacked/Side-by-Side mode."
                      } else {
                        "Paper reached maximum capacity ($maxCopies copy/copies)."
                      }
                      reportLocked(capMsg)
                    }
                  }
                  .testTag("id_repeat_plus"),
              ) {
                Box(contentAlignment = Alignment.Center) {
                  Icon(
                    imageVector = if (canInc) Icons.Rounded.Add else Icons.Rounded.Lock,
                    contentDescription = if (canInc) "Increase copies" else "Max copies reached",
                    tint = if (canInc) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                  )
                }
              }
            }
          } else {
            Surface(
              shape = RoundedCornerShape(12.dp),
              color = if (plan.canAddFrontOnlyCard) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.surfaceContainerHighest,
              modifier = Modifier
                .alpha(if (plan.canAddFrontOnlyCard) 1f else 0.55f)
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(12.dp))
                .clickable {
                  if (plan.canAddFrontOnlyCard) {
                    inlineLockNotice = null
                    onAddCard()
                  } else {
                    val msg = if (paperSize == PdfPageSize.A4 && isLandscape && arrangement != IdCardArrangement.TWO_PAGES && cards.any { it.includeBack }) {
                      "A4 Landscape allows up to 3 Front & Back cards in Stacked/Side-by-Side mode."
                    } else {
                      "Paper reached maximum capacity (${plan.usedSlots}/${plan.maxFaceSlots}). Remove a card, switch to Front only, or pick a larger paper."
                    }
                    reportLocked(msg)
                  }
                }
                .testTag("id_add_card_button"),
            ) {
              Row(
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
                horizontalArrangement = Arrangement.spacedBy(6.dp),
              ) {
                Icon(
                  imageVector = if (plan.canAddFrontOnlyCard) Icons.Rounded.Add else Icons.Rounded.Lock,
                  contentDescription = if (plan.canAddFrontOnlyCard) "Add ID card" else "Paper full",
                  tint = if (plan.canAddFrontOnlyCard) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                  modifier = Modifier.size(18.dp),
                )
                Text(
                  text = "Add ID",
                  style = MaterialTheme.typography.labelLarge,
                  fontWeight = FontWeight.SemiBold,
                  color = if (plan.canAddFrontOnlyCard) MaterialTheme.colorScheme.onPrimary else MaterialTheme.colorScheme.onSurfaceVariant,
                )
              }
            }
          }
        }
      }
    }

    // Individual ID card entries (only ID 1 shown in Repeat mode)
    items(displayedCards, key = { it.id }) { card ->
      val backToggleLocked = !card.includeBack && !plan.canEnableBackForAnotherCard
      IdCardEntryCard(
        card = card,
        displayBitmaps = displayBitmaps,
        selectedFilter = selectedFilter,
        canDelete = cardMode == IdCardMode.DIFFERENT && cards.size > 1,
        backToggleLocked = backToggleLocked,
        onToggleBack = {
          if (backToggleLocked) {
            reportLocked(
              "Paper reached maximum capacity (${plan.usedSlots}/${plan.maxFaceSlots}) — cannot add Back for ${card.label}. Switch to Double Sided or larger paper."
            )
          } else {
            inlineLockNotice = null
            onToggleIncludeBack(card.id)
          }
        },
        onDelete = { onRemoveCard(card.id) },
        onCaptureFront = { onCaptureSlot(card.id, true) },
        onImportFront = { onImportSlot(card.id, true) },
        onAdjustFront = { onAdjustSlot(card.id, true) },
        onCaptureBack = { onCaptureSlot(card.id, false) },
        onImportBack = { onImportSlot(card.id, false) },
        onAdjustBack = { onAdjustSlot(card.id, false) },
      )
    }

    // Live Filter & Paper Color Strip (applies to ALL captured cards!)
    if (hasAnyCaptured) {
      item {
        Card(
          shape = MaterialTheme.shapes.large,
          colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
        ) {
          Column(
            modifier = Modifier.padding(vertical = 12.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
          ) {
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
              horizontalArrangement = Arrangement.SpaceBetween,
              verticalAlignment = Alignment.CenterVertically,
            ) {
              Text("Card Filter", style = MaterialTheme.typography.titleSmall)
              Text(
                text = "Applies to all cards",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
              )
            }
            LazyRow(
              contentPadding = PaddingValues(horizontal = 14.dp),
              horizontalArrangement = Arrangement.spacedBy(8.dp),
            ) {
              items(FilterType.entries) { filter ->
                val selected = filter == selectedFilter
                val thumb = filterThumbs[filter]
                Column(
                  modifier = Modifier
                    .clip(RoundedCornerShape(10.dp))
                    .clickable { onFilterChange(filter) }
                    .padding(2.dp)
                    .testTag("id_filter_${filter.name.lowercase()}"),
                  horizontalAlignment = Alignment.CenterHorizontally,
                  verticalArrangement = Arrangement.spacedBy(4.dp),
                ) {
                  Box(
                    modifier = Modifier
                      .size(width = 74.dp, height = 48.dp)
                      .clip(RoundedCornerShape(8.dp))
                      .background(MaterialTheme.colorScheme.surfaceVariant)
                      .border(
                        width = if (selected) 2.5.dp else 1.dp,
                        color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
                        shape = RoundedCornerShape(8.dp),
                      ),
                    contentAlignment = Alignment.Center,
                  ) {
                    if (thumb != null) {
                      Image(
                        bitmap = thumb.asImageBitmap(),
                        contentDescription = filter.displayName,
                        contentScale = ContentScale.Crop,
                        filterQuality = FilterQuality.High,
                        modifier = Modifier.fillMaxSize(),
                      )
                    }
                  }
                  Text(
                    text = filter.displayName,
                    style = MaterialTheme.typography.labelSmall,
                    fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                    color = if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                  )
                }
              }
            }
            Row(
              modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 14.dp),
              verticalAlignment = Alignment.CenterVertically,
              horizontalArrangement = Arrangement.spacedBy(10.dp),
            ) {
              Text("Paper color", style = MaterialTheme.typography.labelMedium)
              Slider(
                value = paperColor,
                onValueChange = onPaperColorChange,
                valueRange = 0f..1f,
                modifier = Modifier
                  .weight(1f)
                  .testTag("id_paper_color_slider"),
              )
              Text(
                text = "${(paperColor * 100f).roundToInt()}%",
                style = MaterialTheme.typography.labelMedium,
                fontWeight = FontWeight.SemiBold,
                color = MaterialTheme.colorScheme.primary,
              )
            }
            filterWarning?.let { msg ->
              NoticeBanner(
                text = msg,
                isWarning = true,
                modifier = Modifier.padding(horizontal = 14.dp),
              )
            }
          }
        }
      }
    }

    // Export Actions
    item {
      Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Button(
          onClick = onSavePdf,
          enabled = hasAnyCaptured && plan.fits,
          modifier = Modifier
            .fillMaxWidth()
            .height(50.dp)
            .testTag("id_save_pdf_button"),
        ) {
          Icon(Icons.Rounded.PictureAsPdf, contentDescription = null, modifier = Modifier.size(18.dp))
          Spacer(modifier = Modifier.width(8.dp))
          Text("Save Exact-mm ${paperSize.shortLabel} PDF")
        }
        Row(
          modifier = Modifier.fillMaxWidth(),
          horizontalArrangement = Arrangement.spacedBy(8.dp),
        ) {
          FilledTonalButton(
            onClick = onPrintPdf,
            enabled = hasAnyCaptured && plan.fits,
            modifier = Modifier
              .weight(1f)
              .height(48.dp)
              .testTag("id_print_button"),
          ) {
            Icon(Icons.Rounded.Print, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Print 100%")
          }
          OutlinedButton(
            onClick = onSharePdf,
            enabled = hasAnyCaptured && plan.fits,
            modifier = Modifier
              .weight(1f)
              .height(48.dp)
              .testTag("id_share_button"),
          ) {
            Icon(Icons.Rounded.Share, contentDescription = null, modifier = Modifier.size(18.dp))
            Spacer(modifier = Modifier.width(6.dp))
            Text("Share")
          }
        }
      }
    }

    item {
      NoticeBanner(
        text = stringResource(R.string.print_disclosure),
        isWarning = false,
      )
    }
  }

  if (showCustomDialog) {
    CustomCardDialog(
      initialW = cardW,
      initialH = cardH,
      initialR = cornerR,
      onDismiss = { showCustomDialog = false },
      onSave = { w, h, r ->
        onUpdateSettings(CardProfileType.CUSTOM, layoutCompat, w, h, r)
        showCustomDialog = false
      },
    )
  }

  if (showExitDialog) {
    AlertDialog(
      onDismissRequest = { showExitDialog = false },
      title = { Text("Save ID cards before exiting?") },
      text = {
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
          Text(
            "You haven't exported or printed these ID cards yet. Leaving now will lose your current progress and delete the captured photos. If you save & exit, the PDF will be saved and temporary captured photos will be deleted.",
            style = MaterialTheme.typography.bodyMedium,
          )
          Spacer(modifier = Modifier.height(4.dp))
          Button(
            onClick = {
              showExitDialog = false
              onSaveAndExit()
            },
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("id_exit_save_button"),
          ) { Text("Save & Exit", fontWeight = FontWeight.SemiBold) }
          OutlinedButton(
            onClick = {
              showExitDialog = false
              onDiscardAndExit()
            },
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("id_exit_discard_button"),
          ) {
            Text("Exit without saving", color = MaterialTheme.colorScheme.error, fontWeight = FontWeight.SemiBold)
          }
          TextButton(
            onClick = { showExitDialog = false },
            modifier = Modifier
              .fillMaxWidth()
              .height(48.dp)
              .testTag("id_exit_stay_button"),
          ) { Text("Stay") }
        }
      },
      confirmButton = {},
    )
  }
}

@Composable
private fun LockableOptionPill(
  label: String,
  selected: Boolean,
  locked: Boolean,
  testTag: String,
  onClick: () -> Unit,
  modifier: Modifier = Modifier,
) {
  val bg = when {
    locked -> MaterialTheme.colorScheme.surfaceContainerHighest.copy(alpha = 0.55f)
    selected -> MaterialTheme.colorScheme.primary
    else -> MaterialTheme.colorScheme.surface
  }
  val borderColor = when {
    locked -> MaterialTheme.colorScheme.outlineVariant.copy(alpha = 0.5f)
    selected -> MaterialTheme.colorScheme.primary
    else -> MaterialTheme.colorScheme.outlineVariant
  }
  val fg = when {
    locked -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
    selected -> MaterialTheme.colorScheme.onPrimary
    else -> MaterialTheme.colorScheme.onSurface
  }
  Surface(
    color = bg,
    shape = RoundedCornerShape(12.dp),
    modifier = modifier
      .alpha(if (locked) 0.48f else 1f)
      .heightIn(min = 48.dp)
      .border(1.dp, borderColor, RoundedCornerShape(12.dp))
      .clip(RoundedCornerShape(12.dp))
      .clickable(onClick = onClick)
      .testTag(testTag),
  ) {
    Row(
      modifier = Modifier.padding(horizontal = 8.dp, vertical = 10.dp),
      horizontalArrangement = Arrangement.Center,
      verticalAlignment = Alignment.CenterVertically,
    ) {
      if (locked) {
        Icon(
          imageVector = Icons.Rounded.Lock,
          contentDescription = "$label unavailable",
          tint = fg,
          modifier = Modifier.size(14.dp),
        )
        Spacer(modifier = Modifier.width(4.dp))
      }
      Text(
        text = label,
        style = MaterialTheme.typography.labelSmall,
        fontWeight = if (selected) FontWeight.Bold else FontWeight.Medium,
        color = fg,
        maxLines = 1,
        overflow = TextOverflow.Ellipsis,
      )
    }
  }
}

@Composable
private fun IdCardEntryCard(
  card: IdCardSlotItem,
  displayBitmaps: Map<String, Bitmap>,
  selectedFilter: FilterType,
  canDelete: Boolean,
  backToggleLocked: Boolean,
  onToggleBack: () -> Unit,
  onDelete: () -> Unit,
  onCaptureFront: () -> Unit,
  onImportFront: () -> Unit,
  onAdjustFront: () -> Unit,
  onCaptureBack: () -> Unit,
  onImportBack: () -> Unit,
  onAdjustBack: () -> Unit,
) {
  Card(
    shape = MaterialTheme.shapes.large,
    colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainerLow),
  ) {
    Column(
      modifier = Modifier.padding(12.dp),
      verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = card.label,
          style = MaterialTheme.typography.titleSmall,
          fontWeight = FontWeight.Bold,
        )
        Row(
          verticalAlignment = Alignment.CenterVertically,
          horizontalArrangement = Arrangement.spacedBy(4.dp),
        ) {
          LockableOptionPill(
            label = if (card.includeBack) "Front & Back" else "Front only",
            selected = card.includeBack,
            locked = backToggleLocked,
            testTag = "id_toggle_back_${card.number}",
            onClick = onToggleBack,
          )
          if (canDelete) {
            IconButton(
              onClick = onDelete,
              modifier = Modifier.testTag("id_delete_card_${card.number}"),
            ) {
              Icon(
                imageVector = Icons.Rounded.DeleteOutline,
                contentDescription = "Remove ${card.label}",
                tint = MaterialTheme.colorScheme.error,
              )
            }
          }
        }
      }

      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
      ) {
        IdSlotBox(
          title = "${card.label} • Front",
          bitmap = card.frontRectifiedPath?.let { displayBitmaps[it] },
          filterName = selectedFilter.displayName,
          isComplete = !card.frontRectifiedPath.isNullOrBlank(),
          captureTag = "id_capture_${card.number}_front",
          importTag = "id_import_${card.number}_front",
          adjustTag = "id_adjust_${card.number}_front",
          onCapture = onCaptureFront,
          onImport = onImportFront,
          onAdjust = if (!card.frontRectifiedPath.isNullOrBlank()) onAdjustFront else null,
          modifier = Modifier.weight(1f),
        )
        if (card.includeBack) {
          IdSlotBox(
            title = "${card.label} • Back",
            bitmap = card.backRectifiedPath?.let { displayBitmaps[it] },
            filterName = selectedFilter.displayName,
            isComplete = !card.backRectifiedPath.isNullOrBlank(),
            captureTag = "id_capture_${card.number}_back",
            importTag = "id_import_${card.number}_back",
            adjustTag = "id_adjust_${card.number}_back",
            onCapture = onCaptureBack,
            onImport = onImportBack,
            onAdjust = if (!card.backRectifiedPath.isNullOrBlank()) onAdjustBack else null,
            modifier = Modifier.weight(1f),
          )
        }
      }
    }
  }
}

@Composable
private fun IdSlotBox(
  title: String,
  bitmap: Bitmap?,
  filterName: String,
  isComplete: Boolean,
  captureTag: String,
  importTag: String,
  adjustTag: String,
  onCapture: () -> Unit,
  onImport: () -> Unit,
  onAdjust: (() -> Unit)?,
  modifier: Modifier = Modifier,
) {
  Surface(
    modifier = modifier,
    shape = RoundedCornerShape(12.dp),
    color = MaterialTheme.colorScheme.surface,
  ) {
    Column(
      modifier = Modifier.padding(8.dp),
      verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
      Row(
        modifier = Modifier.fillMaxWidth(),
        horizontalArrangement = Arrangement.SpaceBetween,
        verticalAlignment = Alignment.CenterVertically,
      ) {
        Text(
          text = title,
          style = MaterialTheme.typography.labelMedium,
          fontWeight = FontWeight.SemiBold,
          maxLines = 1,
          overflow = TextOverflow.Ellipsis,
        )
        if (isComplete) {
          Icon(
            Icons.Rounded.CheckCircle,
            contentDescription = "$title saved",
            tint = MaterialTheme.colorScheme.tertiary,
            modifier = Modifier.size(16.dp),
          )
        }
      }
      Box(
        modifier = Modifier
          .fillMaxWidth()
          .aspectRatio(IdCardSpec.ID1_ASPECT_RATIO.toFloat())
          .clip(RoundedCornerShape(8.dp))
          .background(MaterialTheme.colorScheme.surfaceContainerLow)
          .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(8.dp)),
        contentAlignment = Alignment.Center,
      ) {
        if (bitmap != null) {
          Image(
            bitmap = bitmap.asImageBitmap(),
            contentDescription = "$title preview",
            contentScale = ContentScale.Crop,
            filterQuality = FilterQuality.High,
            modifier = Modifier.fillMaxSize(),
          )
        } else {
          Text(
            text = "Not captured",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
          )
        }
      }
      if (isComplete) {
        Text(
          text = filterName,
          style = MaterialTheme.typography.labelSmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
          maxLines = 1,
        )
      }
      Row(horizontalArrangement = Arrangement.spacedBy(6.dp)) {
        FilledTonalButton(
          onClick = onCapture,
          contentPadding = PaddingValues(horizontal = 8.dp),
          modifier = Modifier
            .weight(1f)
            .height(48.dp)
            .testTag(captureTag),
        ) {
          Icon(Icons.Rounded.AddAPhoto, contentDescription = "Scan $title", modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(4.dp))
          Text("Scan", style = MaterialTheme.typography.labelMedium)
        }
        IconButton(
          onClick = onImport,
          modifier = Modifier
            .size(48.dp)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, RoundedCornerShape(12.dp))
            .testTag(importTag),
        ) {
          Icon(Icons.Outlined.PhotoLibrary, contentDescription = "Import $title image", modifier = Modifier.size(18.dp))
        }
      }
      if (onAdjust != null) {
        OutlinedButton(
          onClick = onAdjust,
          contentPadding = PaddingValues(horizontal = 8.dp),
          modifier = Modifier
            .fillMaxWidth()
            .height(48.dp)
            .testTag(adjustTag),
        ) {
          Icon(Icons.Rounded.Crop, contentDescription = "Adjust $title crop", modifier = Modifier.size(16.dp))
          Spacer(modifier = Modifier.width(6.dp))
          Text("Adjust crop", style = MaterialTheme.typography.labelMedium)
        }
      }
    }
  }
}

@Composable
private fun CustomCardDialog(
  initialW: Double,
  initialH: Double,
  initialR: Double,
  onDismiss: () -> Unit,
  onSave: (Double, Double, Double) -> Unit,
) {
  var widthText by remember { mutableStateOf(String.format(Locale.US, "%.2f", initialW)) }
  var heightText by remember { mutableStateOf(String.format(Locale.US, "%.2f", initialH)) }
  var radiusText by remember { mutableStateOf(String.format(Locale.US, "%.2f", initialR)) }
  var error by remember { mutableStateOf<String?>(null) }

  AlertDialog(
    onDismissRequest = onDismiss,
    title = { Text("Custom Card Dimensions (mm)") },
    text = {
      Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(
          "Dimensions apply strictly without stretching. Must fit inside your selected paper size with 1.0 cm margins.",
          style = MaterialTheme.typography.bodySmall,
          color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        OutlinedTextField(
          value = widthText,
          onValueChange = { widthText = it; error = null },
          label = { Text("Width (mm)") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
        OutlinedTextField(
          value = heightText,
          onValueChange = { heightText = it; error = null },
          label = { Text("Height (mm)") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
        OutlinedTextField(
          value = radiusText,
          onValueChange = { radiusText = it; error = null },
          label = { Text("Corner Radius (mm)") },
          singleLine = true,
          keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal),
        )
        error?.let {
          Text(it, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.error)
        }
      }
    },
    confirmButton = {
      TextButton(
        onClick = {
          val w = widthText.toDoubleOrNull()
          val h = heightText.toDoubleOrNull()
          val r = radiusText.toDoubleOrNull()
          if (w == null || h == null || r == null || w < 20 || w > 190 || h < 20 || h > 190 || r < 0 || r > minOf(w, h) / 2) {
            error = "Enter valid values (W/H: 20–190 mm, R >= 0)."
          } else {
            onSave(w, h, r)
          }
        },
        modifier = Modifier.testTag("id_custom_apply_button"),
      ) { Text("Apply", fontWeight = FontWeight.SemiBold) }
    },
    dismissButton = {
      TextButton(onClick = onDismiss) { Text("Cancel") }
    },
  )
}

private suspend fun loadPreviewBitmap(path: String?): Bitmap? = withContext(Dispatchers.IO) {
  if (path.isNullOrBlank()) return@withContext null
  val file = File(path)
  if (!file.exists()) return@withContext null
  val opts = BitmapFactory.Options().apply { inJustDecodeBounds = true }
  BitmapFactory.decodeFile(path, opts)
  var sample = 1
  while (maxOf(opts.outWidth, opts.outHeight) / sample > 2048) sample *= 2
  BitmapFactory.decodeFile(
    path,
    BitmapFactory.Options().apply {
      inSampleSize = sample
      inPreferredConfig = Bitmap.Config.ARGB_8888
    },
  )
}
