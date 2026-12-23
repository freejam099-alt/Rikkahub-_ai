package me.rerere.rikkahub.ui.components.glass

import android.os.Build
import androidx.compose.foundation.layout.Box
import androidx.compose.material3.FloatingActionButtonDefaults
import androidx.compose.material3.FloatingActionButtonElevation
import androidx.compose.material3.FloatingToolbarColors
import androidx.compose.material3.FloatingToolbarDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.getValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import dev.supergooey.materialglass.glass.GlassAppearance
import dev.supergooey.materialglass.glass.GlassScope
import me.rerere.rikkahub.ui.hooks.rememberUserSettingsState

/** Non-null hanya kalau Material Glass aktif dan perangkat mendukung (Android 13+). */
val LocalGlassScope = staticCompositionLocalOf<GlassScope?> { null }

@Composable
fun AppGlassHost(modifier: Modifier = Modifier, content: @Composable () -> Unit) {
    val settings by rememberUserSettingsState()
    if (settings.displaySetting.enableMaterialGlass && Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        GlassScope(modifier = modifier) {
            val scope = this
            CompositionLocalProvider(LocalGlassScope provides scope, content = content)
        }
    } else {
        Box(modifier = modifier, propagateMinConstraints = true) { content() }
    }
}

@Composable
fun isMaterialGlassActive(): Boolean = LocalGlassScope.current != null

/** Menambah permukaan kaca; tidak mengubah apa-apa kalau Material Glass tidak aktif. */
@Composable
fun Modifier.appGlass(
    cornerRadius: Dp,
    tint: Color = MaterialTheme.colorScheme.surfaceContainer.copy(alpha = 0.55f),
): Modifier {
    val scope = LocalGlassScope.current ?: return this
    return with(scope) {
        this@appGlass.glass(
            cornerRadius = cornerRadius,
            tint = tint,
            appearance = GlassAppearance(bevelWidth = 12.dp, extrusion = 4.dp, blurRadius = 12.dp),
        )
    }
}

@Composable
fun appGlassContainer(fallback: Color): Color = if (isMaterialGlassActive()) Color.Transparent else fallback

@Composable
fun appGlassFabElevation(): FloatingActionButtonElevation =
    if (isMaterialGlassActive()) {
        FloatingActionButtonDefaults.elevation(0.dp, 0.dp, 0.dp, 0.dp)
    } else {
        FloatingActionButtonDefaults.elevation()
    }

@Composable
fun appGlassToolbarColors(): FloatingToolbarColors =
    if (isMaterialGlassActive()) {
        FloatingToolbarDefaults.standardFloatingToolbarColors(toolbarContainerColor = Color.Transparent)
    } else {
        FloatingToolbarDefaults.standardFloatingToolbarColors()
    }
