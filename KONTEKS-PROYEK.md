# KONTEKS PROYEK — Smart Download Manager (Android)

Pemilik: Rama. Diperbarui Claude tiap chat baru; unggah file ini di awal chat supaya tidak perlu menjelaskan ulang.

## Ringkasan
Versi Android dari Smart Download Manager (app PC: Rust + Slint, repo penggunapribadi008/Smart-Download-Manager, file konteks PC ada di repo itu).
Stack: Kotlin + Jetpack Compose, minSdk 29, targetSdk 34. Build lewat GitHub Actions (`.github/workflows/android.yml`, pra-rilis `build-N`).
Versi saat ini: 0.4.0 (versionCode 4).

## Struktur kode (app/src/main/java/app/sdm/android)
- `Model.kt` Item, enum Mode/Kind/St, `Fmt` (format ukuran/tanggal, kategori, ikon jenis file; sama dengan PC).
- `Store.kt` Store (daftar unduhan, SharedPreferences, listener) + Prefs (tema, koneksi, batas kecepatan, dll.).
- `Storage.kt` berkas .part sementara + simpan ke Download/SDM/<Kategori> via MediaStore.
- `Fetcher.kt` mesin unduh file langsung (Probe, Http, segmen paralel, jeda/lanjut, Limiter). Murni JVM, bisa diuji tanpa Android.
- `Downloader.kt` pembungkus yt-dlp (+ auto-update 12 jam) dan `Errors.friendly`.
- `DownloadService.kt` service latar depan (thread pool, jeda/batal, notifikasi).
- `Dl.kt` pintu masuk (add/enqueue/pause/resume/redownload/delete). `Entry.kt` Bagikan, ClipActivity, QS tile.
- `Options.kt` komponen bersama modal/dialog: Pr (hasil periksa tautan), rememberProbe, InfoCard, MediaChoice (Video/Audio + resolusi atau bitrate), BrowseLink.
- `AppTheme.kt` SdmTheme (dipakai layar utama + modal Bagikan). `ShareSheet.kt` modal Bagikan/clipboard (Video/Audio MP3/File + kualitas). `Browser.kt` browser SDM (WebView) yang mendeteksi video + dialog pilih unduhan.
- UI: `Theme.kt` (palet PC, komponen), `MainActivity.kt` (drawer PUSAT/KATEGORI, daftar, filter), `Dialogs.kt` (Unduhan baru, konfirmasi hapus), `SettingsScreen.kt`.
- Ikon: `res/drawable/ic_*.xml` dibuat dari SVG PC oleh `tools/make_assets.py`; ikon launcher dari `icons/icon.png` PC (adaptive, latar #FAFAF9).

## Yang sudah dikerjakan
- 2026-11-27 (0.2.0): permintaan Rama: samakan UI/ikon app dengan versi PC, perbaiki unduhan Android yang belum jalan.
  1. UI ditulis ulang mengikuti PC: palet netral terang/gelap, sidebar PUSAT (Semua/Berjalan/Selesai/Antrian) + KATEGORI (Compressed/Program/Video/Music/Document) + kartu Total Unduhan, pencarian, filter tanggal, urut, pil status, ikon jenis file berwarna, menu titik tiga (Buka file/folder, Jeda, Lanjutkan, Unduh ulang, Salin tautan, Hapus + kotak "Hapus juga file"), footer kecepatan, dialog Unduhan baru, Pengaturan.
  2. Ikon app = ikon PC (bola dunia + panah hijau), ikon vektor UI = SVG PC.
  3. Unduhan: penyebab dugaan belum jalan = semua link lewat yt-dlp bawaan library (versi lama). Sekarang file biasa memakai Fetcher sendiri (multi-koneksi, resume), yt-dlp hanya untuk situs video / halaman web dan diperbarui otomatis. Galat ditampilkan jelas di kartu (bisa disalin).
  4. Fetcher diuji pada JVM (server lokal): multi-koneksi+redirect, tanpa Range, nama dari Content-Disposition, jeda lalu lanjut, HTML -> NotFileException, 404 — semua lolos, hash file cocok.
  Belum diuji di HP: UI Compose, service, MediaStore, yt-dlp (sandbox tanpa Android SDK/jaringan Maven).

- 2026-11-27 (0.3.0): tiga permintaan Rama setelah build 0.2.0:
  1. Bagikan → "Unduh via SDM" kini menampilkan modal (ShareSheet) untuk memilih Otomatis/Video/Audio MP3/File + kualitas (720p/1080p/Maks) sebelum mengunduh. Tombol cepat clipboard memakai modal yang sama. Pengaturan > "Saat Bagikan" bisa diubah ke "Langsung unduh" (Prefs.askShare). Ada pintasan "Cari video di halaman" yang membuka browser SDM.
  2. Notifikasi unduhan: judul nama file, progres bar, "45% · 2,3 MB/s · 1 mnt lagi", tombol Jeda dan Batal. Bila >1 unduhan berjalan: tiap unduhan punya notifikasi sendiri + ringkasan "Mengunduh N file". Notifikasi "Unduhan selesai" dan "Unduhan gagal" juga ada. Pembaruan dibatasi tiap 500 ms.
  3. Video yang linknya tidak bisa dibagikan: Browser SDM (ikon globe di layar utama, atau dari modal Bagikan). Mendeteksi alamat media dari lalu lintas halaman (HLS .m3u8, DASH .mpd, .mp4/.webm/.mp3, dll.) + elemen <video> lewat JS; tombol "Unduh (N)" membuka daftar. Stream → yt-dlp, file langsung → Fetcher, keduanya mengirim Referer + cookie dari browser (Item.ref). Opsi "Halaman ini (yt-dlp)" selalu ada. Tidak bisa: video DRM, dan blob tanpa manifest yang terdeteksi.
  Diuji di JVM: Fetcher dengan Referer wajib (403 tanpa, sukses dengan). Belum diuji di HP: modal, notifikasi, browser (butuh WebView).

- 2026-11-27 (0.4.0): perbaikan UI/perilaku dari Rama:
  1. Judul modal Bagikan = "Unduh via Smart Download Manager" (label di daftar Bagikan Android masih "Unduh via SDM" di strings.xml).
  2. Video: pilihan jenis hanya Video / Audio (tanpa kata MP3; hasil tetap MP3). Video: 720p/1080p/Maks. Audio: bitrate 128/192/256/320 kbps (Item.abr, Prefs.abr, yt-dlp --audio-quality NNNK). Bitrate bawaan juga ada di Pengaturan.
  3. Dialog Unduhan baru (+) dan modal Bagikan: jenis otomatis. Tautan diperiksa dulu: file langsung (apk/dokumen/suara/dll.) -> hanya kartu info, tanpa pilihan; situs video atau halaman web -> baru muncul Video/Audio + kualitas.
  4. Kasus filecoast.com/d/xxxx (halaman penyimpanan file, bukan file langsung, yt-dlp "Unsupported URL"): pesan galat kini "Halaman ini perlu dibuka di browser SDM", ikon aksi cepat item gagal jadi globe (buka Browser SDM), menu titik tiga ada "Buka di browser SDM", dialog/modal menampilkan "Buka di Browser SDM" untuk halaman web. Browser SDM sekarang juga mengambil alih tombol unduh file di situs (DownloadListener -> Fetcher dengan Referer + cookie). Tidak bisa otomatis menekan tombol/menunggu hitung mundur/captcha situs: pengguna melakukannya di Browser SDM.
  Diuji: kompilasi kode non-UI + tes JVM Fetcher (lolos). Belum diuji di HP: semua UI, browser, DownloadListener.

## Belum dikerjakan / ide
- Kategori buatan sendiri, dialog Unduhan selesai khusus, layar penuh (fullscreen) video di browser SDM.
- Jika build GitHub Actions gagal: kirim log galatnya ke Claude.

## Catatan
- Data lama (build 0.1.0) tetap terbaca; unduhan yang terhenti saat app ditutup menjadi "Dijeda" dan bisa dilanjutkan.
