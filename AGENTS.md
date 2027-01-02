# Catatan untuk agen (Codex, Claude Code, dan lainnya)

Baca ini dulu, lalu `README.md`. Pemilik proyek berbahasa Indonesia: balas dan tulis teks aplikasi dalam bahasa Indonesia yang sederhana. Kode, komentar, dan pesan commit berbahasa Inggris.

## Pekerjaan terakhir (2 Januari 2027)

**Perubahan setelah 1.4.2 sedang diuji.** Tombol tutup pemutar mini, pencarian audio Studio, pratinjau otomatis dari pilihan lagu atau file, dan ekspor 1080 piksel. Lirik memakai TextFieldState. Pratinjau saat kembali ke tab Studio mengikuti posisi pemutar. Lagu menerima impor MP3 dari HP. Desain dan Efek menggantikan Gaya dan Tampilan. Periksa `studio`, `studio-1`, `studio-4` dan `youtube` sebelum rilis. Jangan menyalin audio dari sumber yang tidak mengizinkan.

**Kmusic 1.4.2 sudah terbit** dari commit `5f362b8` (tag `v1.4.2`, versionCode 7). Semua uji lulus pada run 53289780375. Sertifikat APK rilis sama dengan 1.4.1. SHA-256 Kmusic-1.4.2.apk dari log rilis: `9bf546c24f639a4e162c99929f6ac69a271a31fe1646287b053ce2ca0a410af6`.

- Kolom "Lirik bagian ini" di Studio langsung menampilkan hasil ketikan. Uji `studio` dan `studio-3` memeriksa teks lengkap setelah keyboard ditutup dan keduanya lulus.
- Android 15 sempat gagal menjeda lagu dari notifikasi (`core`) dan Dynamic Island (`system`). Keduanya lulus saat diulang dengan APK yang sama. Jika berulang, periksa tangkapan layar dan log sebelum mengubah kode.
- Pemicu sementara untuk 1.4.2 sudah dihapus. Rilis kembali lewat tag `v*`. Tidak ada pekerjaan rilis 1.4.2 yang tersisa.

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
