# Smart Download Manager — Android (build 0.2.0)

Versi Android dari Smart Download Manager (versi Windows: https://github.com/penggunapribadi008/Smart-Download-Manager).
Tampilan, palet warna, ikon, dan nama kategori disamakan dengan versi PC.

## Fitur
- **File biasa** (zip, apk, pdf, dll.): mesin unduh sendiri — beberapa koneksi sekaligus (1–8), jeda/lanjut, ulang otomatis, batas kecepatan.
- **Situs video** (YouTube, TikTok, Instagram, dll.): yt-dlp + ffmpeg di dalam aplikasi, diperbarui otomatis tiap 12 jam.
- File disimpan ke `Download/SDM/<Kategori>` (Compressed, Program, Video, Music, Document).
- Sidebar PUSAT/KATEGORI (geser dari kiri), pencarian, filter tanggal, urut, pil status, menu titik tiga, pilih banyak (tekan lama), tema terang/gelap/ikut sistem.

## Cara memakai
1. **Bagikan → Unduh via SDM** dari TikTok/Instagram/Chrome/YouTube (langsung jalan).
2. **Tombol +** di aplikasi: dialog "Unduhan baru" (tautan dari clipboard terisi otomatis).
3. **Tombol cepat**: salin link → panel notifikasi → "Unduh clipboard" (tambahkan lewat ikon pensil di Pengaturan Cepat).

## Membangun APK
Unggah isi folder ini ke repo GitHub → tab Actions → "Build APK" → pra-rilis `SDM-Android.apk` muncul di Releases.

## Catatan
- Mesin unduh file (Fetcher) sudah diuji pada JVM terhadap server lokal (multi-koneksi, redirect, tanpa Range, jeda/lanjut, HTML, 404; hash file cocok).
- Tampilan (Compose) belum pernah dikompilasi penulisnya. Jika build gagal, kirim log galatnya.
- `tools/make_assets.py` membuat ulang ikon vektor dan ikon launcher dari aset PC.
