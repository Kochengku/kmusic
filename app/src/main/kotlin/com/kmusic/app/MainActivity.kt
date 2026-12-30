package com.kmusic.app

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
import androidx.compose.foundation.layout.RowScope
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
            KmusicTheme(dark) { Shell(link, prefs, open) { open = it } }
        }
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
    // Nothing may cover YouTube's player, so the dock leaves while a video is open.
    val watching = nav.currentBackStackEntryAsState().value?.destination?.route?.startsWith("watch") == true
    val dockSpace = if (watching) 0.dp else with(LocalDensity.current) { dock.toDp() }

    CompositionLocalProvider(
        LocalActions provides actions, LocalCalm provides prefs.calm, LocalGlass provides glass, LocalDockSpace provides dockSpace,
        LocalPlayingKey provides player.track?.key, LocalIsPlaying provides player.playing,
        LocalContentColor provides MaterialTheme.colorScheme.onBackground,
    ) {
        Box(Modifier.fillMaxSize().background(MaterialTheme.colorScheme.background)) {
            Box(Modifier.fillMaxSize().glassSource(glass).background(MaterialTheme.colorScheme.background).imePadding()) {
                Screens(nav, player, prefs.calm)
            }
            // Keeps the clock and battery readable while content scrolls below them.
            Spacer(Modifier.fillMaxWidth().windowInsetsTopHeight(WindowInsets.statusBars).background(MaterialTheme.colorScheme.background.copy(alpha = 0.92f)))
            if (!watching) Dock(nav, player, link, { setOpen(true) }, Modifier.align(Alignment.BottomCenter).onSizeChanged { dock = it.height })
            AnimatedVisibility(
                open && player.track != null,
                enter = if (prefs.calm) fadeIn(tween(120)) else slideInVertically(tween(320)) { it } + fadeIn(tween(160)),
                exit = if (prefs.calm) fadeOut(tween(100)) else slideOutVertically(tween(240)) { it } + fadeOut(tween(240)),
            ) { NowPlaying(player, player.track?.key in likedKeys, { setOpen(false) }) { adding = it } }
            BackHandler(open && player.track != null) { setOpen(false) }
            SnackbarHost(snack, Modifier.align(Alignment.BottomCenter).padding(bottom = if (open) 24.dp else dockSpace))
        }
        menu?.let { TrackMenu(it, it.key in likedKeys, { menu = null }) { t -> adding = t } }
        adding?.let { AddToPlaylist(it) { adding = null } }
    }
}

private fun NavBackStackEntry.arg(name: String) = arguments?.getString(name).orEmpty()

@Composable
private fun Screens(nav: NavHostController, player: PlayerState, calm: Boolean) {
    val library = LocalContext.current.app.library
    val back: () -> Unit = { nav.popBackStack() }
    val page = "source={source}&id={id}&title={title}&sub={sub}&art={art}"
    val args = listOf("source", "id", "title", "sub", "art").map { navArgument(it) { defaultValue = "" } }
    NavHost(
        nav, Tab.HOME.route, Modifier.fillMaxSize(),
        enterTransition = { if (calm) EnterTransition.None else fadeIn(tween(180)) },
        exitTransition = { if (calm) ExitTransition.None else fadeOut(tween(120)) },
    ) {
        composable(Tab.HOME.route) { HomeScreen() }
        composable(Tab.SEARCH.route) { SearchScreen() }
        composable(Tab.LIBRARY.route) { LibraryScreen() }
        composable(Tab.STUDIO.route) { StudioScreen(player.track) }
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
        composable("watch?id={id}&list={list}&title={title}", listOf("id", "list", "title").map { navArgument(it) { defaultValue = "" } }) {
            WatchScreen(it.arg("id"), it.arg("list") == "true", it.arg("title"), back)
        }
        composable("page?name={name}", listOf(navArgument("name") { defaultValue = "" })) { TextPage(it.arg("name"), back) }
    }
}

/** Mini player and navigation share one pane of glass. In landscape they sit side by side to save height. */
@Composable
private fun Dock(nav: NavHostController, player: PlayerState, link: PlayerLink, onOpen: () -> Unit, modifier: Modifier) {
    val landscape = LocalConfiguration.current.run { orientation == Configuration.ORIENTATION_LANDSCAPE && screenHeightDp < 500 }
    Box(modifier.navigationBarsPadding().padding(horizontal = 12.dp, vertical = 8.dp)) {
        val pane = Modifier.widthIn(max = if (landscape) 860.dp else 560.dp).fillMaxWidth().glass(DockShape)
        if (landscape) Row(pane, verticalAlignment = Alignment.CenterVertically) {
            if (player.track != null) MiniPlayer(player, player.track, link, onOpen, Modifier.weight(1f))
            Row(Modifier.weight(1.3f)) { Tabs(nav) }
        } else Column(pane) {
            if (player.track != null) MiniPlayer(player, player.track, link, onOpen, Modifier.fillMaxWidth())
            Row(Modifier.fillMaxWidth()) { Tabs(nav) }
        }
    }
}

@Composable
private fun RowScope.Tabs(nav: NavHostController) {
    val entry by nav.currentBackStackEntryAsState()
    // Detail pages belong to no tab, so no tab lights up there.
    val route = entry?.destination?.route
    // Five labels share one line; past 110% they would be cut off, so they stop growing there.
    val label = 11.sp * minOf(1f, 1.1f / LocalDensity.current.fontScale)
    Tab.entries.forEach { tab ->
        val on = route == tab.route
        val color = if (on) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.onSurfaceVariant
        Column(
            Modifier.weight(1f).selectable(on, role = Role.Tab) { nav.tab(tab.route) }.height(60.dp).padding(top = 10.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Glyph(if (on) tab.active else tab.icon, null, tint = color)
            Text(tab.label, style = MaterialTheme.typography.labelSmall, fontSize = label, color = color, maxLines = 1)
        }
    }
}

@Composable
private fun MiniPlayer(state: PlayerState, track: Track, link: PlayerLink, onOpen: () -> Unit, modifier: Modifier) {
    val position by rememberPosition(link, track.key, state.playing)
    val accent = MaterialTheme.colorScheme.primary
    Row(
        modifier.clickable(onClickLabel = "Buka pemutar", onClick = onOpen).height(64.dp).drawBehind {
            val x = 20.dp.toPx()
            val u = if (state.durationMs > 0) (position.toFloat() / state.durationMs).coerceIn(0f, 1f) else 0f
            drawRect(accent.copy(alpha = 0.22f), Offset(x, size.height - 2.dp.toPx()), Size(size.width - 2 * x, 2.dp.toPx()))
            drawRect(accent, Offset(x, size.height - 2.dp.toPx()), Size((size.width - 2 * x) * u, 2.dp.toPx()))
        }.padding(start = 12.dp, end = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Cover(track.artwork, track.key, Modifier.size(44.dp), androidx.compose.foundation.shape.RoundedCornerShape(16.dp))
        Column(Modifier.weight(1f).padding(horizontal = 12.dp)) {
            Text(track.title, style = MaterialTheme.typography.titleSmall, maxLines = 1, overflow = TextOverflow.Ellipsis)
            Text(
                if (state.failed) "Gagal dimuat" else if (state.buffering) "Memuat" else track.artist, style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, overflow = TextOverflow.Ellipsis,
            )
        }
        Tap(if (state.playing) R.drawable.ic_pause_fill else R.drawable.ic_play_arrow_fill, if (state.playing) "Jeda" else "Putar", size = 28.dp, onClick = link::toggle)
        Tap(R.drawable.ic_skip_next_fill, "Berikutnya", onClick = link::next)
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
            if (track.source != Source.LOCAL) Choice(R.drawable.ic_person, "Lihat artis") { actions.artist(Artist(track.source, track.artistId, track.artist, "")) }
            if (track.albumId.isNotEmpty()) Choice(R.drawable.ic_album, "Lihat album") { actions.album(Album(track.source, track.albumId, track.album, track.artist, track.artwork)) }
            if (track.pageUrl.isNotEmpty()) Choice(R.drawable.ic_open_in_new, "Buka di ${track.source.label}") { browser.openUri(track.pageUrl) }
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
