# Catatan untuk agen (Codex, Claude Code, dan lainnya)

Baca ini dulu, lalu `README.md`. Pemilik proyek berbahasa Indonesia: balas dan tulis teks aplikasi dalam bahasa Indonesia yang sederhana. Kode, komentar, dan pesan commit berbahasa Inggris.

## Pekerjaan terakhir (2 Januari 2027)

**Kmusic 1.4.3 sudah terbit** dari commit `4a7b63c` (tag `v1.4.3`, versionCode 8). Semua uji lulus pada run 53319743417 setelah mengulang `studio-1`. Sertifikat APK rilis sama dengan 1.4.2. Kedua APK diunduh ulang dari rilis dan checksum cocok. SHA-256 Kmusic-1.4.3.apk `0e7821664db8d9ec049fa26c5ed45adb424a41651f28040b6b1d70373ab425ee`.

- Pemutar mini bisa ditutup. Studio menerima MP3 dari HP dan mencari audio yang boleh dipakai. Lirik memakai TextFieldState dan mengikuti posisi pemutar saat kembali ke Studio. Ekspor MP4 dan Foto Live berukuran 1080 piksel pada sisi pendek.
- Uji ekspor lagu penuh sempat gagal karena hasil ffprobe tidak memuat `streams`. Uji ulang pada APK yang sama lulus (video 59,97 detik, audio 59,98 detik). Jika berulang, periksa apakah salinan whole.mp4 sudah lengkap dan lihat stderr ffprobe. Penyebab belum diketahui.
- Pemicu sementara 1.4.3 sudah dihapus. Rilis kembali lewat tag `v*`. Tidak ada pekerjaan rilis 1.4.3 yang tersisa.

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
