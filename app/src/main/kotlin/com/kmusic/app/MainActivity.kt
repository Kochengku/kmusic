package com.kmusic.app

import android.util.Rational
import android.os.Build
import android.content.pm.PackageManager
import android.app.PictureInPictureParams
import android.content.res.Configuration
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.EnterTransition
import androidx.compose.animation.ExitTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.slideInVertically
import androidx.compose.animation.slideOutVertically
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBars
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.windowInsetsTopHeight
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.SnackbarHost
import androidx.compose.material3.SnackbarHostState
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.view.WindowCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.navigation.NavBackStackEntry
import androidx.navigation.NavGraph.Companion.findStartDestination
import androidx.navigation.NavHostController
import androidx.navigation.compose.NavHost
import androidx.navigation.compose.composable
import androidx.navigation.compose.currentBackStackEntryAsState
import androidx.navigation.compose.rememberNavController
import androidx.navigation.navArgument
import com.kmusic.app.data.Artist
import com.kmusic.app.data.Album
import com.kmusic.app.data.Found
import com.kmusic.app.data.Playlist
import com.kmusic.app.data.Prefs
import com.kmusic.app.data.Source
import com.kmusic.app.data.Track
import com.kmusic.app.player.PlayerLink
import com.kmusic.app.player.PlayerState
import com.kmusic.app.ui.*
import android.provider.Settings
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.ExperimentalSharedTransitionApi
import androidx.compose.animation.SharedTransitionLayout
import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.animateContentSize
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.scaleIn
import androidx.compose.animation.scaleOut
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.animation.togetherWith
import androidx.compose.foundation.basicMarquee
import androidx.compose.foundation.gestures.Orientation
import androidx.compose.foundation.gestures.draggable
import androidx.compose.foundation.gestures.rememberDraggableState
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.material3.IconButton
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalHapticFeedback
import kotlin.math.abs
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    private val link by lazy { PlayerLink(applicationContext) }

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent {
            val prefs = app.prefs.collectAsStateWithLifecycle().value ?: return@setContent
            val dark = prefs.theme.isDark()
            var open by rememberSaveable { mutableStateOf(false) }
            SideEffect {
                WindowCompat.getInsetsController(window, window.decorView).run {
                    isAppearanceLightStatusBars = !dark && !open
                    isAppearanceLightNavigationBars = !dark && !open
                }
            }
            // Someone who switched Android's own animations off gets a still Kmusic too.
            val still = remember { Settings.Global.getFloat(contentResolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
            val playing = app.videos.playing
            if (floats && Build.VERSION.SDK_INT >= 31) LaunchedEffect(playing) { setPictureInPictureParams(floating().setAutoEnterEnabled(playing).build()) }
            KmusicTheme(dark) {
                CompositionLocalProvider(LocalCalm provides (prefs.calm || still), LocalContentColor provides MaterialTheme.colorScheme.onBackground) {
                    AnimatedContent(prefs.welcomed, Modifier.background(MaterialTheme.colorScheme.background), label = "welcome", transitionSpec = {
                        (fadeIn(tween(420)) + scaleIn(tween(420), 0.94f)) togetherWith (fadeOut(tween(260)) + scaleOut(tween(260), 1.06f))
                    }) { if (it) Shell(link, prefs, open) { v -> open = v } else Welcome() }
                }
            }
        }
    }

    /** Leaving during a video shrinks Kmusic into Android's small window: YouTube may only play where people can see it. */
    private val floats by lazy { packageManager.hasSystemFeature(PackageManager.FEATURE_PICTURE_IN_PICTURE) }
    private fun floating() = PictureInPictureParams.Builder().setAspectRatio(Rational(1, 1))

    override fun onUserLeaveHint() {
        super.onUserLeaveHint()
        // From Android 12 on the system does this by itself.
        if (floats && Build.VERSION.SDK_INT < 31 && app.videos.playing) runCatching { enterPictureInPictureMode(floating().build()) }
    }

    override fun onPictureInPictureModeChanged(isInPictureInPictureMode: Boolean, newConfig: Configuration) {
        super.onPictureInPictureModeChanged(isInPictureInPictureMode, newConfig)
        app.videos.floating = isInPictureInPictureMode
    }

    override fun onStart() {
        super.onStart()
        app.visible.value = true
        link.connect()
    }

    override fun onStop() {
        app.visible.value = false
        link.disconnect()
        super.onStop()
    }
}

private enum class Tab(val route: String, val label: String, val icon: Int, val active: Int) {
    HOME("home", "Beranda", R.drawable.ic_home, R.drawable.ic_home_fill),
    SEARCH("search", "Cari", R.drawable.ic_search, R.drawable.ic_search),
    LIBRARY("library", "Koleksi", R.drawable.ic_library_music, R.drawable.ic_library_music_fill),
    STUDIO("studio", "Studio", R.drawable.ic_photo_camera, R.drawable.ic_photo_camera_fill),
    SETTINGS("settings", "Pengaturan", R.drawable.ic_settings, R.drawable.ic_settings_fill),
}

private fun NavHostController.tab(route: String) = navigate(route) {
    popUpTo(graph.findStartDestination().id) { saveState = true }
    launchSingleTop = true
    restoreState = true
}

@OptIn(ExperimentalSharedTransitionApi::class)
@Composable
private fun Shell(link: PlayerLink, prefs: Prefs, open: Boolean, setOpen: (Boolean) -> Unit) {
    val app = LocalContext.current.app
    val nav = rememberNavController()
    val player by link.state.collectAsStateWithLifecycle()
    val likedKeys by app.library.dao.likedKeys().collectAsStateWithLifecycle(emptyList())
    var menu by remember { mutableStateOf<Track?>(null) }
    var adding by remember { mutableStateOf<Track?>(null) }
    val snack = remember { SnackbarHostState() }
    LaunchedEffect(Unit) { app.messages.collect { snack.currentSnackbarData?.dismiss(); launch { snack.showSnackbar(it) } } }
    val actions = remember(link, nav) {
        Actions(
            link, { nav.navigate(albumRoute(it)) }, { nav.navigate(artistRoute(it)) }, { menu = it },
            { route -> if (Tab.entries.any { it.route == route }) nav.tab(route) else nav.navigate(route) },
        )
    }
    val glass = if (blurSupported() && !app.lowRam && !prefs.batterySaver) rememberGraphicsLayer() else null
    var dock by remember { mutableIntStateOf(0) }
    val videos = app.videos
    val video = videos.now
    // The dock leaves while the page of the player is open.
    val watching = video != null && (videos.open || videos.floating)
    val dockHeight = with(LocalDensity.current) { dock.toDp() }
    val dockSpace = if (watching) 0.dp else if (video != null) dockHeight + miniVideoSpace(videos.covered) else dockHeight
    LaunchedEffect(video != null) { if (video != null) setOpen(false) }

    CompositionLocalProvider(
        LocalActions provides actions, LocalGlass provides glass, LocalDockSpace provides dockSpace,
        LocalPlayingKey provides (if (video != null) "YOUTUBE:${video.id}" else player.track?.key), LocalIsPlaying provides (if (video != null) videos.playing else player.playing),
    ) {
        val calm = LocalCalm.current
        val showing = open && player.track != null && video == null
        SharedTransitionLayout(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) { Box(Modifier.fillMaxSize()) {
            Box(Modifier.fillMaxSize().glassSource(glass).background(MaterialTheme.colorScheme.background).imePadding()) {
                Screens(nav, player, link, calm)
            }
            // Keeps the clock and battery readable while content scrolls below them.
            Spacer(
                Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars)
                    .background(Brush.verticalGradient(listOf(MaterialTheme.colorScheme.background.copy(alpha = 0.85f), MaterialTheme.colorScheme.background.copy(alpha = 0.35f)))),
            )
            AnimatedVisibility(
                !watching, Modifier.align(Alignment.BottomCenter),
                enter = slideInVertically(spring(0.75f, 300f)) { it } + fadeIn(tween(160)), exit = slideOutVertically(tween(160)) { it } + fadeOut(tween(120)),
            ) {
                // The cover flies from the mini player to its place in the large one, and back.
                val cover = if (calm) Modifier else Modifier.sharedElementWithCallerManagedVisibility(rememberSharedContentState("cover"), !showing)
                Dock(nav, if (video == null) player else PlayerState(), link, cover, { setOpen(true) }, Modifier.onSizeChanged { dock = it.height })
            }
            AnimatedVisibility(
                showing,
                enter = if (calm) fadeIn(tween(120)) else slideInVertically(spring(0.86f, 340f)) { it } + fadeIn(tween(160)),
                exit = if (calm) fadeOut(tween(100)) else slideOutVertically(tween(280)) { it } + fadeOut(tween(280)),
            ) {
                val cover = if (calm) Modifier else Modifier.sharedElement(rememberSharedContentState("cover"), this@AnimatedVisibility)
                NowPlaying(player, player.track?.key in likedKeys, cover, { setOpen(false) }) { adding = it }
            }
            BackHandler(showing) { setOpen(false) }
            VideoHost(dockHeight, player.playing, likedKeys) { adding = it }
            SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).padding(bottom = if (open) 24.dp else dockSpace))
        } }
        menu?.let { TrackMenu(it, it.key in likedKeys, { menu = null }) { t -> adding = t } }
        adding?.let { AddToPlaylist(it) { adding = null } }
    }
}

private fun NavBackStackEntry.arg(name: String) = arguments?.getString(name).orEmpty()

@Composable
private fun Screens(nav: NavHostController, player: PlayerState, link: PlayerLink, calm: Boolean) {
    val library = LocalContext.current.app.library
    val back: () -> Unit = { nav.popBackStack() }
    val page = "source={source}&id={id}&title={title}&sub={sub}&art={art}"
    val args = listOf("source", "id", "title", "sub", "art").map { navArgument(it) { defaultValue = "" } }
    // Tabs slide towards the side they are on; pages open forward and close backward.
    fun way(from: NavBackStackEntry, to: NavBackStackEntry): Int {
        val a = Tab.entries.indexOfFirst { it.route == from.destination.route }
        val b = Tab.entries.indexOfFirst { it.route == to.destination.route }
        return if (a >= 0 && b >= 0) (b - a).coerceIn(-1, 1) else 0
    }
    fun enter(side: Int, scale: Float) = if (calm) EnterTransition.None
    else if (side != 0) slideInHorizontally(spring(0.85f, 380f)) { it / 5 * side } + fadeIn(tween(200)) else scaleIn(spring(0.85f, 380f), scale) + fadeIn(tween(200))
    fun exit(side: Int, scale: Float) = if (calm) ExitTransition.None
    else if (side != 0) slideOutHorizontally(tween(200)) { -it / 5 * side } + fadeOut(tween(120)) else scaleOut(tween(220), scale) + fadeOut(tween(140))
    NavHost(
        nav, Tab.HOME.route, Modifier.fillMaxSize(),
        enterTransition = { enter(way(initialState, targetState), 0.92f) }, exitTransition = { exit(way(initialState, targetState), 1.05f) },
        popEnterTransition = { enter(way(initialState, targetState), 1.05f) }, popExitTransition = { exit(way(initialState, targetState), 0.92f) },
    ) {
        composable(Tab.HOME.route) { HomeScreen() }
        composable(Tab.SEARCH.route) { SearchScreen() }
        composable(Tab.LIBRARY.route) { LibraryScreen() }
        composable(Tab.STUDIO.route) { StudioScreen(player.track, link) }
        composable(Tab.SETTINGS.route) { SettingsScreen() }
        composable("album?$page", args) { e ->
            val source = Source.valueOf(e.arg("source"))
            RemoteList(e.arg("title"), e.arg("sub"), e.arg("art"), round = false, numbered = true, onBack = back) {
                Found(library.albumTracks(source, e.arg("id")))
            }
        }
        composable("artist?$page", args) { e ->
            val source = Source.valueOf(e.arg("source"))
            RemoteList(e.arg("title"), source.label, e.arg("art"), round = true, numbered = false, onBack = back) {
                library.artist(source, e.arg("id"), e.arg("title"))
            }
        }
        composable("genre?name={name}", listOf(navArgument("name") { defaultValue = "" })) { e ->
            RemoteList(e.arg("name"), "Trending minggu ini di Audius", "", round = false, numbered = true, onBack = back) {
                Found(library.audius.trending(e.arg("name"), 50))
            }
        }
        composable("playlist?id={id}", listOf(navArgument("id") { defaultValue = "0" })) { PlaylistScreen(it.arg("id").toLong(), back) }
        composable("youtube") { YouTubeScreen(back) }
        composable("page?name={name}", listOf(navArgument("name") { defaultValue = "" })) { TextPage(it.arg("name"), back) }
    }
}

/** Mini player and navigation share one pane of glass. In landscape they sit side by side to save height. */
@Composable
private fun Dock(nav: NavHostController, player: PlayerState, link: PlayerLink, cover: Modifier, onOpen: () -> Unit, modifier: Modifier) {
    val landscape = LocalConfiguration.current.run { orientation == Configuration.ORIENTATION_LANDSCAPE && screenHeightDp < 500 }
    Box(modifier.navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
        val pane = Modifier.widthIn(max = if (landscape) 860.dp else 560.dp).fillMaxWidth().glass(DockShape).animateContentSize(spring(0.8f, 380f))
        if (landscape) Row(pane, verticalAlignment = Alignment.CenterVertically) {
            if (player.track != null) MiniPlayer(player, player.track, link, cover, onOpen, Modifier.weight(1f))
            Tabs(nav, Modifier.weight(1.3f))
        } else Column(pane) {
            if (player.track != null) MiniPlayer(player, player.track, link, cover, onOpen, Modifier.fillMaxWidth())
            Tabs(nav, Modifier.fillMaxWidth())
        }
    }
}

@Composable
private fun Tabs(nav: NavHostController, modifier: Modifier) {
    val entry by nav.currentBackStackEntryAsState()
    // Detail pages belong to no tab, so no tab lights up there.
    val route = entry?.destination?.route
    val index = Tab.entries.indexOfFirst { it.route == route }
    // Five labels share one line; past 110% they would be cut off, so they stop growing there.
    val label = 11.sp * minOf(1f, 1.1f / LocalDensity.current.fontScale)
    val haptic = LocalHapticFeedback.current
    val last = remember { IntArray(1) }
    if (index >= 0) last[0] = index
    val at by animateFloatAsState(last[0].toFloat(), spring(0.68f, 340f), label = "tab")
    val glow by animateFloatAsState(if (index >= 0) 1f else 0f, label = "glow")
    val accent = MaterialTheme.colorScheme.primary
    Row(
        modifier.drawBehind {
            // One drop of light runs from tab to tab and stretches on the way.
            val w = size.width / Tab.entries.size
            val stretch = 1f + 0.5f * abs(at - last[0]).coerceAtMost(1f)
            val pill = Size(56.dp.toPx() * stretch, 32.dp.toPx())
            drawRoundRect(accent.copy(alpha = 0.18f * glow), Offset(w * (at + 0.5f) - pill.width / 2, 6.dp.toPx()), pill, CornerRadius(pill.height / 2))
        },
    ) {
        Tab.entries.forEachIndexed { i, tab ->
            val on = i == index
            val color by animateColorAsState(if (on) accent else MaterialTheme.colorScheme.onSurfaceVariant, label = "tint")
            val grow by animateFloatAsState(if (on) 1.12f else 1f, spring(0.38f, 500f), label = "grow")
            Column(
                Modifier.weight(1f).selectable(on, remember { MutableInteractionSource() }, null, role = Role.Tab) {
                    haptic.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                    nav.tab(tab.route)
                }.height(62.dp).padding(top = 10.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                Glyph(if (on) tab.active else tab.icon, null, Modifier.graphicsLayer { scaleX = grow; scaleY = grow }, color)
                Text(tab.label, Modifier.padding(top = 4.dp), style = MaterialTheme.typography.labelSmall, fontSize = label, color = color, maxLines = 1)
            }
        }
    }
}

/** Tap or pull up for the large player, sideways for another song. */
@Composable
private fun MiniPlayer(state: PlayerState, track: Track, link: PlayerLink, cover: Modifier, onOpen: () -> Unit, modifier: Modifier) {
    val position by rememberPosition(link, track.key, state.playing)
    val tint = coverColor(track.artwork)
    Row(
        modifier.draggable(rememberDraggableState { if (it < -14f) onOpen() }, Orientation.Vertical)
            .clickable(onClickLabel = "Buka pemutar", onClick = onOpen).height(68.dp).drawBehind {
                drawRect(Brush.horizontalGradient(listOf(tint.copy(alpha = 0.75f), tint.copy(alpha = 0.10f))))
                val u = if (state.durationMs > 0) (position.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
                val line = 3.dp.toPx()
                drawRect(Color.White.copy(alpha = 0.14f), Offset(0f, size.height - line), Size(size.width, line))
                drawRect(Brush.horizontalGradient(Sunset), Offset(0f, size.height - line), Size(size.width * u, line))
            }.padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(track.artwork, track.key, cover.size(48.dp))
        AnimatedContent(
            track, Modifier.weight(1f).padding(horizontal = 12.dp).swipeSongs(link), label = "song", contentKey = { it.key },
            transitionSpec = { (slideInVertically { it / 2 } + fadeIn()) togetherWith (slideOutVertically { -it / 2 } + fadeOut(tween(90))) },
        ) { t ->
            Column {
                Text(t.title, Modifier.basicMarquee(), style = MaterialTheme.typography.titleSmall, maxLines = 1)
                Text(
                    if (state.failed) "Gagal dimuat" else if (state.buffering) "Memuat" else t.artist, style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurface.copy(alpha = 0.78f), maxLines = 1, overflow = TextOverflow.Ellipsis,
                )
            }
        }
        IconButton(link::toggle, Modifier.size(48.dp)) { PlayGlyph(state.playing, LocalContentColor.current, 30.dp) }
        Tap(R.drawable.ic_skip_next_fill, "Berikutnya", onClick = link::next)
        Tap(R.drawable.ic_close, "Tutup pemutar mini", size = 20.dp, onClick = link::clear)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun TrackMenu(track: Track, liked: Boolean, onClose: () -> Unit, onPlaylist: (Track) -> Unit) {
    val app = LocalContext.current.app
    val actions = LocalActions.current
    val browser = LocalUriHandler.current
    ModalBottomSheet(onClose) {
        @Composable
        fun Choice(icon: Int, label: String, onClick: () -> Unit) = Row(
            Modifier.fillMaxWidth().clickable { onClose(); onClick() }.height(52.dp).padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically,
        ) { Glyph(icon, null, tint = MaterialTheme.colorScheme.onSurfaceVariant); Text(label, Modifier.padding(start = 16.dp), style = MaterialTheme.typography.bodyLarge) }

        Column(Modifier.verticalScroll(rememberScrollState())) {
            Row(Modifier.padding(start = 24.dp, end = 24.dp, bottom = 12.dp), verticalAlignment = Alignment.CenterVertically) {
                Cover(track.artwork, track.key, Modifier.size(52.dp))
                Column(Modifier.padding(start = 12.dp)) {
                    Text(track.title, style = MaterialTheme.typography.titleMedium, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text("${track.artist} · ${track.license}", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis)
                }
            }
            Choice(R.drawable.ic_playlist_play, "Putar berikutnya") { actions.link.playNext(track); app.messages.tryEmit(if (actions.link.state.value.shuffle) "Masuk ke antrean acak" else "Diputar setelah lagu ini") }
            Choice(R.drawable.ic_queue_music, "Tambah ke antrean") { actions.link.enqueue(track); app.messages.tryEmit("Masuk ke antrean") }
            Choice(if (liked) R.drawable.ic_favorite_fill else R.drawable.ic_favorite, if (liked) "Batal suka" else "Suka") { app.scope.launch { app.library.toggleLike(track, liked) } }
            Choice(R.drawable.ic_playlist_add, "Tambah ke playlist") { onPlaylist(track) }
            if (track.source != Source.LOCAL && track.source != Source.YOUTUBE) Choice(R.drawable.ic_person, "Lihat artis") { actions.artist(Artist(track.source, track.artistId, track.artist, "")) }
            if (track.albumId.isNotEmpty()) Choice(R.drawable.ic_album, "Lihat album") { actions.album(Album(track.source, track.albumId, track.album, track.artist, track.artwork)) }
            if (track.pageUrl.isNotEmpty()) Choice(R.drawable.ic_open_in_new, if (track.source == Source.YOUTUBE) "Buka di sumbernya" else "Buka di ${track.source.label}") { browser.openUri(track.pageUrl) }
            Spacer(Modifier.navigationBarsPadding().height(16.dp))
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddToPlaylist(track: Track, onClose: () -> Unit) {
    val app = LocalContext.current.app
    val lists by app.library.dao.playlists().collectAsStateWithLifecycle(emptyList())
    var naming by remember { mutableStateOf(false) }
    fun add(id: Long, name: String) { app.scope.launch { app.library.addToPlaylist(id, listOf(track)); app.messages.emit("Ditambahkan ke $name") } }
    if (naming) return NameDialog("Playlist baru", "", onClose) { name ->
        app.scope.launch { add(app.library.dao.savePlaylist(Playlist(name = name, createdAt = System.currentTimeMillis())), name) }
    }
    ModalBottomSheet(onClose) {
        Column(Modifier.verticalScroll(rememberScrollState())) {
            Text("Tambah ke playlist", Modifier.padding(horizontal = 20.dp, vertical = 8.dp), style = MaterialTheme.typography.titleLarge)
            Row(Modifier.fillMaxWidth().clickable { naming = true }.height(64.dp).padding(horizontal = 20.dp), verticalAlignment = Alignment.CenterVertically) {
                Glyph(R.drawable.ic_add, null, tint = MaterialTheme.colorScheme.primary)
                Text("Playlist baru", Modifier.padding(start = 16.dp), style = MaterialTheme.typography.titleMedium)
            }
            lists.forEach { p -> PlaylistRow(p) { add(p.id, p.name); onClose() } }
            Spacer(Modifier.navigationBarsPadding().height(16.dp))
        }
    }
}
