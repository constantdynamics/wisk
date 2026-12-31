package nl.constantdynamics.wisk.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import nl.constantdynamics.wisk.R
import nl.constantdynamics.wisk.data.Profile
import nl.constantdynamics.wisk.kern.AgeGroup
import nl.constantdynamics.wisk.kern.Catalog
import nl.constantdynamics.wisk.kern.Reader

/** Two short questions, and then straight to the first fact. Also for a next profile ([back] is null the first time). */
@Composable
fun NewProfile(catalog: Catalog, back: (() -> Unit)?, restore: (() -> Unit)?, done: (String, Reader) -> Unit) {
    var second by rememberSaveable { mutableStateOf(false) }
    var name by rememberSaveable { mutableStateOf("") }
    var age by rememberSaveable { mutableStateOf<AgeGroup?>(null) }
    var categories by rememberSaveable { mutableStateOf(emptyList<String>()) }
    if (!second) Page(if (back == null) "Wisk" else "Nieuw profiel", back, footer = { BigButton("Verder", { second = true }, enabled = name.isNotBlank() && age != null) }) {
        if (back == null) {
            Text("Elke keer één feitje. Jij kiest hoe het verdergaat.", style = MaterialTheme.typography.headlineMedium, color = MaterialTheme.colorScheme.onBackground)
            Text(
                "Wisk onthoudt wat je weet en zoekt steeds iets wat bij je past. Alles blijft op deze telefoon.",
                Modifier.padding(top = 10.dp, bottom = 24.dp), style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground,
            )
        }
        NameField(name) { name = it }
        Spacer(Modifier.height(20.dp))
        AgeChoice(age) { age = it }
        if (restore != null) {
            Spacer(Modifier.height(20.dp))
            Link("Ik heb een back-up", flush = true, onClick = restore)
        }
    } else Page("Wat wil je weten?", { second = false }, footer = {
        BigButton(if (categories.isEmpty()) "Begin met alles" else if (categories.size == 1) "Begin met 1 onderwerp" else "Begin met ${categories.size} onderwerpen", { done(name, Reader(age ?: AgeGroup.ADULT, categories.toSet())) })
    }) {
        Text("Kies wat je leuk vindt, of kies niets en krijg van alles wat. Je kunt dit later veranderen.", style = MaterialTheme.typography.bodyLarge, color = MaterialTheme.colorScheme.onBackground)
        Spacer(Modifier.height(18.dp))
        CategoryChoice(catalog, categories.toSet()) { categories = it.toList() }
    }
}

@Composable
fun EditProfile(profile: Profile, catalog: Catalog, back: () -> Unit, save: (String, Reader) -> Unit, delete: () -> Unit) {
    var name by rememberSaveable(profile.id) { mutableStateOf(profile.name) }
    var age by rememberSaveable(profile.id) { mutableStateOf(profile.reader.age) }
    var categories by rememberSaveable(profile.id) { mutableStateOf(profile.reader.categories.toList()) }
    val changed = name.trim() != profile.name || age != profile.reader.age || categories.toSet() != profile.reader.categories
    Page("Profiel", back, footer = { BigButton("Opslaan", { save(name, profile.reader.copy(age = age, categories = categories.toSet())); back() }, enabled = changed && name.isNotBlank()) }) {
        NameField(name) { name = it }
        Spacer(Modifier.height(20.dp))
        AgeChoice(age) { age = it }
        Text("Onderwerpen", Modifier.padding(start = 4.dp, top = 24.dp), style = MaterialTheme.typography.titleSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        Text(if (categories.isEmpty()) "Alles komt langs. Kies er een paar als je alleen die wilt." else "Alleen deze komen langs. Met Breder kom je ook ergens anders.", Modifier.padding(start = 4.dp, top = 2.dp, bottom = 12.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        CategoryChoice(catalog, categories.toSet()) { categories = it.toList() }
        Group(" ") { Item("Profiel verwijderen", icon = R.drawable.ic_trash, titleColor = MaterialTheme.colorScheme.error, onClick = delete) }
    }
}

@Composable
private fun NameField(name: String, change: (String) -> Unit) {
    val focus = LocalFocusManager.current
    OutlinedTextField(
        name, { change(it.take(30)) }, Modifier.fillMaxWidth(), label = { Text("Hoe heet je?") }, singleLine = true, shape = MaterialTheme.shapes.medium, textStyle = MaterialTheme.typography.bodyLarge,
        keyboardOptions = KeyboardOptions(KeyboardCapitalization.Words, imeAction = ImeAction.Done), keyboardActions = KeyboardActions { focus.clearFocus() },
    )
}

@Composable
private fun AgeChoice(age: AgeGroup?, choose: (AgeGroup) -> Unit) = Group("Hoe oud ben je?", Modifier.selectableGroup()) {
    AgeGroup.entries.forEach { a ->
        Row(
            Modifier.fillMaxWidth().selectable(a == age, role = Role.RadioButton) { choose(a) }.heightIn(min = 56.dp).padding(horizontal = 16.dp, vertical = 8.dp),
            Arrangement.spacedBy(14.dp), Alignment.CenterVertically,
        ) {
            RadioButton(a == age, null)
            Text(a.years.replaceFirstChar(Char::uppercase), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurface)
        }
    }
}

/** Two columns of categories in their own colour; what was not picked is quiet as soon as something is. */
@Composable
private fun CategoryChoice(catalog: Catalog, chosen: Set<String>, change: (Set<String>) -> Unit) {
    Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
        catalog.categories.chunked(2).forEach { pair ->
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                pair.forEach { c ->
                    val on = c.id in chosen
                    val look = CategoryLook.of(c.id)
                    Row(
                        Modifier.weight(1f).clip(MaterialTheme.shapes.medium).background(if (on) look.field(0, extra.dark) else MaterialTheme.colorScheme.surface)
                            .border(1.dp, if (on) Color.Transparent else MaterialTheme.colorScheme.outlineVariant, MaterialTheme.shapes.medium)
                            .toggleable(on, role = Role.Checkbox) { change(if (it) chosen + c.id else chosen - c.id) }.heightIn(min = 72.dp).padding(horizontal = 12.dp, vertical = 10.dp),
                        Arrangement.spacedBy(10.dp), Alignment.CenterVertically,
                    ) {
                        Picture(look.icon, tint = if (on) Color.White else look.mark(extra.dark))
                        Text(c.name, Modifier.weight(1f), style = MaterialTheme.typography.labelMedium, color = if (on) Color.White else MaterialTheme.colorScheme.onSurface)
                        if (on) Box(Modifier.size(20.dp).background(Color.White.copy(alpha = 0.22f), CircleShape), Alignment.Center) { Picture(R.drawable.ic_check, size = 13.dp, tint = Color.White) }
                    }
                }
                if (pair.size == 1) Spacer(Modifier.weight(1f))
            }
        }
    }
}

/** Who is reading? */
@Composable
fun ProfilesScreen(profiles: List<Profile>, active: String?, back: () -> Unit, choose: (String) -> Unit, edit: (String) -> Unit, add: () -> Unit) = Page("Wie leest er?", back) {
    Group {
        profiles.forEach { p ->
            Item(
                p.name, if (p.id == active) "Leest nu" else null, onClick = { choose(p.id) }, leading = { Initial(p.name, 44.dp) },
                end = { RoundButton(R.drawable.ic_edit, "${p.name} aanpassen", { edit(p.id) }, tint = MaterialTheme.colorScheme.onSurfaceVariant) },
            )
        }
    }
    Spacer(Modifier.height(16.dp))
    QuietButton("Nieuw profiel", add, icon = R.drawable.ic_plus)
    Text("Iedereen houdt zijn eigen feitjes, niveau en quizzen.", Modifier.padding(top = 12.dp, start = 4.dp), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
}
