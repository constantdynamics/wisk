package nl.constantdynamics.wisk.ui

import androidx.annotation.DrawableRes
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBars
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonColors
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.UriHandler
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import nl.constantdynamics.wisk.R

/** Wide enough to read, not wider: on a tablet the rest stays empty. */
val ReadingWidth = 640.dp

@Composable
fun Picture(@DrawableRes icon: Int, modifier: Modifier = Modifier, size: Dp = 24.dp, tint: Color = MaterialTheme.colorScheme.onSurface, label: String? = null) =
    Icon(painterResource(icon), label, modifier.size(size), tint)

@Composable
fun RoundButton(@DrawableRes icon: Int, label: String, onClick: () -> Unit, modifier: Modifier = Modifier, tint: Color = MaterialTheme.colorScheme.onBackground) =
    IconButton(onClick, modifier.size(48.dp)) { Picture(icon, tint = tint, label = label) }

/** The picture of a category in a circle of its colour. */
@Composable
fun CategoryDot(category: String, size: Dp = 44.dp, modifier: Modifier = Modifier) {
    val look = CategoryLook.of(category)
    Box(modifier.size(size).background(look.field(0, extra.dark), CircleShape), Alignment.Center) { Picture(look.icon, size = size * 0.52f, tint = Color.White) }
}

/** A screen with a title and a way back, that scrolls. */
@Composable
fun Page(title: String, onBack: (() -> Unit)?, actions: @Composable () -> Unit = {}, footer: (@Composable () -> Unit)? = null, content: @Composable ColumnScope.() -> Unit) {
    Column(
        Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)
            .windowInsetsPadding(WindowInsets.statusBars).windowInsetsPadding(WindowInsets.navigationBars.union(WindowInsets.ime)),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Row(Modifier.widthIn(max = ReadingWidth).fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp).heightIn(min = 56.dp), verticalAlignment = Alignment.CenterVertically) {
            if (onBack != null) RoundButton(R.drawable.ic_back, "Terug", onBack) else Spacer(Modifier.size(12.dp))
            Text(title, Modifier.weight(1f).padding(horizontal = 4.dp).semantics { heading() }, style = MaterialTheme.typography.titleLarge, color = MaterialTheme.colorScheme.onBackground)
            actions()
        }
        Column(
            Modifier.weight(1f).verticalScroll(rememberScrollState()).widthIn(max = ReadingWidth).fillMaxWidth().padding(start = 20.dp, end = 20.dp, top = 4.dp, bottom = 24.dp),
            content = content,
        )
        if (footer != null) Box(Modifier.widthIn(max = ReadingWidth).fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp)) { footer() }
    }
}

/** The one thing to do on a screen. */
@Composable
fun BigButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, enabled: Boolean = true, @DrawableRes icon: Int? = null, colors: ButtonColors = ButtonDefaults.buttonColors()) {
    Button(onClick, modifier.fillMaxWidth().heightIn(min = 56.dp), enabled, MaterialTheme.shapes.medium, colors) {
        if (icon != null) {
            Icon(painterResource(icon), null, Modifier.size(22.dp))
            Spacer(Modifier.size(10.dp))
        }
        Text(text, style = MaterialTheme.typography.labelLarge)
    }
}

@Composable
fun QuietButton(text: String, onClick: () -> Unit, modifier: Modifier = Modifier, @DrawableRes icon: Int? = null) = BigButton(
    text, onClick, modifier, icon = icon,
    colors = ButtonDefaults.buttonColors(MaterialTheme.colorScheme.secondaryContainer, MaterialTheme.colorScheme.onSecondaryContainer),
)

/** A block of rows that belong together. */
@Composable
fun Group(title: String? = null, modifier: Modifier = Modifier, content: @Composable ColumnScope.() -> Unit) {
    Column(modifier.fillMaxWidth()) {
        if (title != null) Text(
            title, Modifier.padding(start = 4.dp, top = 24.dp, bottom = 8.dp).semantics { heading() },
            style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
        Surface(shape = MaterialTheme.shapes.large, color = MaterialTheme.colorScheme.surface) { Column(Modifier.padding(vertical = 4.dp), content = content) }
    }
}

/** A row in a [Group]: a picture, what it is, what it is now, and something at the end. */
@Composable
fun Item(
    title: String, detail: String? = null, @DrawableRes icon: Int? = null, onClick: (() -> Unit)? = null,
    leading: (@Composable () -> Unit)? = null, modifier: Modifier = Modifier, titleColor: Color = MaterialTheme.colorScheme.onSurface,
    end: (@Composable () -> Unit)? = null,
) {
    Row(
        modifier.fillMaxWidth().then(if (onClick != null) Modifier.clickable(role = Role.Button, onClick = onClick) else Modifier)
            .heightIn(min = 60.dp).padding(horizontal = 16.dp, vertical = 10.dp),
        Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
    ) {
        if (leading != null) leading() else if (icon != null) Picture(icon, tint = MaterialTheme.colorScheme.onSurfaceVariant)
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyMedium, color = titleColor)
            if (detail != null) Text(detail, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (end != null) end() else if (onClick != null && titleColor != MaterialTheme.colorScheme.error) Picture(R.drawable.ic_next, size = 18.dp, tint = MaterialTheme.colorScheme.onSurfaceVariant)
    }
}

/** The first letter of a name in a circle. */
@Composable
fun Initial(name: String, size: Dp = 36.dp, background: Color = MaterialTheme.colorScheme.primary, color: Color = MaterialTheme.colorScheme.onPrimary) {
    Box(Modifier.size(size).clip(CircleShape).background(background), Alignment.Center) {
        Text(name.trim().take(1).uppercase().ifEmpty { "?" }, style = if (size < 40.dp) MaterialTheme.typography.labelLarge else MaterialTheme.typography.titleLarge, color = color)
    }
}

/** Opens a page in the browser; a device without one does nothing. */
fun UriHandler.go(url: String) {
    try {
        openUri(url)
    } catch (e: IllegalArgumentException) {
        // No browser.
    }
}

/** Keeps clear of the bars and cut-outs of the phone, on all sides. */
@Composable
fun Modifier.safe(): Modifier = windowInsetsPadding(WindowInsets.safeDrawing)
