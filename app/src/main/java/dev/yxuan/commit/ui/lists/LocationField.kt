package dev.yxuan.commit.ui.lists

import android.content.Context
import android.content.Intent
import android.widget.Toast
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import dev.yxuan.commit.data.places.PlaceSearch
import dev.yxuan.commit.domain.Place
import dev.yxuan.commit.domain.Places
import dev.yxuan.commit.ui.components.CommitTextField
import dev.yxuan.commit.ui.components.TextAction
import dev.yxuan.commit.ui.theme.Commit
import dev.yxuan.commit.ui.theme.SquircleShape
import kotlinx.coroutines.delay
import kotlin.coroutines.cancellation.CancellationException

/** Opens [place] in Google Maps (the app if installed, else the browser). */
fun openInMaps(context: Context, place: Place) {
    runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Places.mapsUrl(place).toUri())) }
        .onFailure { Toast.makeText(context, "Nothing here can open a map link", Toast.LENGTH_SHORT).show() }
}

private sealed interface Suggestions {
    data object Hidden : Suggestions
    data object Searching : Suggestions
    data class Found(val places: List<Place>) : Suggestions
    data object Failed : Suggestions
}

/**
 * The location box: type to get suggestions in a scrolling list under it, and pick one to keep its
 * address. Text that matches nothing is kept as typed. [value] is null when the box is empty.
 */
@Composable
fun LocationField(value: Place?, onValueChange: (Place?) -> Unit, modifier: Modifier = Modifier, nearby: Place? = null) {
    val c = Commit.colors
    val t = Commit.type
    val context = LocalContext.current
    val focus = LocalFocusManager.current
    // What the user is searching for; null until they type (opening a saved place doesn't search).
    var query by remember { mutableStateOf<String?>(null) }
    var found by remember { mutableStateOf<Suggestions>(Suggestions.Hidden) }
    var picking by rememberSaveable { mutableStateOf(false) }
    var picks by remember { mutableIntStateOf(0) }
    val keyboard = LocalSoftwareKeyboardController.current
    // Back from the map, the dialog's window hands focus to its first field and raises the keyboard
    // over Save. Let that happen, then put both away.
    LaunchedEffect(picks) {
        if (picks == 0) return@LaunchedEffect
        delay(250)
        focus.clearFocus()
        keyboard?.hide()
    }

    // Restarted on every keystroke, so only the text that stays put for a moment is searched, and
    // answers for older text are dropped.
    LaunchedEffect(query) {
        val q = query?.trim().orEmpty()
        if (q.length < PlaceSearch.MIN_QUERY) {
            found = Suggestions.Hidden
            return@LaunchedEffect
        }
        delay(350)
        if (found !is Suggestions.Found) found = Suggestions.Searching
        found = try {
            Suggestions.Found(PlaceSearch.suggest(q))
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            Suggestions.Failed
        }
    }

    Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
        val shown = value?.let(Places::fullAddress).orEmpty()
        CommitTextField(
            value = shown,
            onValueChange = { typed ->
                val text = typed.replace("\n", " ")
                if (text != shown) {
                    onValueChange(if (text.isEmpty()) null else Place(text))
                    query = text
                }
            },
            label = "Location",
            placeholder = "Search for a place",
            singleLine = false, // a full address wraps
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words, imeAction = ImeAction.Done),
        )

        when (val s = found) {
            Suggestions.Hidden -> Unit
            Suggestions.Searching -> Text("Searching…", style = t.meta, color = c.muted)
            Suggestions.Failed -> Text("Couldn't search. What you typed will be saved as it is.", style = t.meta, color = c.muted)
            is Suggestions.Found -> if (s.places.isEmpty()) {
                Text("No matches. What you typed will be saved as it is.", style = t.meta, color = c.muted)
            } else {
                // A plain scrolling column: the dialog already scrolls, so a lazy list can't nest here.
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(SquircleShape(Commit.shapes.field))
                        .background(c.fill)
                        .heightIn(max = 216.dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    s.places.forEach { place ->
                        Column(
                            Modifier
                                .fillMaxWidth()
                                .clickable(role = Role.Button) {
                                    onValueChange(place)
                                    query = null
                                    found = Suggestions.Hidden
                                    focus.clearFocus() // done searching: the keyboard goes too
                                }
                                .heightIn(min = 48.dp)
                                .padding(horizontal = 14.dp, vertical = 8.dp),
                        ) {
                            Text(place.name, style = t.body, color = c.ink, maxLines = 1, overflow = TextOverflow.Ellipsis)
                            place.address?.let { Text(it, style = t.meta, color = c.muted, maxLines = 2, overflow = TextOverflow.Ellipsis) }
                        }
                    }
                }
                Text("Suggestions from Photon, © OpenStreetMap contributors", style = t.micro, color = c.muted)
            }
        }
        if (value?.lat != null && value.lng != null) {
            PlacePreview(value.lat, value.lng, onClick = { focus.clearFocus(); picking = true })
        }
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            TextAction(if (value?.lat != null) "Move pin" else "Pick on map", onClick = { focus.clearFocus(); picking = true })
            if (value != null && value.name.isNotBlank()) {
                TextAction("Open in Google Maps", onClick = { openInMaps(context, value) })
            }
        }
    }

    if (picking) {
        PlacePicker(
            initial = value,
            nearby = nearby,
            onDismiss = { picking = false },
            onPick = { place ->
                onValueChange(place)
                query = null // the map answered; don't search for the name it filled in
                found = Suggestions.Hidden
                picking = false
                picks++
            },
        )
    }
}
