/*
 * The main screen: the sky, full screen, with controls floating over it (SkyOverlay.kt).
 *
 * Panels (object card, time, layers) slide up over the sky; Search, Tonight, Settings and the rest
 * are full pages. Back closes whatever is open. To add a page: a name in [Page], a FullPage line in
 * [SkyScreen], and something that opens it.
 *
 * SkyController (sky/) decides what the sky shows. This file puts everything on screen and keeps the
 * sky drawn ([drawLoop]).
 */
package io.github.lionblaze55.zenith.ui

import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalViewConfiguration
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import io.github.lionblaze55.zenith.ZenithApp
import io.github.lionblaze55.zenith.astro.Ephemeris
import io.github.lionblaze55.zenith.astro.Frames
import io.github.lionblaze55.zenith.astro.Time
import io.github.lionblaze55.zenith.data.AppSettings
import io.github.lionblaze55.zenith.data.SettingsStore
import io.github.lionblaze55.zenith.data.SkyCatalog
import io.github.lionblaze55.zenith.learn.LESSONS
import io.github.lionblaze55.zenith.learn.Lesson
import io.github.lionblaze55.zenith.learn.writeFor
import io.github.lionblaze55.zenith.objects.SkyObject
import io.github.lionblaze55.zenith.render.FrameInput
import io.github.lionblaze55.zenith.render.FrameOutput
import io.github.lionblaze55.zenith.render.Projector
import io.github.lionblaze55.zenith.report.BugReport
import io.github.lionblaze55.zenith.sky.CameraFov
import io.github.lionblaze55.zenith.sky.LessonPlayer
import io.github.lionblaze55.zenith.sky.Orientation
import io.github.lionblaze55.zenith.sky.SkyController
import io.github.lionblaze55.zenith.sky.SkySurfaceView
import kotlin.math.max
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/** The full-screen page that's open. */
enum class Page { NONE, SEARCH, TONIGHT, LEARN, SETTINGS, LOCATION, ABOUT, HELP, REPORT }
/** The panel that's open. (The object card isn't one: it shows whenever something is selected.) */
enum class Panel { NONE, TIME, LAYERS }
/** What's at the bottom of the screen. */
private enum class Bottom { BAR, OBJECT, LESSON }

/**
 * Screenshot tests draw the screen over a still picture of the sky (rendered by the same
 * renderer on a computer) instead of the live OpenGL view; see app/src/screens/.
 */
class Backdrop(val image: ImageBitmap, val refraction: Boolean = true)

/** Only [app] and [catalog] are used in the app; the rest is for the screenshot tests. */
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
    val density = LocalDensity.current.density
    val scope = rememberCoroutineScope()
    val store = app.settings
    var page by rememberSaveable { mutableStateOf(startPage) }
    var panel by rememberSaveable { mutableStateOf(startPanel) }
    // Location opens from the top bar and from Settings; closing it goes back to where you were.
    var locationFrom by rememberSaveable { mutableStateOf(Page.NONE) }
    fun openLocation(from: Page) {
        locationFrom = from
        page = Page.LOCATION
    }

    val sky = remember { SkyController(catalog, store, Orientation(ctx), scope, CameraFov.backCamera(ctx)).also(setup) }
    var failure by remember { mutableStateOf<Throwable?>(null) }
    val view = remember {
        SkySurfaceView(ctx, catalog, store.value.look.labelScale, onFrame = { sky.lastFrame = it }, onFailure = { failure = it })
    }
    val location = rememberPhoneLocation(store, onRefused = { openLocation(Page.NONE) })
    LaunchedEffect(location.place) { sky.setLocation(location.place) }
    LaunchedEffect(Unit) { if (store.value.startPointing && store.value.seenWelcome) sky.switchPointing(true) }
    PauseWithApp(
        onPause = {
            view.onPause()
            sky.onPause()
        },
        onResume = {
            view.onResume()
            sky.onResume()
            location.refresh()
        },
    )

    val lesson = sky.lesson
    // Lessons about the sky have it to themselves; ones about the app need its buttons.
    val lessonAlone = lesson != null && !lesson.lesson.aboutTheApp
    fun start(which: Lesson) {
        page = Page.NONE
        panel = Panel.NONE
        store.update { it.copy(offeredLessons = true) }
        scope.launch {
            val room = sky.classroom()
            val written = withContext(Dispatchers.Default) { which.writeFor(room) } ?: return@launch
            sky.startLesson(written, onFinished = { points ->
                store.update { it.copy(lessons = it.lessons + (which.id to max(points, it.lessons[which.id] ?: 0))) }
            })
        }
    }
    SideEffect { lesson?.timeOpen = panel == Panel.TIME }

    // Bumped by anything that changes the sky while it's otherwise still, so it's redrawn.
    var changes by remember { mutableIntStateOf(0) }
    val changed: () -> Unit = { changes++ }
    var size by remember { mutableStateOf(IntSize(1, 1)) }
    LaunchedEffect(view) {
        drawLoop(sky, store, changes = { changes }, covered = { page != Page.NONE }) { frame ->
            if (backdrop == null) view.submit(frame) else sky.lastFrame = stillFrame(frame, size, backdrop.refraction)
        }
    }

    Box(Modifier.fillMaxSize().onSizeChanged { size = it }) {
        // (No background here: the GL view is a SurfaceView behind the window, seen through it.)
        if (backdrop == null) AndroidView({ view }, Modifier.fillMaxSize())
        else Image(backdrop.image, null, Modifier.fillMaxSize(), contentScale = ContentScale.FillBounds)
        Box(Modifier.fillMaxSize().skyGestures(sky, LocalViewConfiguration.current, density, changed))

        PointingRing(sky, Modifier.align(Alignment.Center))
        /** Of the card of a lesson about the app, which sits at the top. */
        var lessonHeight by remember { mutableIntStateOf(0) }
        val topHeight = if (lesson != null && !lessonAlone) lessonHeight else 0
        if (!lessonAlone) TopBar(
            sky, location, timeOpen = panel == Panel.TIME, onPlace = { openLocation(Page.NONE) }, onTime = { panel = Panel.TIME },
            onChange = changed, modifier = Modifier.padding(top = (topHeight / density).dp),
        )

        // Bottom: the floating buttons, then the object card or the bar.
        Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().navigationBarsPadding().padding(bottom = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally) {
            AnimatedVisibility(sky.aligning) { AlignBar(sky) }
            val offer = store.value.seenWelcome && !store.value.offeredLessons && lesson == null && sky.selection == null
            AnimatedVisibility(offer && !sky.aligning) {
                LessonOffer(onStart = { start(LESSONS.first()) }, onLater = { store.update { it.copy(offeredLessons = true) } })
            }
            if (lessonAlone) LessonButtons(lesson) else FloatingButtons(
                sky, store, onSearch = { page = Page.SEARCH }, onTime = { panel = Panel.TIME },
                onLayers = { panel = Panel.LAYERS }, onChange = changed,
            )
            Spacer(Modifier.height(12.dp))
            val bottom = when {
                lessonAlone -> Bottom.LESSON
                sky.selection != null -> Bottom.OBJECT
                else -> Bottom.BAR
            }
            AnimatedContent(bottom, label = "bottom",
                // Keep a followed object in the middle of the sky that's left between the top bar and the card.
                modifier = Modifier.onGloballyPositioned { c ->
                    val middle = (max(64 * density, topHeight.toFloat()) + c.positionInRoot().y) / 2f
                    sky.camera.centreOffsetPx = if (bottom != Bottom.BAR) (size.height / 2f - middle).coerceAtLeast(0f) else 0f
                },
                transitionSpec = {
                    slideInVertically(tween(300)) { it / 2 } + fadeIn(tween(220)) togetherWith
                        slideOutVertically(tween(220)) { it / 2 } + fadeOut(tween(160))
                },
            ) { shown ->
                when (shown) {
                    Bottom.LESSON -> RunningLesson(sky, done = store.value.lessons.keys, onStart = ::start)
                    Bottom.OBJECT -> ObjectCard(sky, onClose = {
                        sky.close()
                        changed()
                    })
                    Bottom.BAR -> BottomBar(
                        sky, onSearch = { page = Page.SEARCH }, onTonight = { page = Page.TONIGHT }, onLearn = { page = Page.LEARN },
                        onTime = { panel = Panel.TIME }, onLayers = { panel = Panel.LAYERS }, onSettings = { page = Page.SETTINGS },
                    )
                }
            }
        }
        if (lesson != null) GestureDemo(lesson, Modifier.align(Alignment.Center))

        TimePanel(panel == Panel.TIME, sky, onDismiss = { panel = Panel.NONE }, onChange = changed)
        LayersSheet(panel == Panel.LAYERS, store, onDismiss = { panel = Panel.NONE })
        // (After the panels, so it can be used while one is open.)
        AnimatedVisibility(
            lesson != null && !lessonAlone, Modifier.align(Alignment.TopCenter), enter = fadeIn() + slideInVertically { -it / 2 },
            exit = fadeOut() + slideOutVertically { -it / 2 },
        ) {
            Box(Modifier.onSizeChanged { lessonHeight = it.height }.statusBarsPadding().padding(top = 8.dp)) {
                RunningLesson(sky, done = store.value.lessons.keys, onStart = ::start)
            }
        }

        val close = { page = Page.NONE }
        val backToSettings = { page = Page.SETTINGS }
        val show = { obj: SkyObject ->
            page = Page.NONE
            sky.goTo(obj, SkyController.Arrive.FROM_AFAR)
            changed()
        }
        FullPage(page == Page.SEARCH) { SearchPage(sky, close, onPick = show) }
        FullPage(page == Page.TONIGHT) { TonightPage(sky, close, onShow = show) }
        FullPage(page == Page.LEARN) { LearnPage(sky, store, close, onStart = ::start) }
        FullPage(page == Page.SETTINGS) {
            SettingsPage(
                store, sky, close, onLocation = { openLocation(Page.SETTINGS) }, onAbout = { page = Page.ABOUT },
                onHelp = { page = Page.HELP }, onReport = { page = Page.REPORT },
            )
        }
        FullPage(page == Page.LOCATION) { LocationPage(store, location, onClose = { page = locationFrom }) }
        FullPage(page == Page.ABOUT) { AboutPage(backToSettings) }
        FullPage(page == Page.HELP) { HelpPage(sky.canPoint, onLearn = { page = Page.LEARN }, onClose = backToSettings) }
        FullPage(page == Page.REPORT) { ReportPage(backToSettings) }

        if (!store.value.seenWelcome) {
            val seen = { store.update { it.copy(seenWelcome = true) } }
            Welcome(
                sky.canPoint,
                onLocation = {
                    seen()
                    location.use()
                    sky.switchPointing(true)
                },
                onSkip = {
                    seen()
                    openLocation(Page.NONE)
                },
            )
        } else {
            UpdatePrompt(store.value) { store.update { it.copy(checkUpdates = false) } }
        }

        val somethingOpen = page != Page.NONE || panel != Panel.NONE || sky.aligning || sky.selection != null || lesson != null
        BackHandler(failure == null && somethingOpen) {
            when {
                page == Page.ABOUT || page == Page.HELP || page == Page.REPORT -> backToSettings()
                page == Page.LOCATION -> page = locationFrom
                page != Page.NONE -> close()
                panel != Panel.NONE -> panel = Panel.NONE
                sky.aligning -> sky.stopAligning()
                lessonAlone || sky.selection == null -> sky.leaveLesson()
                else -> sky.close()
            }
        }

        val activity = LocalActivity.current
        failure?.let {
            ProblemScreen(
                "Zenith can't draw the sky on this phone", "Try again. If it keeps happening, please report it so it can be fixed.",
                BugReport.trace(it), "Try again" to { activity?.recreate() },
            )
        }
    }
}

/**
 * Draws a frame on every display refresh while anything moves, and once a second otherwise, so a
 * still sky costs almost no battery. While a full page covers the sky, once a second is plenty too.
 */
private suspend fun drawLoop(
    sky: SkyController, store: SettingsStore, changes: () -> Int, covered: () -> Boolean, draw: (FrameInput) -> Unit,
) {
    // What the last frame was drawn with.
    var drawnAt = 0L
    var drawnSettings: AppSettings? = null
    var drawnChanges = -1
    var skip = false
    while (true) withFrameNanos { now ->
        val settings = store.value
        val changed = settings !== drawnSettings || changes() != drawnChanges   // (every change makes new settings)
        val due = changed || sky.animating && !covered() || now - drawnAt > 1_000_000_000L
        if (!due) return@withFrameNanos
        // Battery saver: every other frame.
        skip = !skip
        if (settings.batterySaver && skip && !changed) return@withFrameNanos
        draw(sky.frame(now))
        drawnAt = now
        drawnSettings = settings
        drawnChanges = changes()
    }
}

/** Stops the GL thread and the sensors while the app is in the background. */
@Composable
private fun PauseWithApp(onPause: () -> Unit, onResume: () -> Unit) {
    val lifecycle = LocalLifecycleOwner.current.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, e ->
            if (e == Lifecycle.Event.ON_PAUSE) onPause() else if (e == Lifecycle.Event.ON_RESUME) onResume()
        }
        lifecycle.addObserver(observer)
        onDispose {
            lifecycle.removeObserver(observer)
            onPause()
        }
    }
}

/** What the renderer would report for [input], worked out without drawing (for screenshots). */
private fun stillFrame(input: FrameInput, size: IntSize, refraction: Boolean): FrameOutput {
    val jd = Time.jdUt(input.epochMs)
    val world = Frames.worldMatrix(jd, input.observer.lat, input.observer.lon)
    val projector = Projector(world, input.view, input.fovDeg, size.width, size.height, refraction)
    return FrameOutput(projector, Ephemeris.all(jd, input.observer), limitMag = 7.0)
}

/** The card of the lesson that's running, with the next one to go on to. */
@Composable
private fun RunningLesson(sky: SkyController, done: Set<String>, onStart: (Lesson) -> Unit) {
    // The last one there was, so there's still something to see while the card slides away.
    val kept = remember { arrayOfNulls<LessonPlayer>(1) }
    sky.lesson?.let { kept[0] = it }
    val player = kept[0] ?: return
    // At the end, look for the next one that hasn't been done and that can be done from here.
    val next by produceState<Lesson?>(null, player, player.state.finished) {
        value = null
        if (!player.state.finished) return@produceState
        val room = sky.classroom()
        val after = LESSONS.drop(LESSONS.indexOf(player.lesson) + 1).filter { it.id !in done }
        value = withContext(Dispatchers.Default) { after.firstOrNull { it.writeFor(room) != null } }
    }
    LessonCard(sky, player, next?.title, onNext = { next?.let(onStart) }, onAgain = { onStart(player.lesson) })
}

/** A full-screen page that fades and rises in over the sky. */
@Composable
private fun FullPage(visible: Boolean, content: @Composable () -> Unit) {
    AnimatedVisibility(visible, enter = fadeIn(tween(220)) + slideInVertically(tween(280)) { it / 12 },
        exit = fadeOut(tween(180)) + slideOutVertically(tween(200)) { it / 12 }) {
        Box(Modifier.fillMaxSize().background(LocalPalette.current.page.copy(alpha = 0.96f)).quietClick {}) { content() }
    }
}
