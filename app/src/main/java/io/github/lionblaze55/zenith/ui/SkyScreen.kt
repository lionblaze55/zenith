/*
 * The main screen: the sky, full screen, with a few glass controls floating over it.
 *
 *   top        where you are, and the sky's time when it isn't "now"
 *   centre     while pointing: a ring, and the name of what's in it
 *   bottom     Search, Tonight, Time, Layers, Settings, and the pointing button
 *
 * Panels (object card, time, layers) slide up over the sky; Search, Tonight and Settings
 * are full pages. Back closes whatever is open.
 */
package io.github.lionblaze55.zenith.ui

import android.Manifest
import android.widget.Toast
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculateCentroid
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Explore
import androidx.compose.material.icons.rounded.GpsFixed
import androidx.compose.material.icons.rounded.Layers
import androidx.compose.material.icons.rounded.LocationOn
import androidx.compose.material.icons.rounded.NightsStay
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.RemoveRedEye
import androidx.compose.material.icons.rounded.Schedule
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.ZoomInMap
import androidx.compose.material.icons.rounded.ZoomOutMap
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.positionChange
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLifecycleOwner
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import io.github.lionblaze55.zenith.ZenithApp
import io.github.lionblaze55.zenith.astro.Body
import io.github.lionblaze55.zenith.astro.Ephemeris
import io.github.lionblaze55.zenith.astro.Frames
import io.github.lionblaze55.zenith.astro.Time
import io.github.lionblaze55.zenith.render.FrameInput
import io.github.lionblaze55.zenith.render.FrameOutput
import io.github.lionblaze55.zenith.render.Projector
import io.github.lionblaze55.zenith.data.Locator
import io.github.lionblaze55.zenith.data.Place
import io.github.lionblaze55.zenith.data.SkyCatalog
import io.github.lionblaze55.zenith.objects.SkyObjects
import io.github.lionblaze55.zenith.sky.Orientation
import io.github.lionblaze55.zenith.sky.CameraFov
import io.github.lionblaze55.zenith.sky.SkyController
import io.github.lionblaze55.zenith.sky.SkySurfaceView
import kotlinx.coroutines.launch

enum class Page { NONE, SEARCH, TONIGHT, SETTINGS, LOCATION, ABOUT, HELP }
enum class Panel { NONE, TIME, LAYERS }

/**
 * Screenshot tests draw the screen over a still picture of the sky (rendered by the same
 * renderer on a computer) instead of the live OpenGL view; see app/src/screens/.
 */
class Backdrop(val image: ImageBitmap, val refraction: Boolean = true)

@Composable
fun SkyScreen(
    app: ZenithApp,
    catalog: SkyCatalog,
    backdrop: Backdrop? = null,
    startPage: Page = Page.NONE,
    startPanel: Panel = Panel.NONE,
    setup: (SkyController) -> Unit = {},
) {
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    val store = app.settings
    val settings = store.value
    val orientation = remember { Orientation(ctx) }
    val context = LocalContext.current
    val sky = remember { SkyController(catalog, store, orientation, scope, CameraFov.backCamera(context)) }
    val locator = remember { Locator(ctx) }
    val view = remember { SkySurfaceView(ctx, catalog, settings.look.labelScale) }
    var page by rememberSaveable { mutableStateOf(startPage) }
    var panel by rememberSaveable { mutableStateOf(startPanel) }
    remember { setup(sky); 0 }
    var locating by remember { mutableStateOf(false) }
    var locationDenied by remember { mutableStateOf(false) }
    var locatedAt by remember { mutableStateOf(0L) }
    // Location opens from the top bar and from Settings; closing it goes back to where you were.
    var locationFrom by rememberSaveable { mutableStateOf(Page.NONE) }
    var compassHintDismissed by remember { mutableStateOf(false) }

    // Where we are: the phone's location, a chosen place, or a guess from the time zone.
    val place = remember(settings.autoLocation, settings.manualPlace, settings.lastPlace) {
        (if (settings.autoLocation) settings.lastPlace else settings.manualPlace)
            ?: settings.lastPlace ?: Locator.guessFromTimeZone()
    }
    LaunchedEffect(place) { sky.setLocation(place) }

    /** Asks the phone where it is. [asked]: you pressed "Use my location", so switch to it and say if it fails. */
    fun refreshLocation(asked: Boolean) {
        if (!locator.hasPermission() || locating) return
        locating = true
        scope.launch {
            val loc = locator.current()
            if (loc == null) {
                if (asked) Toast.makeText(ctx, "Couldn't find your location. Is location turned on?", Toast.LENGTH_LONG).show()
            } else {
                locatedAt = System.currentTimeMillis()
                val name = locator.nameOf(loc.latitude, loc.longitude) ?: "%.2f°, %.2f°".format(loc.latitude, loc.longitude)
                store.update { it.copy(lastPlace = Place(loc.latitude, loc.longitude, name), autoLocation = it.autoLocation || asked) }
            }
            locating = false
        }
    }
    val askLocation = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        locationDenied = !granted
        if (granted) refreshLocation(asked = true) else {
            Toast.makeText(ctx, "Without your location, pick a place instead", Toast.LENGTH_LONG).show()
            page = Page.LOCATION
        }
    }
    LaunchedEffect(Unit) {
        if (settings.autoLocation && locator.hasPermission()) refreshLocation(asked = false)
        if (settings.startPointing && sky.canPoint && settings.seenWelcome) sky.switchPointing(true)
    }

    // Pause the GL thread and the sensors with the app.
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val obs = LifecycleEventObserver { _, e ->
            when (e) {
                Lifecycle.Event.ON_PAUSE -> { view.onPause(); sky.onPause() }
                Lifecycle.Event.ON_RESUME -> {
                    view.onResume(); sky.onResume()
                    // Back after a while, maybe somewhere else: check where we are again.
                    if (locatedAt > 0 && System.currentTimeMillis() - locatedAt > 3_600_000L && store.value.autoLocation) refreshLocation(asked = false)
                }
                else -> {}
            }
        }
        lifecycle.addObserver(obs)
        onDispose { lifecycle.removeObserver(obs); orientation.stop() }
    }

    // The frame loop: redraw every frame while anything moves, once a second otherwise.
    var touched by remember { mutableStateOf(0) }
    var screenSize by remember { mutableStateOf(IntSize(1, 1)) }
    LaunchedEffect(view) {
        view.onFrame = { sky.lastFrame = it }
        var lastDraw = 0L
        var lastSettings = store.value
        var lastTouch = -1
        var skip = false
        while (true) {
            withFrameNanos { t ->
                val s = store.value
                val changed = s !== lastSettings || touched != lastTouch
                if (changed || sky.animating || t - lastDraw > 1_000_000_000L) {
                    skip = !skip
                    if (!(s.batterySaver && skip && !changed)) {
                        val input = sky.frame(t)
                        if (backdrop == null) view.submit(input)
                        else sky.lastFrame = stillFrame(input, screenSize, backdrop.refraction)
                        lastDraw = t
                    }
                    lastSettings = s; lastTouch = touched
                }
            }
        }
    }

    val touchSlop = LocalViewConfiguration.current.touchSlop
    val doubleTapMs = LocalViewConfiguration.current.doubleTapTimeoutMillis
    var lastTapAt by remember { mutableStateOf(0L) }
    var lastTapPos by remember { mutableStateOf(Offset.Zero) }
    Box(Modifier.fillMaxSize().onSizeChanged { screenSize = it }) {
        // (No background here: the GL view is a SurfaceView behind the window, seen through it.)
        if (backdrop == null) AndroidView({ view }, Modifier.fillMaxSize())
        else Image(backdrop.image, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)

        // Gestures: drag to look around, pinch to zoom, tap to select.
        Box(
            Modifier.fillMaxSize().pointerInput(Unit) {
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    sky.stopMotion()
                    val tracker = VelocityTracker()
                    tracker.addPosition(down.uptimeMillis, down.position)
                    var moved = false
                    var multi = false
                    var pinching = false
                    while (true) {
                        val event = awaitPointerEvent(PointerEventPass.Main)
                        val pressed = event.changes.filter { it.pressed }
                        // Fingers came apart: let the zoom coast to a stop.
                        if (pinching && pressed.size < 2) { sky.endPinch(); pinching = false }
                        if (pressed.isEmpty()) break
                        if (pressed.size >= 2) {
                            multi = true
                            pinching = true
                            val zoom = event.calculateZoom()
                            val centroid = event.calculateCentroid()
                            if (zoom != 1f) sky.zoomBy(zoom, centroid.x, centroid.y)
                            // Two-finger panning only when not following (zooming keeps the lock).
                            val pan = event.calculatePan()
                            if (!sky.pointing && !sky.following && pan.getDistance() > 1.5f) sky.drag(pan.x, pan.y)
                        } else if (!multi) {
                            val c = pressed[0]
                            if (!moved && (c.position - down.position).getDistance() > touchSlop) moved = true
                            if (moved) sky.drag(c.positionChange().x, c.positionChange().y)
                            tracker.addPosition(c.uptimeMillis, c.position)
                        }
                        event.changes.forEach { it.consume() }
                        touched++
                    }
                    if (!moved && !multi) {
                        // A second tap soon after, near the first, is a double tap: follow and zoom.
                        val now = down.uptimeMillis
                        if (now - lastTapAt < doubleTapMs && (down.position - lastTapPos).getDistance() < 48 * density) {
                            sky.doubleTap(down.position.x, down.position.y, density)
                            lastTapAt = 0L
                        } else {
                            sky.tap(down.position.x, down.position.y, density)
                            lastTapAt = now; lastTapPos = down.position
                        }
                    } else if (moved && !multi) { val v = tracker.calculateVelocity(); sky.fling(v.x, v.y) }
                    touched++
                }
            },
        )

        // Centre ring while pointing, with the name of what's in it.
        val r = sky.readout
        AnimatedVisibility(sky.pointing, Modifier.align(Alignment.Center), enter = fadeIn(), exit = fadeOut()) {
            Box(contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(64.dp)) {
                    drawCircle(p.text.copy(alpha = 0.55f), radius = size.minDimension / 2 - 2.dp.toPx(), style = Stroke(1.4.dp.toPx()))
                }
                if (r.centreName.isNotEmpty() && sky.selection == null && !sky.aligning) {
                    Column(Modifier.padding(top = 128.dp), horizontalAlignment = Alignment.CenterHorizontally) {
                        Pill(r.centreName, onClick = { r.centre?.let { sky.select(it) } })
                        Spacer(Modifier.height(4.dp))
                        Text(r.centreKind, style = MaterialTheme.typography.labelMedium, color = p.textDim)
                    }
                }
            }
        }

        val guessed = settings.lastPlace == null && (settings.autoLocation || settings.manualPlace == null)
        TopBar(sky, place, locating, guessed, onPlace = { locationFrom = Page.NONE; page = Page.LOCATION }, onTime = { panel = Panel.TIME },
            compassHint = r.compassOff && !compassHintDismissed && !sky.aligning, onDismissHint = { compassHintDismissed = true }, onChange = { touched++ })

        // Bottom: the object card, or the controls.
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(bottom = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            AnimatedVisibility(sky.aligning) { AlignBar(sky) }
            Row(Modifier.fillMaxWidth().padding(horizontal = 16.dp), verticalAlignment = Alignment.CenterVertically) {
                if (sky.selection != null) {
                    // The object card covers the bottom bar, so its main buttons stay within reach here.
                    RoundButton(Icons.Rounded.Search, "Search", size = 46.dp) { page = Page.SEARCH }
                    Spacer(Modifier.width(8.dp))
                    RoundButton(Icons.Rounded.Schedule, "Time", size = 46.dp) { panel = Panel.TIME }
                    Spacer(Modifier.width(8.dp))
                    RoundButton(Icons.Rounded.Layers, "Layers", size = 46.dp) { panel = Panel.LAYERS }
                } else {
                    val night = settings.look.nightMode
                    RoundButton(Icons.Rounded.RemoveRedEye, if (night) "Turn night vision off" else "Turn night vision on", active = night, size = 46.dp) {
                        store.updateLook { it.copy(nightMode = !night) }
                    }
                    if (sky.pointing && !sky.aligning) {
                        Spacer(Modifier.width(8.dp))
                        Pill("Line up", Icons.Rounded.SwapHoriz, accent = sky.aligned, onClick = { sky.startAligning() })
                    }
                }
                Spacer(Modifier.weight(1f))
                // Back to the natural zoom, from zoomed in or from the wide fisheye view.
                AnimatedVisibility(sky.zoomedAway, enter = fadeIn() + scaleIn(initialScale = 0.85f), exit = fadeOut() + scaleOut(targetScale = 0.85f)) {
                    RoundButton(if (sky.fov > sky.defaultFov) Icons.Rounded.ZoomInMap else Icons.Rounded.ZoomOutMap, "Reset zoom", size = 46.dp) { sky.resetZoom(); touched++ }
                }
                Spacer(Modifier.width(10.dp))
                if (sky.canPoint) {
                    RoundButton(Icons.Rounded.Explore, if (sky.pointing) "Stop pointing" else "Point at the sky", active = sky.pointing, size = 54.dp) {
                        sky.switchPointing(!sky.pointing); touched++
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            AnimatedContent(sky.selection != null, label = "bottom",
                modifier = Modifier.onGloballyPositioned { c ->
                    // Keep a followed object in the middle of the sky that's left above the card.
                    val top = c.positionInRoot().y
                    val topBar = 64 * density
                    val visibleCentre = (topBar + top) / 2f
                    sky.focusOffsetPx = if (sky.selection != null) (screenSize.height / 2f - visibleCentre).coerceAtLeast(0f) else 0f
                },
                transitionSpec = {
                (slideInVertically(tween(300)) { it / 2 } + fadeIn(tween(220))) togetherWith (slideOutVertically(tween(220)) { it / 2 } + fadeOut(tween(160)))
            }) { selected ->
                if (selected) ObjectCard(sky, onClose = { sky.close(); touched++ }) else BottomBar(
                    onSearch = { page = Page.SEARCH }, onTonight = { page = Page.TONIGHT },
                    onTime = { panel = Panel.TIME }, onLayers = { panel = Panel.LAYERS }, onSettings = { page = Page.SETTINGS },
                    timeActive = !sky.isLive,
                )
            }
        }

        TimePanel(panel == Panel.TIME, sky, onDismiss = { panel = Panel.NONE }, onChange = { touched++ })
        LayersSheet(panel == Panel.LAYERS, store, onDismiss = { panel = Panel.NONE })

        FullPage(page == Page.SEARCH) { SearchPage(sky, onClose = { page = Page.NONE }, onPick = { sky.findAndShow(it); page = Page.NONE; touched++ }) }
        FullPage(page == Page.TONIGHT) {
            TonightPage(sky, onClose = { page = Page.NONE }, onShow = { sky.findAndShow(it); page = Page.NONE; touched++ })
        }
        FullPage(page == Page.SETTINGS) {
            SettingsPage(store, sky, onClose = { page = Page.NONE }, onLocation = { locationFrom = Page.SETTINGS; page = Page.LOCATION },
                onAbout = { page = Page.ABOUT }, onHelp = { page = Page.HELP })
        }
        FullPage(page == Page.LOCATION) {
            LocationPage(store, locator, place, locationDenied, onClose = { page = locationFrom }, onUseDevice = {
                if (locator.hasPermission()) refreshLocation(asked = true) else askLocation.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
            })
        }
        FullPage(page == Page.ABOUT) { AboutPage(onClose = { page = Page.SETTINGS }) }
        FullPage(page == Page.HELP) { HelpPage(sky.canPoint, onClose = { page = Page.SETTINGS }) }

        if (!settings.seenWelcome) {
            Welcome(canPoint = sky.canPoint, onLocation = {
                store.update { it.copy(seenWelcome = true) }
                askLocation.launch(Manifest.permission.ACCESS_COARSE_LOCATION)
                if (sky.canPoint) sky.switchPointing(true)
            }, onSkip = {
                store.update { it.copy(seenWelcome = true) }
                locationFrom = Page.NONE; page = Page.LOCATION
            })
        } else {
            UpdatePrompt(settings) { store.update { it.copy(checkUpdates = false) } }
        }

        BackHandler(page != Page.NONE || panel != Panel.NONE || sky.aligning || sky.selection != null) {
            when {
                page == Page.ABOUT || page == Page.HELP -> page = Page.SETTINGS
                page == Page.LOCATION -> page = locationFrom
                page != Page.NONE -> page = Page.NONE
                panel != Panel.NONE -> panel = Panel.NONE
                sky.aligning -> sky.stopAligning()
                else -> sky.close()
            }
        }
    }
}

/** What the renderer would report for [input], worked out without drawing (for screenshots). */
private fun stillFrame(input: FrameInput, size: IntSize, refraction: Boolean): FrameOutput {
    val jd = Time.jdUt(input.epochMs)
    val world = Frames.worldMatrix(jd, input.observer.lat, input.observer.lon)
    val bodies = Ephemeris.all(jd, input.observer)
    val sun = world * bodies.first { it.body == Body.SUN }.dir
    return FrameOutput(Projector(world, input.view, input.fovDeg, size.width, size.height, refraction), bodies, 7.0,
        sun.lat() * 57.29578, input.epochMs)
}

@Composable
private fun TopBar(sky: SkyController, place: Place, locating: Boolean, guessed: Boolean, onPlace: () -> Unit, onTime: () -> Unit,
                   compassHint: Boolean, onDismissHint: () -> Unit, onChange: () -> Unit) {
    val ctx = LocalContext.current
    val p = LocalPalette.current
    val r = sky.readout
    Column(Modifier.fillMaxWidth().statusBarsPadding().padding(horizontal = 14.dp, vertical = 8.dp)) {
        Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.SpaceBetween, verticalAlignment = Alignment.CenterVertically) {
            Pill(if (locating) "Locating…" else if (guessed) "${place.name}?" else place.name.ifEmpty { "Choose location" }, Icons.Rounded.LocationOn,
                Modifier.weight(1f, fill = false), onClick = onPlace)
            Spacer(Modifier.width(10.dp))
            // Heading and altitude: where the middle of the screen points.
            Glass(shape = CircleShape) {
                Row(Modifier.padding(horizontal = 14.dp, vertical = 9.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text(SkyObjects.compass(r.heading), style = MaterialTheme.typography.labelLarge.copy(fontWeight = FontWeight.SemiBold), color = p.text)
                    Spacer(Modifier.width(6.dp))
                    Text("${Format.degrees(r.heading)} · ${Format.degrees(kotlin.math.abs(r.altitude))}${if (r.altitude < -0.5) "↓" else "↑"}", style = MaterialTheme.typography.labelMedium, color = p.textDim)
                }
            }
        }
        AnimatedVisibility(!sky.isLive, enter = fadeIn() + scaleIn(initialScale = 0.9f), exit = fadeOut() + scaleOut(targetScale = 0.9f)) {
            Row(Modifier.padding(top = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                val t = r.epochMs
                Pill("${Format.dayShort(t)} · ${Format.time(ctx, t)}" + if (Format.year(t) != Format.year(sky.now())) " · ${Format.year(t)}" else "",
                    Icons.Rounded.Schedule, Modifier.weight(1f, fill = false), accent = true, onClick = onTime)
                Spacer(Modifier.width(8.dp))
                // A running time-lapse can be paused without opening the time panel.
                if (sky.timeRate != 1.0) {
                    val stopped = sky.timeRate == 0.0
                    RoundButton(if (stopped) Icons.Rounded.PlayArrow else Icons.Rounded.Pause, if (stopped) "Run time" else "Stop time", size = 42.dp) {
                        sky.setRate(if (stopped) 1.0 else 0.0); onChange()
                    }
                    Spacer(Modifier.width(8.dp))
                }
                Pill("Now", onClick = { sky.goLive(); onChange() })
            }
        }
        // While following, a small chip says so; tapping it lets go.
        AnimatedVisibility(sky.following && sky.selection != null, Modifier.align(Alignment.CenterHorizontally),
            enter = fadeIn() + scaleIn(initialScale = 0.9f), exit = fadeOut() + scaleOut(targetScale = 0.9f)) {
            Pill("Following ${sky.selection?.let { sky.objects.name(it) } ?: ""}  ✕", Icons.Rounded.GpsFixed, Modifier.padding(top = 8.dp),
                accent = true, onClick = { sky.unfollow() })
        }
        AnimatedVisibility(compassHint, Modifier.align(Alignment.CenterHorizontally), enter = fadeIn(), exit = fadeOut()) {
            Pill("Compass is off: wave the phone in a figure 8  ✕", Icons.Rounded.Explore, Modifier.padding(top = 8.dp), accent = true, onClick = onDismissHint)
        }
    }
}

/** Instructions and buttons while lining the sky up by hand in pointing mode. */
@Composable
private fun AlignBar(sky: SkyController) {
    val p = LocalPalette.current
    Glass(Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(horizontal = 14.dp).padding(bottom = 12.dp), strong = true) {
        Column(Modifier.padding(start = 18.dp, end = 18.dp, top = 16.dp, bottom = 12.dp)) {
            Text("Line up the sky", style = MaterialTheme.typography.titleMedium)
            Spacer(Modifier.height(4.dp))
            Text("Point at the Moon or a bright star you know, then drag sideways until Zenith's one sits on top of it. " +
                "It stays lined up until you close Zenith.", style = MaterialTheme.typography.bodyMedium, color = p.textDim)
            Spacer(Modifier.height(10.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Spacer(Modifier.weight(1f))
                if (sky.aligned) { Pill("Reset", onClick = { sky.resetAlignment() }); Spacer(Modifier.width(8.dp)) }
                Pill("Done", accent = true, onClick = { sky.stopAligning() })
            }
        }
    }
}

@Composable
private fun BottomBar(onSearch: () -> Unit, onTonight: () -> Unit, onTime: () -> Unit, onLayers: () -> Unit, onSettings: () -> Unit, timeActive: Boolean) {
    Glass(Modifier.widthIn(max = 520.dp).fillMaxWidth().padding(horizontal = 14.dp), RoundedCornerShape(30.dp)) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp), horizontalArrangement = Arrangement.SpaceEvenly) {
            BarItem(Icons.Rounded.Search, "Search", onClick = onSearch)
            BarItem(Icons.Rounded.NightsStay, "Tonight", onClick = onTonight)
            BarItem(Icons.Rounded.Schedule, "Time", active = timeActive, onClick = onTime)
            BarItem(Icons.Rounded.Layers, "Layers", onClick = onLayers)
            BarItem(Icons.Rounded.Tune, "Settings", onClick = onSettings)
        }
    }
}

@Composable
private fun BarItem(icon: ImageVector, label: String, active: Boolean = false, onClick: () -> Unit) {
    val p = LocalPalette.current
    Column(
        Modifier.clip(RoundedCornerShape(20.dp)).quietClick(onClick).padding(horizontal = 10.dp, vertical = 7.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Icon(icon, label, tint = if (active) p.accent else p.text, modifier = Modifier.size(23.dp))
        Spacer(Modifier.height(3.dp))
        Text(label, style = MaterialTheme.typography.labelMedium, color = if (active) p.accent else p.textDim)
    }
}

/** A full-screen page that fades and rises in over the sky. */
@Composable
private fun FullPage(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(visible, enter = fadeIn(tween(220)) + slideInVertically(tween(280)) { it / 12 },
        exit = fadeOut(tween(180)) + slideOutVertically(tween(200)) { it / 12 }) {
        Box(Modifier.fillMaxSize().background(LocalPalette.current.page.copy(alpha = 0.96f)).quietClick {}) { content() }
    }
}
