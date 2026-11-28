# Smart Download Manager — Android (v1.0.0)

Versi Android dari Smart Download Manager (versi Windows: https://github.com/penggunapribadi008/Smart-Download-Manager).
Tampilan, palet warna, ikon, dan nama kategori disamakan dengan versi PC.

## Fitur
- Notifikasi unduhan dengan persen, kecepatan, sisa waktu, dan tombol Jeda/Batal.
- **File biasa** (zip, apk, pdf, dll.): mesin unduh sendiri — beberapa koneksi sekaligus (1–8), jeda/lanjut, ulang otomatis, batas kecepatan.
- **Situs video** (YouTube, TikTok, Instagram, dll.): yt-dlp + ffmpeg di dalam aplikasi, diperbarui otomatis tiap 12 jam.
- File disimpan ke `Download/SDM/<Kategori>` (Compressed, Program, Video, Music, Document).
- Sidebar PUSAT/KATEGORI (geser dari kiri), pencarian, filter tanggal, urut, pil status, menu titik tiga, pilih banyak (tekan lama), tema terang/gelap/ikut sistem.

## Cara memakai
1. **Bagikan → Unduh via SDM** dari TikTok/Instagram/Chrome/YouTube: muncul modal: untuk video pilih Video/Audio + kualitas (resolusi atau bitrate); file biasa otomatis. (Bisa diubah jadi "Langsung unduh" di Pengaturan.)
2. **Tombol +** di aplikasi: dialog "Unduhan baru" (tautan dari clipboard terisi otomatis).
3. **Browser SDM** (ikon globe): untuk video yang tidak bisa dibagikan linknya. Buka situsnya, putar videonya, ketuk "Unduh (N)" dan pilih. Tombol unduh file di situs juga otomatis diambil SDM. Video DRM tidak bisa.
4. **Tombol cepat**: salin link → panel notifikasi → "Unduh clipboard" (tambahkan lewat ikon pensil di Pengaturan Cepat).

## Pembaruan otomatis
- Versi aplikasi tampil di paling bawah sidebar (mis. `v1.0.0`) dan di Pengaturan > Pembaruan.
- Saat aplikasi dibuka (maks. tiap 6 jam) SDM memeriksa rilis **Latest** di repo GitHub ini. Bila versinya lebih baru, APK diunduh otomatis lalu layar pemasang Android dibuka (Android tetap meminta persetujuanmu). Bisa dimatikan atau dicek manual di Pengaturan.
- **Cara merilis versi baru:** ubah `val appVersion = "1.0.0"` di `app/build.gradle.kts` (mis. `"1.0.1"`), unggah ke GitHub. Actions membangun APK dan menerbitkan rilis `v1.0.1` sebagai Latest. versionCode dihitung otomatis.
- Syarat: repo publik; APK harus ditandatangani dengan kunci yang sama (lihat CARA-SIGN-APK.md) supaya bisa menimpa-instal.

## Membangun APK
Unggah isi folder ini ke repo GitHub → tab Actions → "Build APK" → pra-rilis `SDM-Android.apk` muncul di Releases.

## Catatan
- Mesin unduh file (Fetcher) sudah diuji pada JVM terhadap server lokal (multi-koneksi, redirect, tanpa Range, jeda/lanjut, HTML, 404; hash file cocok).
- Tampilan (Compose) belum pernah dikompilasi penulisnya. Jika build gagal, kirim log galatnya.
- `tools/make_assets.py` membuat ulang ikon vektor dan ikon launcher dari aset PC.
