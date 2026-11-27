# KONTEKS PROYEK — Smart Download Manager (Android)

Pemilik: Rama. Diperbarui Claude tiap chat baru; unggah file ini di awal chat supaya tidak perlu menjelaskan ulang.

## Ringkasan
Versi Android dari Smart Download Manager (app PC: Rust + Slint, repo penggunapribadi008/Smart-Download-Manager, file konteks PC ada di repo itu).
Stack: Kotlin + Jetpack Compose, minSdk 29, targetSdk 34. Build lewat GitHub Actions (`.github/workflows/android.yml`, pra-rilis `build-N`).
Versi saat ini: 0.2.0 (versionCode 2).

## Struktur kode (app/src/main/java/app/sdm/android)
- `Model.kt` Item, enum Mode/Kind/St, `Fmt` (format ukuran/tanggal, kategori, ikon jenis file; sama dengan PC).
- `Store.kt` Store (daftar unduhan, SharedPreferences, listener) + Prefs (tema, koneksi, batas kecepatan, dll.).
- `Storage.kt` berkas .part sementara + simpan ke Download/SDM/<Kategori> via MediaStore.
- `Fetcher.kt` mesin unduh file langsung (Probe, Http, segmen paralel, jeda/lanjut, Limiter). Murni JVM, bisa diuji tanpa Android.
- `Downloader.kt` pembungkus yt-dlp (+ auto-update 12 jam) dan `Errors.friendly`.
- `DownloadService.kt` service latar depan (thread pool, jeda/batal, notifikasi).
- `Dl.kt` pintu masuk (add/enqueue/pause/resume/redownload/delete). `Entry.kt` Bagikan, ClipActivity, QS tile.
- UI: `Theme.kt` (palet PC, komponen), `MainActivity.kt` (drawer PUSAT/KATEGORI, daftar, filter), `Dialogs.kt` (Unduhan baru, konfirmasi hapus), `SettingsScreen.kt`.
- Ikon: `res/drawable/ic_*.xml` dibuat dari SVG PC oleh `tools/make_assets.py`; ikon launcher dari `icons/icon.png` PC (adaptive, latar #FAFAF9).

## Yang sudah dikerjakan
- 2026-11-27 (0.2.0): permintaan Rama: samakan UI/ikon app dengan versi PC, perbaiki unduhan Android yang belum jalan.
  1. UI ditulis ulang mengikuti PC: palet netral terang/gelap, sidebar PUSAT (Semua/Berjalan/Selesai/Antrian) + KATEGORI (Compressed/Program/Video/Music/Document) + kartu Total Unduhan, pencarian, filter tanggal, urut, pil status, ikon jenis file berwarna, menu titik tiga (Buka file/folder, Jeda, Lanjutkan, Unduh ulang, Salin tautan, Hapus + kotak "Hapus juga file"), footer kecepatan, dialog Unduhan baru, Pengaturan.
  2. Ikon app = ikon PC (bola dunia + panah hijau), ikon vektor UI = SVG PC.
  3. Unduhan: penyebab dugaan belum jalan = semua link lewat yt-dlp bawaan library (versi lama). Sekarang file biasa memakai Fetcher sendiri (multi-koneksi, resume), yt-dlp hanya untuk situs video / halaman web dan diperbarui otomatis. Galat ditampilkan jelas di kartu (bisa disalin).
  4. Fetcher diuji pada JVM (server lokal): multi-koneksi+redirect, tanpa Range, nama dari Content-Disposition, jeda lalu lanjut, HTML -> NotFileException, 404 — semua lolos, hash file cocok.
  Belum diuji di HP: UI Compose, service, MediaStore, yt-dlp (sandbox tanpa Android SDK/jaringan Maven).

## Belum dikerjakan / ide
- Kategori buatan sendiri, dialog Unduhan selesai khusus, tombol video di browser (itu fitur ekstensi PC).
- Jika build GitHub Actions gagal: kirim log galatnya ke Claude.

## Catatan
- Data lama (build 0.1.0) tetap terbaca; unduhan yang terhenti saat app ditutup menjadi "Dijeda" dan bisa dilanjutkan.
