# Smart Download Manager — Android (build 0.1.0, BELUM DIKOMPILASI)

Aplikasi mandiri (Kotlin) untuk mengunduh langsung ke HP dari TikTok, Instagram, YouTube, dan link biasa.
Mesin: yt-dlp + ffmpeg di dalam aplikasi (pustaka `youtubedl-android`). File disimpan di `Download/SDM`.

## Cara memakai
1. **Bagikan → Unduh via SDM**: di TikTok/Instagram/Chrome ketuk Bagikan, pilih "Unduh via SDM".
   YouTube: titik tiga → Bagikan → "Unduh via SDM". Tidak ada layar tambahan, unduhan langsung jalan.
   Tips: pin "Unduh via SDM" di baris atas menu Bagikan (tekan lama ikonnya → Pin).
2. **Tombol cepat**: salin link, tarik panel notifikasi, ketuk "Unduh clipboard"
   (tambahkan lewat ikon pensil di panel Pengaturan Cepat).
3. **Di dalam aplikasi**: tempel link, atau ketuk banner "Link di clipboard".

Pilihan Video / Audio MP3 / kualitas (720p, 1080p, Maks) ada di layar utama dan dipakai oleh semua cara di atas.

## Membangun APK
1. Buat repo GitHub baru, unggah isi folder ini.
2. Tab Actions → "Build APK" → unduh artefak `SDM-Android-debug-apk` → pasang `app-debug.apk`.

## Catatan
- Kode ditulis tanpa kompilasi. Jika build gagal, kirim log galatnya.
- Nama kelas `youtubedl-android` (versi 0.17.2) dan `updateYoutubeDL(ctx)` perlu dicek jika ada galat kompilasi.
- Jika YouTube gagal: ketuk "Perbarui mesin unduh" (yt-dlp sering berubah).
