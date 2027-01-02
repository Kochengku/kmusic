package com.kmusic.app.ui

import android.content.Intent
import android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION
import android.text.format.Formatter
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalUriHandler
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.core.net.toUri
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.kmusic.app.BuildConfig
import com.kmusic.app.R
import com.kmusic.app.app
import com.kmusic.app.player.canFloat
import com.kmusic.app.data.Prefs
import com.kmusic.app.data.Settings
import com.kmusic.app.data.Source
import com.kmusic.app.data.ThemeMode
import kotlinx.coroutines.launch

@Composable
fun SettingsScreen() {
    val context = LocalContext.current
    val app = context.app
    val actions = LocalActions.current
    val prefs = app.prefs.collectAsStateWithLifecycle().value ?: Prefs()
    fun <T> set(key: androidx.datastore.preferences.core.Preferences.Key<T>, value: T) { app.scope.launch { app.settings.set(key, value) } }
    var explain by remember { mutableStateOf(false) }
    var asking by remember { mutableStateOf(false) }
    var cleared by remember { mutableIntStateOf(0) }
    var cache by remember { mutableStateOf("Menghitung") }
    LaunchedEffect(cleared) { cache = Formatter.formatShortFileSize(context, app.cacheBytes()) }
    val overlay = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) {
        val allowed = canFloat(context)
        set(Settings.ISLAND, allowed)
        if (!allowed) app.messages.tryEmit("Tanpa izin, kontrol musik tetap ada di notifikasi")
    }

    Column(Modifier.fillMaxSize().padding(sideInsets()).verticalScroll(rememberScrollState()).padding(screenPadding())) {
        ScreenTitle("Pengaturan")
        SectionTitle("Tema")
        ThemeMode.entries.forEach { mode ->
            Row(
                Modifier.fillMaxWidth().selectable(prefs.theme == mode, role = Role.RadioButton) { set(Settings.THEME, mode.name) }.heightIn(min = 52.dp).padding(horizontal = 20.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) { Text(mode.label, Modifier.weight(1f), style = MaterialTheme.typography.bodyLarge); RadioButton(prefs.theme == mode, null) }
        }
        SectionTitle("Pemutaran")
        Toggle("Kualitas tinggi", "Matikan untuk hemat kuota. Berlaku untuk Internet Archive dan Jamendo", prefs.highQuality) { set(Settings.HIGH_QUALITY, it) }
        Toggle("Suara lebih keras", "Menguatkan lagu yang terdengar pelan, tanpa membuatnya pecah", prefs.louder) { set(Settings.LOUDER, it) }
        Toggle("Lewati bagian hening", "Jeda kosong di dalam lagu dipotong", prefs.skipSilence) { set(Settings.SKIP_SILENCE, it) }
        SectionTitle("Dynamic Island")
        Toggle("Tampilkan di atas aplikasi lain", "Pil kecil berisi lagu yang diputar, muncul saat kamu keluar dari Kmusic", prefs.island && canFloat(context)) { on ->
            if (on && !canFloat(context)) explain = true else set(Settings.ISLAND, on)
        }
        SectionTitle("Animasi dan baterai")
        Toggle("Kurangi animasi", "Equalizer dan gerakan besar dimatikan", prefs.reduceMotion) { set(Settings.REDUCE_MOTION, it) }
        Toggle("Hemat baterai", "Tanpa efek kaca dan animasi, audio memakai versi ringan", prefs.batterySaver) { set(Settings.BATTERY_SAVER, it) }
        SectionTitle("Sumber musik")
        Source.entries.filter { it != Source.LOCAL }.forEach { s ->
            Toggle(s.label, s.about, s.name !in prefs.disabled) { app.scope.launch { app.settings.setSource(s, it) } }
            if (s == Source.JAMENDO && BuildConfig.JAMENDO_ID.isEmpty()) Link("Client ID Jamendo", if (prefs.jamendoId.isEmpty()) "Belum diisi" else "Sudah diisi") { asking = true }
        }
        SectionTitle("Penyimpanan")
        Link("Hapus cache", "$cache. Playlist, lagu disukai, dan pengaturan tidak ikut terhapus") {
            app.scope.launch { app.clearCache(); cleared++; app.messages.emit("Cache dihapus") }
        }
        SectionTitle("Tentang")
        Link("Kebijakan privasi", "Kmusic tidak mengumpulkan data") { actions.go("page?name=privacy") }
        Link("Lisensi sumber terbuka", "Pustaka, huruf, dan ikon yang dipakai") { actions.go("page?name=licenses") }
        Column(Modifier.padding(horizontal = 20.dp, vertical = 12.dp)) {
            Text("Kmusic ${BuildConfig.VERSION_NAME}", style = MaterialTheme.typography.bodyLarge)
            Text("Pemutar musik bebas tanpa akun, iklan, dan pelacak", style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
    if (explain) AlertDialog(
        { explain = false }, title = { Text("Izin tampil di atas aplikasi lain") },
        text = { Text("Android meminta izin khusus supaya pil musik bisa muncul di atas aplikasi lain. Kmusic hanya memakainya untuk pil itu dan tidak bisa membaca isi layar. Kamu bisa mematikannya kapan saja. Tanpa izin ini, kontrol musik tetap ada di notifikasi.") },
        confirmButton = {
            TextButton({
                explain = false
                overlay.launch(Intent(ACTION_MANAGE_OVERLAY_PERMISSION, "package:${context.packageName}".toUri()))
            }) { Text("Buka pengaturan izin") }
        },
        dismissButton = { TextButton({ explain = false }) { Text("Nanti saja") } },
    )
    if (asking) KeyDialog("Client ID Jamendo", prefs.jamendoId, "https://devportal.jamendo.com", { asking = false }) { set(Settings.JAMENDO_ID, it) }
}

@Composable
internal fun Toggle(title: String, note: String, on: Boolean, onChange: (Boolean) -> Unit) = Row(
    Modifier.fillMaxWidth().toggleable(on, role = Role.Switch, onValueChange = onChange).heightIn(min = 64.dp).padding(horizontal = 20.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f).padding(end = 16.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Switch(on, null)
}

@Composable
private fun Link(title: String, note: String, onClick: () -> Unit) = Row(
    Modifier.fillMaxWidth().clickable(onClick = onClick).heightIn(min = 64.dp).padding(horizontal = 20.dp, vertical = 8.dp),
    verticalAlignment = Alignment.CenterVertically,
) {
    Column(Modifier.weight(1f).padding(end = 16.dp)) {
        Text(title, style = MaterialTheme.typography.bodyLarge)
        Text(note, style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
    }
    Glyph(R.drawable.ic_chevron_right, null, tint = MaterialTheme.colorScheme.outline, size = 20.dp)
}

@Composable
private fun KeyDialog(title: String, start: String, url: String, onClose: () -> Unit, onSave: (String) -> Unit) {
    var value by rememberSaveable { mutableStateOf(start) }
    val browser = LocalUriHandler.current
    AlertDialog(
        onClose, title = { Text(title) },
        text = {
            Column {
                Text("Kunci ini gratis, dibuat atas namamu, dan hanya tersimpan di HP ini.", style = MaterialTheme.typography.bodyMedium)
                TextButton({ browser.openUri(url) }) { Text("Buat kunci") }
                OutlinedTextField(value, { value = it.trim() }, label = { Text(title) }, singleLine = true)
            }
        },
        confirmButton = { TextButton({ onSave(value); onClose() }) { Text("Simpan") } },
        dismissButton = { TextButton(onClose) { Text("Batal") } },
    )
}

@Composable
fun TextPage(name: String, onBack: () -> Unit) = Column(Modifier.fillMaxSize().padding(sideInsets()).verticalScroll(rememberScrollState()).padding(screenPadding())) {
    ScreenTitle(if (name == "privacy") "Kebijakan privasi" else "Lisensi sumber terbuka", onBack)
    Column(Modifier.widthIn(max = 640.dp).padding(horizontal = 20.dp)) {
        (if (name == "privacy") Privacy else Licenses).forEach { (head, body) ->
            Spacer(Modifier.height(16.dp))
            Text(head, style = MaterialTheme.typography.titleMedium)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

private val Privacy = listOf(
    "Tidak ada data yang kami terima" to "Kmusic tidak punya server, akun, iklan, atau pelacak. Playlist, lagu disukai, riwayat, dan pengaturan hanya tersimpan di HP ini dan hilang saat aplikasi dihapus.",
    "Yang dikirim ke sumber musik" to "Saat kamu mencari atau memutar lagu, HP-mu menghubungi sumber itu langsung: Audius, Internet Archive, Wikimedia Commons, Openverse, Jamendo, atau YouTube. Mereka bisa melihat alamat IP dan kata yang kamu cari, sama seperti saat membuka situsnya. Sumber bisa dimatikan di Pengaturan.",
    "Lirik dan sampul" to "Saat halaman pemutar atau Studio terbuka, judul dan artis lagu daring dikirim ke LRCLIB, https://lrclib.net, koleksi lirik terbuka yang diisi penggunanya. Lagu dari HP-mu tidak dikirim. Untuk lagu populer, judulnya juga dicari di Deezer, https://www.deezer.com, untuk sampul album dan cuplikan 30 detik yang dipakai Studio mengukur irama. Lirik dan sampul tetap milik penciptanya. Kata yang kamu ketik saat mencari album di Studio juga dikirim ke Deezer. Untuk memberi suara pada video, Studio mencari judul lagu yang sama di sumber musik lain yang aktif. Foto yang kamu pilih tidak pernah keluar dari HP ini.",
    "YouTube" to "Fitur YouTube memakai YouTube API Services dan baru aktif setelah kamu menyetujuinya. Dengan memakainya kamu terikat Ketentuan Layanan YouTube, https://www.youtube.com/t/terms. Google memproses data sesuai Kebijakan Privasi Google, https://policies.google.com/privacy. Pemutar YouTube berjalan di balik foto sampul, dapat menyimpan cookie, dan menampilkan iklan. Kmusic tidak meminta akses ke akun Google-mu, dan hasil pencarian YouTube disimpan di HP paling lama tujuh hari.",
    "Foto dan file" to "Kmusic hanya membuka foto dan lagu yang kamu pilih lewat pemilih file Android. Foto di Studio diolah di HP ini dan tidak pernah diunggah.",
    "Izin" to "Internet untuk memutar musik, layanan media agar lagu tetap berjalan saat layar mati, dan izin tampil di atas aplikasi lain hanya jika kamu menyalakan Dynamic Island.",
    "Kunci API" to "Kmusic membawa kuncinya sendiri, jadi kamu tidak perlu mengisinya. Client ID Jamendo yang pernah kamu isi hanya disimpan di HP ini dan hanya dikirim ke Jamendo.",
)

private val Licenses = listOf(
    "Apache License 2.0" to "AndroidX, Jetpack Compose, Material 3, Media3 ExoPlayer, Room, DataStore, Kotlin, Kotlin Coroutines, Guava, OkHttp, Okio, Coil, LiteRT, MediaPipe Selfie Segmentation, Material Symbols.\nhttps://www.apache.org/licenses/LICENSE-2.0",
    "SIL Open Font License 1.1" to "Plus Jakarta Sans, Righteous, DM Serif Display, VT323, Caveat, Nunito.\nhttps://openfontlicense.org",
    "Musik" to "Setiap lagu milik artisnya dan memakai lisensi yang tertulis di layar pemutar. Banyak lisensi Creative Commons melarang pemakaian komersial. Periksa halaman sumber sebelum memakai lagu untuk keperluan lain.",
)
