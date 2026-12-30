# Kmusic

Pemutar musik bebas untuk Android 8 ke atas. Tanpa akun, iklan, dan pelacak.

**[Unduh APK terbaru](https://github.com/Kochengku/kmusic/releases/latest)**

## Fitur

- Satu pencarian untuk semua sumber, dengan filter per sumber. Sumber yang mati tidak menghalangi yang lain.
- Lagu tetap berjalan saat aplikasi ditutup dan layar mati, dengan kontrol di notifikasi dan layar kunci.
- Dynamic Island: pil kecil di atas aplikasi lain, bisa diperbesar. Mati secara bawaan dan hanya muncul jika kamu memberi izin.
- Studio: gabungkan foto dan lagu dalam delapan bingkai, simpan sebagai PNG, JPG, atau video MP4 yang bergerak mengikuti lagunya.
- Playlist, lagu disukai, riwayat, antrean, acak, ulangi, dan file musik dari HP.
- Tema terang, gelap, dan ikut sistem. Ada mode hemat baterai dan kurangi animasi.

## Sumber musik

| Sumber | Isi | Perlu kunci? |
| --- | --- | --- |
| Audius | Musik yang diunggah artisnya sendiri | Tidak |
| Internet Archive | Rilisan netlabel berlisensi Creative Commons, termasuk dari Indonesia | Tidak |
| Wikimedia Commons | Domain publik dan Creative Commons | Tidak |
| Openverse | Katalog Jamendo dan Creative Commons | Tidak, tetapi dibatasi 10 pencarian baru per hari |
| Jamendo | Katalog lengkap Jamendo dan liriknya | Client ID gratis milikmu |
| YouTube | Pencarian video musik dan playlist publik, Trending Music, dan penjelajahan lewat YouTube Data API v3. Diputar di pemutar resmi YouTube | Ya, untuk mencari. Menempel tautan tidak perlu |
| File lokal | Lagu yang kamu pilih dari HP | Tidak |

Yang sengaja tidak bisa dilakukan:

- **YouTube berhenti saat aplikasi ditutup.** Aturan YouTube melarang pemutaran di latar belakang.
- **Lagu label besar tidak ada.** Sumber musik bebas memang tidak memilikinya. Video resminya bisa ditonton lewat YouTube.
- **Internet Archive hanya menampilkan netlabel berlisensi.** Bagian unggahan umumnya berisi banyak lagu tanpa izin.
- **Video dari Studio tidak bersuara.** Banyak lisensi melarang lagu dipasang ke video.

### API key YouTube

1. Di [Google Cloud Console](https://console.cloud.google.com/), buat proyek dan aktifkan **YouTube Data API v3**.
2. Buat API key, lalu batasi hanya untuk YouTube Data API v3.
3. Isi di Pengaturan > API key YouTube. Kunci hanya disimpan di HP-mu.

Jatah gratisnya 100 pencarian per hari. Hasil pencarian yang sama dipakai ulang selama 24 jam, disimpan paling lama tujuh hari, dan halaman Trending tidak memakai jatah pencarian.

## Memasang

1. Unduh `Kmusic-x.y.z.apk` dari halaman rilis.
2. Buka filenya dan izinkan pemasangan dari sumber ini jika Android bertanya.

## Membangun sendiri

Perlu JDK 21 dan Android SDK 37.1.

```sh
./gradlew assembleDebug                      # APK untuk dicoba
./gradlew testDebugUnitTest lintDebug        # uji unit dan lint
python3 scripts/e2e.py core                  # uji APK rilis di emulator atau HP yang tersambung
```

Uji emulator punya delapan kelompok: `core`, `sources`, `faults`, `youtube`, `system`, `studio`, `studio-1`, dan `studio-2`. Tiga kelompok `studio` memerlukan `e2e-in/foto.jpg`, `e2e-in/ketukan.mp3`, dan `e2e-in/nada.ogg`; cara membuatnya ada di `.github/workflows/build.yml`.

### Tanda tangan rilis

APK rilis ditandatangani di GitHub Actions memakai dua secret, `KMUSIC_KEYSTORE_BASE64` (berkas PKCS12, alias `kmusic`) dan `KMUSIC_KEYSTORE_PASSWORD`. Tanpa keduanya, `assembleRelease` menghasilkan APK tanpa tanda tangan yang tidak bisa dipasang.

Secret `KMUSIC_YOUTUBE_KEY` bersifat opsional. Jika ada, kunci itu ikut di dalam APK sebagai kunci bersama, jadi batasi di Google Cloud ke paket `com.kmusic.app` beserta sidik jari SHA-1 tanda tangannya. Uji pencarian YouTube yang sebenarnya juga hanya berjalan bila secret ini ada.

Tag `v*` membuat rilis baru, tetapi hanya setelah semua uji emulator lulus.

## Susunan kode

| Folder | Isi |
| --- | --- |
| `data/` | Sumber musik, pembaca jawaban API, database Room, pengaturan |
| `player/` | Layanan pemutaran Media3, antrean, dan Dynamic Island |
| `studio/` | Penggambar bingkai, ekspor gambar dan video, analisis irama |
| `ui/` | Tema, komponen, dan layar Compose |

## Privasi

Kmusic tidak punya server. Semua data tersimpan di HP. Sumber musik melihat alamat IP dan kata yang kamu cari, sama seperti saat membuka situsnya.

## Lisensi pihak ketiga

Huruf Plus Jakarta Sans, Righteous, DM Serif Display, VT323, dan Caveat memakai SIL Open Font License 1.1. Ikon Material Symbols dan pustaka lain memakai Apache License 2.0. Setiap lagu tetap milik artisnya.
