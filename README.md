# Kmusic

Pemutar musik gratis untuk Android 8 ke atas: lagu populer dari YouTube dan musik bebas dari seluruh dunia. Tanpa akun dan pelacak.

**[Unduh APK terbaru](https://github.com/Kochengku/kmusic/releases/latest)**

## Fitur

- Trending Indonesia, hits dunia, dan tangga lagu Korea dari YouTube, diputar langsung di aplikasi di balik foto sampul album, tetap berjalan saat pindah halaman, dan lanjut di jendela kecil saat kamu keluar.
- Satu pencarian untuk semua sumber, dengan filter per sumber. Sumber yang mati tidak menghalangi yang lain.
- Lagu dari sumber selain YouTube tetap berjalan saat aplikasi ditutup dan layar mati, dengan kontrol di notifikasi dan layar kunci.
- Dynamic Island: pil kecil di atas aplikasi lain, bisa diperbesar. Mati secara bawaan dan hanya muncul jika kamu memberi izin.
- Studio: buat video lirik dari sampul album dan lirik lagunya dalam dua belas tema, gantungkan sampai delapan kotak album di fotomu dengan tempat, gaya, dan gerakan pilihanmu, atau gabungkan fotomu dengan lagu dalam sebelas bingkai lain. Cari lagu dan albumnya langsung di Studio, dengarkan bersama desainnya, tampilkan lirik bagian yang dipilih, lalu simpan sebagai PNG, JPG, Foto Live, atau video MP4 yang bergerak mengikuti lagunya.
- Lirik otomatis dari koleksi terbuka LRCLIB, mengikuti lagu bila panjang rekamannya sama. Bisa diganti dengan lirik tempelan sendiri.
- Playlist, lagu disukai, riwayat, antrean, acak, ulangi, dan file musik dari HP.
- Tema terang, gelap, dan ikut sistem. Ada mode hemat baterai dan kurangi animasi.

## Sumber musik

| Sumber | Isi | Perlu kunci? |
| --- | --- | --- |
| Audius | Musik yang diunggah artisnya sendiri | Tidak |
| Internet Archive | Rilisan netlabel berlisensi Creative Commons, termasuk dari Indonesia | Tidak |
| Wikimedia Commons | Domain publik dan Creative Commons | Tidak |
| Openverse | Katalog Jamendo dan Creative Commons | Tidak, tetapi dibatasi 10 pencarian baru per hari |
| Jamendo | Katalog lengkap Jamendo dan liriknya | Client ID, dari pembuat APK atau diisi di Pengaturan |
| YouTube | Pencarian video musik dan playlist publik, Trending Music, dan penjelajahan lewat YouTube Data API v3. Diputar di pemutar resmi YouTube | Sudah dibawa APK. Pengguna tidak mengisi apa pun |
| File lokal | Lagu yang kamu pilih dari HP | Tidak |

Yang sengaja tidak bisa dilakukan:

- **YouTube berhenti saat layar mati.** Aturan YouTube melarang pemutaran yang tidak terlihat. Saat keluar dari aplikasi, videonya pindah ke jendela kecil Android.
- **Iklan YouTube tetap terlihat.** Foto sampul menyingkir saat lagu tidak berjalan, misalnya ketika ada iklan atau pertanyaan dari YouTube. Catatan untuk yang membangun sendiri: menutup pemutar dengan sampul dan menghapus ikonnya tidak sesuai aturan YouTube API, jadi kuncinya bisa dicabut.
- **Editor Studio.** Di Lagu, pilih “Impor MP3 atau audio dari HP” dari daftar lagu atau tekan “Pakai MP3 dari HP” untuk mengganti audio tanpa mengubah desain. Geser waktu mulai dan pilih panjang klip. Lirik mengatur teks, huruf, warna, ukuran dan posisi. Desain mengatur bingkai dan tema. Efek mengatur filter dan gerakan. Simpan menentukan format keluaran.
- **Audio Studio.** Untuk lagu YouTube, Studio mencari rekaman yang cocok di file lokal dan sumber yang mengizinkan penggunaan audio. Kalau belum ketemu, tekan “Cari lagi” atau pilih file milikmu. Studio tidak menyalin audio YouTube. Video dengan lagu hanya bisa disimpan setelah audio siap. MP4 dan klip Foto Live memakai resolusi 1080 × 1920 atau 1080 × 1080.
- **Lagu label besar hanya lewat YouTube.** Sumber musik bebas memang tidak memilikinya.
- **Internet Archive hanya menampilkan netlabel berlisensi.** Bagian unggahan umumnya berisi banyak lagu tanpa izin.
- **Lagu berlisensi tanpa turunan (ND) dan unggahan Audius tidak disalin ke video Studio.** Lisensinya tidak mengizinkan.

### Kunci milik pembuat APK

Pengguna tidak perlu mengisi kunci. Pembuat APK menyimpannya sebagai secret GitHub, lalu kunci itu ikut di dalam APK.

**YouTube (`KMUSIC_YOUTUBE_KEY`)**

1. Di [Google Cloud Console](https://console.cloud.google.com/), buat proyek dan aktifkan **YouTube Data API v3**.
2. Buat API key. Di *API restrictions* pilih hanya YouTube Data API v3.
3. Di *Application restrictions* pilih *Android apps*, lalu isi paket `com.kmusic.app` dan sidik jari SHA-1 tanda tangan rilismu. Langkah ini wajib: siapa pun bisa membaca kunci dari dalam APK.
4. Simpan dengan `gh secret set KMUSIC_YOUTUBE_KEY`.

Satu kunci mendapat 100 pencarian per hari untuk semua pengguna bersama-sama. Pencarian yang sama dipakai ulang selama 24 jam, dan halaman Trending tidak memakai jatah itu. Untuk jatah lebih besar, ajukan [audit kuota YouTube](https://developers.google.com/youtube/v3/guides/quota_and_compliance_audits).

**Jamendo (`KMUSIC_JAMENDO_ID`, opsional)**: Client ID gratis dari [devportal.jamendo.com](https://devportal.jamendo.com). Tanpa secret ini, pengguna bisa mengisinya sendiri di Pengaturan.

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

Uji emulator punya sepuluh kelompok: `core`, `sources`, `faults`, `youtube`, `system`, `studio`, dan `studio-1` sampai `studio-4`. Kelompok `studio` memerlukan `e2e-in/foto.jpg`, `e2e-in/ketukan.mp3`, dan `e2e-in/nada.ogg`; cara membuatnya ada di `.github/workflows/build.yml`.

### Tanda tangan rilis

APK rilis ditandatangani di GitHub Actions memakai dua secret, `KMUSIC_KEYSTORE_BASE64` (berkas PKCS12, alias `kmusic`) dan `KMUSIC_KEYSTORE_PASSWORD`. Tanpa keduanya, `assembleRelease` menghasilkan APK tanpa tanda tangan yang tidak bisa dipasang.

Uji pencarian YouTube yang sebenarnya hanya berjalan bila secret `KMUSIC_YOUTUBE_KEY` ada.

Tag `v*` membuat rilis baru, tetapi hanya setelah semua uji emulator lulus.

## Susunan kode

| Folder | Isi |
| --- | --- |
| `data/` | Sumber musik, pembaca jawaban API, database Room, pengaturan |
| `player/` | Layanan pemutaran Media3, antrean, dan Dynamic Island |
| `studio/` | Penggambar bingkai, ekspor gambar dan video, analisis irama |
| `ui/` | Tema, komponen, dan layar Compose |

## Privasi

Kmusic tidak punya server. Semua data tersimpan di HP. Sumber musik melihat alamat IP dan kata yang kamu cari, sama seperti saat membuka situsnya. Judul lagu daring juga dikirim ke LRCLIB untuk lirik dan, untuk lagu populer, ke Deezer untuk sampul dan cuplikan 30 detik.

## Lisensi pihak ketiga

Huruf Plus Jakarta Sans, Righteous, DM Serif Display, VT323, Caveat, dan Nunito memakai SIL Open Font License 1.1. Ikon Material Symbols dan pustaka lain memakai Apache License 2.0, termasuk LiteRT dan model MediaPipe Selfie Segmentation yang memisahkan orang dari latar langsung di HP. Setiap lagu tetap milik artisnya.
