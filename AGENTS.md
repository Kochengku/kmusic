# Catatan untuk agen (Codex, Claude Code, dan lainnya)

Baca ini dulu, lalu `README.md`. Pemilik proyek berbahasa Indonesia: balas dan tulis teks aplikasi dalam bahasa Indonesia yang sederhana. Kode, komentar, dan pesan commit berbahasa Inggris.

## Pekerjaan terakhir (2 Januari 2027)

**Tujuan: merilis 1.4.1.** Kodenya selesai dan `versionName` sudah `1.4.1`, tetapi rilis terakhir di GitHub masih 1.4.0. Tag `v1.4.1` sudah ada di commit `1e2aec6`, namun build-nya (run 53249931860) gagal di dua uji, jadi langkah rilis dilewati.

| Uji yang gagal | Penyebab | Perbaikan |
| --- | --- | --- |
| `lyrics_by_tapping` (Android 8, `core`) | Bug aplikasi: editor lirik terikat ke lagu yang sedang diputar. Saat lagu habis, editor tertutup dan ketikan hilang | `ui/Lyrics.kt`: `editing` menyimpan `Track` yang sedang ditulis, bukan boolean. Ujinya sekarang mengganti lagu di tengah pengetikan |
| `studio_whole_song` (Android 15, `studio-1`) | Kesalahan uji: ketukan di tepi kiri layar ditangkap gestur kembali Android, bukan slider | `scripts/e2e.py`: slider digeser dari tengah |

Kedua perbaikan itu terbukti di run 53255181048 (commit `fd660e8`): semua kelompok lulus kecuali `youtube`. Uji `youtube_live` gagal dua kali dengan sebab berbeda:

- Percobaan 1: Deezer menolak IP mesin GitHub (HTTP 403 di logcat). Gangguan luar; aplikasi memakai irama umum seperti seharusnya. Obatnya: `gh run rerun <id> --failed`, yang memakai mesin lain.
- Percobaan 2: tombol "Pilih foto" berada di atas layar. Kesalahan uji; `scripts/e2e.py` sekarang menggulir ke atas dulu.

### Yang belum selesai

1. Pastikan run "Build" untuk commit terbaru di `main` lulus semuanya: `gh run list -R Kochengku/kmusic`.
2. Jika ada yang gagal: `gh run view <id> --log-failed`, lalu unduh artefak `e2e-<api>-<kelompok>`. Isinya tangkapan layar dan logcat saat gagal. Ulangi satu kelompok saja dengan `gh workflow run build.yml -f group=studio-1` (selalu Android 15; Android 8 hanya ikut saat semua kelompok jalan).
3. Jika semua lulus, pindahkan tag `v1.4.1` ke commit itu dan push. Ini menerbitkan rilis publik. Pemilik sudah menyetujuinya untuk 1.4.1 pada 2 Januari 2027, **dengan syarat semua uji lulus**. Rilis berikutnya perlu persetujuan baru.
   `git tag -f -a v1.4.1 -m "Kmusic 1.4.1" <commit> && git push -f origin v1.4.1`
4. Periksa hasilnya dengan `gh release view v1.4.1`, lalu perbarui bagian ini.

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
