package com.nextscan.app.ui.components

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.DocumentScanner
import androidx.compose.material.icons.rounded.EditNote
import androidx.compose.material.icons.rounded.FolderCopy
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.nextscan.app.domain.model.NextScanTab
import com.nextscan.app.ui.theme.LocalGlassEffectsEnabled
import com.nextscan.app.ui.theme.LocalIsDarkTheme
import com.nextscan.app.ui.theme.liquidGlassBorder

/** Devuelve el icono Material Rounded temático oficial para cada pestaña de NextScan. */
fun nextScanTabIcon(tab: NextScanTab): ImageVector =
  when (tab) {
    NextScanTab.DOCUMENTOS -> Icons.Rounded.FolderCopy
    NextScanTab.ESCANEAR -> Icons.Rounded.DocumentScanner
    NextScanTab.EDITOR_PDF -> Icons.Rounded.EditNote
  }

/**
 * Navegación inferior nativa sin píldora: 3 orbes de cristal independientes flotando sobre un
 * degradado inferior transparente → fondo, con el botón central de Escáner destacado (`58 dp`).
 */
@Composable
fun LiquidNavigationDock(
  selectedTab: NextScanTab,
  onSelectTab: (NextScanTab) -> Unit,
  modifier: Modifier = Modifier,
) {
  val bg = MaterialTheme.colorScheme.background
  Box(
    modifier =
      modifier
        .fillMaxWidth()
        .background(
          Brush.verticalGradient(
            colors = listOf(Color.Transparent, bg.copy(alpha = 0.72f), bg.copy(alpha = 0.94f)),
          ),
        )
        .navigationBarsPadding(),
    contentAlignment = Alignment.BottomCenter,
  ) {
    Row(
      modifier = Modifier.fillMaxWidth().padding(horizontal = 28.dp, vertical = 10.dp),
      horizontalArrangement = Arrangement.SpaceEvenly,
      verticalAlignment = Alignment.Bottom,
    ) {
      LiquidNavOrb(
        tab = NextScanTab.DOCUMENTOS,
        label = "Documentos",
        orbSize = 50.dp,
        iconSize = 23.dp,
        selected = selectedTab == NextScanTab.DOCUMENTOS,
        testTag = "nav_orb_documentos",
        onClick = { onSelectTab(NextScanTab.DOCUMENTOS) },
      )
      LiquidNavOrb(
        tab = NextScanTab.ESCANEAR,
        label = "Escanear",
        orbSize = 58.dp,
        iconSize = 27.dp,
        selected = selectedTab == NextScanTab.ESCANEAR,
        testTag = "nav_orb_escanear",
        onClick = { onSelectTab(NextScanTab.ESCANEAR) },
      )
      LiquidNavOrb(
        tab = NextScanTab.EDITOR_PDF,
        label = "Editor",
        orbSize = 50.dp,
        iconSize = 23.dp,
        selected = selectedTab == NextScanTab.EDITOR_PDF,
        testTag = "nav_orb_editor",
        onClick = { onSelectTab(NextScanTab.EDITOR_PDF) },
      )
    }
  }
}

@Composable
private fun LiquidNavOrb(
  tab: NextScanTab,
  label: String,
  orbSize: Dp,
  iconSize: Dp,
  selected: Boolean,
  testTag: String,
  onClick: () -> Unit,
) {
  val isDark = LocalIsDarkTheme.current
  val glass = LocalGlassEffectsEnabled.current
  val scale by animateFloatAsState(
    targetValue = if (selected) 1.06f else 1f,
    animationSpec = spring(),
    label = "escala_orbe_${tab.name}",
  )
  val containerColor =
    when {
      selected -> MaterialTheme.colorScheme.primary
      glass && isDark -> Color.White.copy(alpha = 0.12f)
      glass && !isDark -> Color.White.copy(alpha = 0.78f)
      else -> MaterialTheme.colorScheme.surface.copy(alpha = 0.94f)
    }
  val contentColor =
    if (selected) {
      MaterialTheme.colorScheme.onPrimary
    } else {
      MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f)
    }

  Column(
    horizontalAlignment = Alignment.CenterHorizontally,
    modifier =
      Modifier
        .clip(androidx.compose.foundation.shape.RoundedCornerShape(18.dp))
        .clickable(role = Role.Tab, onClick = onClick)
        .padding(horizontal = 8.dp, vertical = 2.dp)
        .testTag(testTag),
  ) {
    Surface(
      modifier =
        Modifier
          .size(orbSize)
          .graphicsLayer {
            scaleX = scale
            scaleY = scale
          },
      shape = CircleShape,
      color = containerColor,
      border = if (selected) null else liquidGlassBorder(selected = false),
      shadowElevation = if (selected) 10.dp else 2.dp,
    ) {
      Box(contentAlignment = Alignment.Center) {
        Icon(
          imageVector = nextScanTabIcon(tab),
          contentDescription = label,
          tint = contentColor,
          modifier = Modifier.size(iconSize),
        )
      }
    }
    Spacer(modifier = Modifier.height(4.dp))
    Text(
      text = label,
      fontSize = 11.sp,
      maxLines = 1,
      fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium,
      color =
        if (selected) {
          MaterialTheme.colorScheme.primary
        } else {
          MaterialTheme.colorScheme.onSurface.copy(alpha = 0.72f)
        },
    )
  }
}
