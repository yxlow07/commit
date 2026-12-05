package dev.yxuan.commit.ui.lists

import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.MyLocation
import androidx.compose.material.icons.filled.Place as PinIcon
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.DialogWindowProvider
import androidx.core.view.WindowCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import dev.yxuan.commit.data.places.CurrentLocation
import dev.yxuan.commit.data.places.PlaceSearch
import dev.yxuan.commit.domain.Place
import dev.yxuan.commit.domain.Places
import dev.yxuan.commit.ui.components.CommitTextField
import dev.yxuan.commit.ui.components.PrimaryButton
import dev.yxuan.commit.ui.components.TextAction
import dev.yxuan.commit.ui.theme.Commit
import dev.yxuan.commit.ui.theme.SquircleShape
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import org.maplibre.android.MapLibre
import org.maplibre.android.camera.CameraPosition
import org.maplibre.android.camera.CameraUpdateFactory
import org.maplibre.android.geometry.LatLng
import org.maplibre.android.maps.MapLibreMap
import org.maplibre.android.maps.MapLibreMapOptions
import org.maplibre.android.maps.MapView
import org.maplibre.android.maps.Style
import org.maplibre.android.style.layers.FillExtrusionLayer
import org.maplibre.android.style.layers.Property
import org.maplibre.android.style.layers.PropertyFactory
import kotlin.coroutines.cancellation.CancellationException
import kotlin.math.abs

private const val PLACE_ZOOM = 15.0
private const val AREA_ZOOM = 12.0
private const val WORLD_ZOOM = 1.0

/** Further out than this a pin could mean anywhere in a region, so it can't be used yet. */
private const val MIN_PIN_ZOOM = 9.0

/**
 * A MapLibre map over OpenFreeMap's tiles (OpenStreetMap data, no key), light or dark with the
 * theme. [attribution] shows the map's own credit button; where it's off, credit the map nearby.
 */
@Composable
private fun OsmMap(
    start: LatLng,
    zoom: Double,
    gestures: Boolean,
    attribution: Boolean,
    modifier: Modifier = Modifier,
    onReady: (MapLibreMap) -> Unit = {},
) {
    val context = LocalContext.current
    val style = "https://tiles.openfreemap.org/styles/" + if (Commit.colors.isDark) "fiord" else "liberty"
    val ready by rememberUpdatedState(onReady)
    val view = remember {
        MapLibre.getInstance(context.applicationContext)
        val options = MapLibreMapOptions.createFromAttributes(context)
            // A texture, not a surface: it clips to our corners and scrolls with the dialog.
            .textureMode(true)
            .camera(CameraPosition.Builder().target(start).zoom(zoom).build())
            .attributionEnabled(attribution)
            .logoEnabled(attribution)
            .compassEnabled(false)
            .rotateGesturesEnabled(false)
            .tiltGesturesEnabled(false)
        MapView(context, options).apply { onCreate(null) }
    }
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(view, lifecycle) {
        // Adding the observer replays the events so far, which starts the map.
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_START -> view.onStart()
                Lifecycle.Event.ON_RESUME -> view.onResume()
                Lifecycle.Event.ON_PAUSE -> view.onPause()
                Lifecycle.Event.ON_STOP -> view.onStop()
                else -> Unit
            }
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.RESUMED)) view.onPause()
            if (lifecycle.currentState.isAtLeast(Lifecycle.State.STARTED)) view.onStop()
            view.onDestroy()
        }
    }
    LaunchedEffect(view, style) {
        view.getMapAsync { map ->
            if (!gestures) map.uiSettings.setAllGesturesEnabled(false)
            map.setStyle(Style.Builder().fromUri(style)) { loaded ->
                // Seen from straight above, the 3D buildings are only dark blocks over the streets.
                loaded.layers.filterIsInstance<FillExtrusionLayer>().forEach { it.setProperties(PropertyFactory.visibility(Property.NONE)) }
            }
            ready(map)
        }
    }
    AndroidView(factory = { view }, modifier = modifier)
}

/** The pin, with its tip on the exact middle of the map. */
@Composable
private fun BoxScope.CentrePin() {
    Icon(
        Icons.Filled.PinIcon, contentDescription = null, tint = Commit.colors.danger,
        modifier = Modifier.align(Alignment.Center).offset(y = (-17).dp).size(40.dp),
    )
}

/**
 * A still map of a saved spot, for the item dialog. It takes no gestures, so swiping over it still
 * scrolls the dialog; tapping it opens the picker.
 */
@Composable
internal fun PlacePreview(lat: Double, lng: Double, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val c = Commit.colors
    Column(modifier, verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Box(Modifier.fillMaxWidth().height(148.dp).clip(SquircleShape(Commit.shapes.field)).background(c.fill)) {
            androidx.compose.runtime.key(lat, lng, c.isDark) {
                OsmMap(LatLng(lat, lng), PLACE_ZOOM, gestures = false, attribution = false, modifier = Modifier.fillMaxSize())
            }
            CentrePin()
            // On top of the map, so it gets the touches.
            Box(
                Modifier.fillMaxSize()
                    .clickable(role = Role.Button, onClick = onClick)
                    .semantics { contentDescription = "Map of this place. Move the pin" },
            )
        }
        Text("OpenFreeMap © OpenMapTiles Data from OpenStreetMap", style = Commit.type.micro, color = c.muted)
    }
}

private enum class Locating(val message: String) {
    Looking("Finding you…"),
    Off("Location is turned off on this phone."),
    NotFound("Couldn't find where you are. Try again in a moment."),
    Refused("Commit isn't allowed to use your location."),
}

private data class Spot(val lat: Double, val lng: Double, val zoom: Double)

private fun same(a: Double, b: Double) = abs(a - b) < 0.00002

/**
 * Full-screen map for choosing a spot: drag the map under the pin, or tap to bring a spot under it.
 * [initial] is what the location box holds; its name is kept, and filled from the map only when
 * empty. With no position yet the map opens on the typed name, else near [nearby], else the world.
 */
@Composable
internal fun PlacePicker(initial: Place?, nearby: Place?, onDismiss: () -> Unit, onPick: (Place) -> Unit) {
    val c = Commit.colors
    val t = Commit.type
    val saved = initial?.takeIf { it.lat != null && it.lng != null }
    val start = remember {
        when {
            saved != null -> Spot(saved.lat!!, saved.lng!!, PLACE_ZOOM)
            nearby?.lat != null && nearby.lng != null -> Spot(nearby.lat, nearby.lng, AREA_ZOOM)
            else -> Spot(20.0, 0.0, WORLD_ZOOM)
        }
    }
    var map by remember { mutableStateOf<MapLibreMap?>(null) }
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    // What the "my location" button has to say, if anything.
    var locating by remember { mutableStateOf<Locating?>(null) }
    var search by remember { mutableStateOf<Job?>(null) }

    // Choosing a spot by hand wins over a position still on its way.
    fun byHand() {
        search?.cancel()
        locating = null
    }

    fun centreOnMe() {
        val m = map ?: return
        if (locating == Locating.Looking) return
        if (!CurrentLocation.isOn(context)) {
            locating = Locating.Off
            return
        }
        locating = Locating.Looking
        search = scope.launch {
            val here = CurrentLocation.get(context)
            locating = if (here == null) Locating.NotFound else null
            if (here != null) {
                m.animateCamera(CameraUpdateFactory.newLatLngZoom(LatLng(here.first, here.second), maxOf(PLACE_ZOOM, m.cameraPosition.zoom)))
            }
        }
    }
    val askForLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestMultiplePermissions()) { granted ->
        if (granted.values.any { it }) centreOnMe() else locating = Locating.Refused
    }
    // Where the pin is now; updated when the map comes to rest.
    var spot by remember { mutableStateOf(start) }
    var near by remember { mutableStateOf<Pair<Spot, Place>?>(null) }
    var name by rememberSaveable { mutableStateOf(initial?.name.orEmpty()) }
    var named by rememberSaveable { mutableStateOf(initial?.name?.isNotBlank() == true) }
    // On a new place the map merely opens somewhere likely; nothing is chosen until it moves.
    val untouched = saved == null && same(spot.lat, start.lat) && same(spot.lng, start.lng)
    val usable = map != null && spot.zoom >= MIN_PIN_ZOOM && !untouched
    val unmoved = saved != null && same(spot.lat, saved.lat!!) && same(spot.lng, saved.lng!!)
    val nearHere = near?.takeIf { it.first == spot }?.second

    // A name typed without picking a suggestion: look there first.
    LaunchedEffect(map) {
        val m = map ?: return@LaunchedEffect
        val typed = initial?.name?.trim().orEmpty()
        if (saved != null || typed.length < PlaceSearch.MIN_QUERY) return@LaunchedEffect
        val hit = try {
            PlaceSearch.suggest(typed).firstOrNull { it.lat != null && it.lng != null }
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } ?: return@LaunchedEffect
        // Only if the map hasn't been moved while we were asking.
        if (spot == start) m.moveCamera(CameraUpdateFactory.newLatLngZoom(LatLng(hit.lat!!, hit.lng!!), PLACE_ZOOM))
    }

    // What's under the pin, asked only once it rests.
    LaunchedEffect(spot) {
        if (spot.zoom < MIN_PIN_ZOOM || unmoved || untouched) return@LaunchedEffect
        delay(600)
        val found = try {
            PlaceSearch.nearest(spot.lat, spot.lng)
        } catch (e: CancellationException) {
            throw e
        } catch (_: Exception) {
            null
        } ?: return@LaunchedEffect
        near = spot to found
        if (!named) name = found.name
    }

    Dialog(onDismissRequest = onDismiss, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        // This window draws under the system bars: dark icons over the light map.
        val view = LocalView.current
        SideEffect {
            (view.parent as? DialogWindowProvider)?.window?.let { window ->
                WindowCompat.getInsetsController(window, view).apply {
                    isAppearanceLightStatusBars = !c.isDark
                    isAppearanceLightNavigationBars = !c.isDark
                }
            }
        }
        Column(Modifier.fillMaxSize().background(c.surface).imePadding()) {
            Box(Modifier.weight(1f).fillMaxWidth()) {
                OsmMap(LatLng(start.lat, start.lng), start.zoom, gestures = true, attribution = true, modifier = Modifier.fillMaxSize()) { m ->
                    fun rest() {
                        val p = m.cameraPosition
                        p.target?.let { spot = Spot(it.latitude, it.longitude, p.zoom) }
                    }
                    m.addOnCameraIdleListener { rest() }
                    // Moving the map by hand ends a search for the phone, and clears its message.
                    m.addOnCameraMoveStartedListener { reason ->
                        if (reason == MapLibreMap.OnCameraMoveStartedListener.REASON_API_GESTURE) byHand()
                    }
                    m.addOnMapClickListener { at ->
                        byHand()
                        // From far out, a tap also comes closer.
                        val zoom = maxOf(m.cameraPosition.zoom, if (m.cameraPosition.zoom < MIN_PIN_ZOOM) m.cameraPosition.zoom + 3 else PLACE_ZOOM - 1)
                        m.animateCamera(CameraUpdateFactory.newLatLngZoom(at, zoom))
                        true
                    }
                    map = m
                }
                CentrePin()
                Box(
                    Modifier.statusBarsPadding().padding(12.dp).clip(SquircleShape(Commit.shapes.button)).background(c.surface),
                ) { TextAction("Cancel", onClick = onDismiss) }
                Box(
                    Modifier
                        .align(Alignment.BottomEnd)
                        .padding(12.dp)
                        .size(48.dp)
                        .clip(SquircleShape(Commit.shapes.button))
                        .background(c.surface)
                        .clickable(role = Role.Button) {
                            if (CurrentLocation.isAllowed(context)) centreOnMe() else askForLocation.launch(CurrentLocation.PERMISSIONS)
                        }
                        .semantics { contentDescription = "Centre on my location" },
                    contentAlignment = Alignment.Center,
                ) { Icon(Icons.Filled.MyLocation, contentDescription = null, tint = c.ink) }
            }
            Column(Modifier.fillMaxWidth().navigationBarsPadding().padding(20.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                CommitTextField(
                    value = name, onValueChange = { name = it; named = it.isNotBlank() }, label = "Name",
                    placeholder = "Name this place",
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Words),
                )
                Text(
                    when {
                        locating != null -> locating!!.message
                        spot.zoom < MIN_PIN_ZOOM -> "Zoom in, or tap the map, to place the pin."
                        untouched -> "Drag or tap the map to place the pin."
                        unmoved -> saved?.let(Places::readableAddress) ?: "Drag or tap the map to move the pin."
                        nearHere != null -> "Near " + listOfNotNull(nearHere.name, nearHere.address).joinToString(", ")
                        else -> "Drag or tap the map to move the pin."
                    },
                    style = t.meta, color = c.muted, minLines = 2, maxLines = 2, overflow = TextOverflow.Ellipsis,
                )
                if (locating == Locating.Refused) {
                    TextAction("Open settings", onClick = { CurrentLocation.openAppSettings(context) })
                }
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    PrimaryButton(
                        "Use this place",
                        enabled = usable && name.isNotBlank(),
                        modifier = Modifier.fillMaxWidth(),
                        onClick = {
                            // Not moved: keep the saved address and position, take only the name.
                            onPick(
                                if (unmoved) saved!!.copy(name = name.trim())
                                else Places.pinned(name.trim(), spot.lat, spot.lng, nearHere?.let { it.address ?: it.name }),
                            )
                        },
                    )
                }
            }
        }
    }
}
