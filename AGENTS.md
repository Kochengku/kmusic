# Catatan untuk agen (Codex, Claude Code, dan lainnya)

Baca ini dulu, lalu `README.md`. Pemilik proyek berbahasa Indonesia: balas dan tulis teks aplikasi dalam bahasa Indonesia yang sederhana. Kode, komentar, dan pesan commit berbahasa Inggris.

## Pekerjaan terakhir (2 Januari 2027)

**Kmusic 1.4.1 sudah terbit** dari commit `46ec88f`, setelah semua uji lulus (run 53267185326). Checksum cocok dan tanda tangannya sama dengan 1.4.0, jadi bisa dipasang sebagai pembaruan. Tidak ada pekerjaan rilis yang tersisa.

### Calon pekerjaan 1.4.2 (belum dimulai, belum diminta pemilik)

- **Huruf hilang saat mengetik lirik di Studio.** Di run 53263162524, `studio-3`, "menyanyi" tersimpan sebagai "menyan"; di run 53255181048 dengan kode aplikasi yang sama teksnya utuh. Penyebabnya belum dipastikan. Dugaan: kolom "Lirik bagian ini" di `ui/Studio.kt` (`LyricsSection`) mengambil isinya dari `StateFlow`, sehingga ketikan cepat bisa tertimpa nilai lama. Bisa juga emulatornya yang lambat. Ujinya tidak memeriksa teks ini, jadi tambahkan pemeriksaan dulu.

Rilis berikutnya perlu persetujuan baru dari pemilik sebelum tag `v*` di-push. Naikkan `versionName` dan `versionCode`, dan tulis ulang `docs/release-notes.md`.

### Bila uji CI gagal

- Lihat `gh run view <id> --log-failed`, lalu unduh artefak `e2e-<api>-<kelompok>`: isinya tangkapan layar dan logcat saat gagal.
- Ulangi satu kelompok dengan `gh workflow run build.yml -f group=studio-1` (selalu Android 15; Android 8 hanya ikut saat semua kelompok jalan).
- `youtube_live` gagal di "Lagu dikenali" dan logcat berisi HTTP 403 dari `api.deezer.com`: Deezer menolak IP mesin GitHub. Jalankan `gh run rerun <id> --failed` untuk mendapat mesin lain.

## Cara kerja

- Commit langsung ke `main`. `[skip ci]` di pesan commit melewati build; jangan pakai pada commit yang akan diberi tag.
- Tag `v*` menjalankan semua uji, lalu membuat rilis dengan isi `docs/release-notes.md`. Nomor tag harus sama dengan `versionName`; naikkan juga `versionCode` di `app/build.gradle.kts`.
- Setiap perubahan yang terlihat pengguna ditulis di `docs/release-notes.md`, dari sudut pandang pengguna.
- Cek cepat: `./gradlew testDebugUnitTest lintDebug` (JDK 21, Android SDK 37.1). Uji perangkat: `python3 scripts/e2e.py <kelompok>`; memerlukan emulator atau HP. Satu putaran penuh di CI sekitar 35 menit.
- Tanda tangan dan kunci API hanya ada di secret GitHub. Jangan menulisnya ke repo; repo ini publik.

## Jebakan yang sudah pernah kena

- Uji e2e menekan APK rilis lewat `uiautomator` dan mencari teks berbahasa Indonesia. Mengubah label di UI berarti mengubah `scripts/e2e.py` juga.
- Jangan mengetuk dekat tepi layar di Android 15, dan tekan Back untuk menutup keyboard hanya bila keyboard memang terbuka.
- Emulator lambat: lagu bisa berganti di tengah uji. Jeda dulu bila ujinya panjang.
- Jatah pencarian YouTube 100 per hari dipakai bersama pengguna. Uji tidak boleh boros pencarian.
- Studio menggambar setiap bingkai: jangan membuat font atau bitmap baru per bingkai, memori akan habis.
- Suara YouTube, lagu berlisensi ND, dan unggahan Audius sengaja tidak disalin ke video. Alasannya di README; jangan dilonggarkan.
