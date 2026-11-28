# KONTEKS PROYEK — Smart Download Manager (Android)

Pemilik: Rama. Diperbarui Claude tiap chat baru; unggah file ini di awal chat supaya tidak perlu menjelaskan ulang.

## Ringkasan
Versi Android dari Smart Download Manager (app PC: Rust + Slint, repo penggunapribadi008/Smart-Download-Manager, file konteks PC ada di repo itu).
Stack: Kotlin + Jetpack Compose, minSdk 29, targetSdk 34. Build lewat GitHub Actions (`.github/workflows/android.yml`, pra-rilis `build-N`).
Versi saat ini: 1.0.6 (versionCode dihitung otomatis dari `appVersion` di app/build.gradle.kts: 1.2.3 -> 10203).

## Struktur kode (app/src/main/java/app/sdm/android)
- `Model.kt` Item, enum Mode/Kind/St, `Fmt` (format ukuran/tanggal, kategori, ikon jenis file; sama dengan PC).
- `Store.kt` Store (daftar unduhan, SharedPreferences, listener) + Prefs (tema, koneksi, batas kecepatan, dll.).
- `Storage.kt` berkas .part sementara + simpan ke Download/SDM/<Kategori> via MediaStore.
- `Fetcher.kt` mesin unduh file langsung (Probe, Http, segmen paralel, jeda/lanjut, Limiter). Murni JVM, bisa diuji tanpa Android.
- `Downloader.kt` pembungkus yt-dlp (+ auto-update 12 jam) dan `Errors.friendly`.
- `DownloadService.kt` service latar depan (thread pool, jeda/batal, notifikasi).
- `Dl.kt` pintu masuk (add/enqueue/pause/resume/redownload/delete). `Entry.kt` Bagikan, ClipActivity, QS tile.
- `Options.kt` komponen bersama modal/dialog: Pr (hasil periksa tautan), rememberProbe, InfoCard, MediaChoice (Video/Audio + resolusi atau bitrate), BrowseLink.
- `Updater.kt` (cek rilis latest GitHub, bandingkan versi, unduh APK, pasang via FileProvider) + `UpdateUi.kt` (dialog pembaruan, dipasang di akar app).
- `Preview.kt` pratinjau sebelum unduh (Previews.forMedia via yt-dlp --dump-single-json, forPage og:image/og:title, forVideoFile frame lewat MediaMetadataRetriever dengan Referer/cookie). Komponen UI-nya di `Options.kt` (ThumbBox, NameField, rememberPreview, InfoCard, PreviewRow).
- `Thumbs.kt` thumbnail video (MediaMetadataRetriever -> JPEG di cache/thumbs/<id>.jpg).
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

- 2026-11-28: tanda tangan APK. Workflow kini `assembleRelease` dan menandatangani dengan keystore dari GitHub Secrets (SDM_KEYSTORE_BASE64, SDM_KEYSTORE_PASSWORD, SDM_KEY_ALIAS="Smart Download Manager", SDM_KEY_PASSWORD). Tanpa secret, build tetap jalan dengan kunci debug. Keystore (sdm-release.jks) dibuat Claude, TIDAK ada di repo (.gitignore); password hanya ada di CARA-SIGN-APK.md milik Rama. Pindah dari kunci debug ke kunci rilis: uninstall versi lama sekali. Belum diuji karena build tidak bisa dijalankan di sandbox.

- 2026-11-28 (lanjutan 0.4.0): laporan Rama: di Browser SDM video muncul/terputar tapi unduhan tetap gagal "Halaman ini perlu dibuka di browser SDM" (4 item gagal duplikat untuk filecoaster.com/d/...). Penyebab: video tidak terdeteksi (alamat tanpa ekstensi .mp4), sehingga yang terpilih hanya opsi "Halaman ini (yt-dlp)". Perbaikan:
  1. Deteksi video: permintaan GET ber-header Range (cara pemutar meminta media) dianggap kandidat walau tanpa ekstensi; .m3u8 di mana saja pada path; JS juga memindai <video>/<audio>/<source> di iframe satu-origin + performance entries (video/audio).
  2. Browser menampilkan bar "Video terdeteksi (N) — ketuk untuk mengunduh". Dialog unduh: kandidat terdeteksi di atas, opsi "Halaman ini (yt-dlp)" di bawah dengan peringatan; bila kosong ada petunjuk putar video dulu.
  3. Dl.add memakai ulang item yang sama (gagal/dijeda) dengan pengaturan baru, tidak lagi menumpuk duplikat.
  4. Pop-up (heads-up) "Unduhan dimulai" seperti Chrome (channel baru sdm_events, importance tinggi, tanpa suara, hilang 5 detik); selesai/gagal juga memakai channel itu.
  Belum bisa: video yang hanya berupa blob/MSE tanpa alamat media yang terlihat, atau di iframe lintas-origin tanpa permintaan Range/ekstensi. Jika video Rama masih tak terdeteksi, perlu tahu alamat videonya (minta Rama membuka halaman, putar, dan melaporkan apa yang tampil di daftar deteksi).

- 2026-11-28 (lanjutan 0.4.0): Rama konfirmasi deteksi video di Browser SDM sudah bekerja (video terdeteksi + opsi halaman). Perubahan teks/perilaku yang diminta:
  1. Dihapus: deskripsi bitrate ("Hasil MP3. Bitrate tertinggi…") dan peringatan DRM di dialog unduh browser. Teks dialog browser kini hanya "Putar video untuk mendeteksi".
  2. Pesan item gagal (halaman butuh browser) kini: "Ketuk icon browser disamping, lalu putar video" (Errors.NEED_BROWSER; Errors.needsBrowser juga mengenali pesan lama).
  3. Opsi "Halaman ini (yt-dlp)" dihapus dari dialog browser, kecuali halaman dari situs yang dikenal yt-dlp (Dl.isMediaUrl: YouTube, TikTok, dll.).
  4. Setelah satu unduhan berhasil, item GAGAL dari tautan/halaman yang sama dibuang otomatis (Item.origin = tautan awal yang dibuka di browser, Item.ref = halaman; plus item gagal "butuh browser" dengan host halaman yang sama). File tidak dihapus.

- 2026-11-28: versi 1.0.0 + auto update. Permintaan Rama: versi tampil di paling bawah sidebar ("v1.0.0") dan auto update dari rilis latest GitHub.
  1. Versi: `appVersion = "1.0.0"` di build.gradle.kts; versionCode otomatis; tampil di sidebar bawah, Pengaturan > Pembaruan, dan Tentang.
  2. Auto update: saat app dibuka (maks tiap 6 jam; Prefs.autoUpdate default Ya) memanggil api.github.com/repos/<repo>/releases/latest, membandingkan tag `vX.Y.Z` dengan versi terpasang, mengunduh APK, lalu membuka pemasang Android (butuh izin "pasang aplikasi dari sumber ini" sekali; Android tetap meminta persetujuan). Bila ada unduhan berjalan, pemasang tidak dibuka otomatis (dialog "siap dipasang"). Repo diambil dari env GITHUB_REPOSITORY saat build di Actions (resValue update_repo); build lokal tanpa itu = pembaruan nonaktif.
  3. Workflow: kini menerbitkan rilis `v<appVersion>` sebagai Latest (bukan pra-rilis build-N). Merilis versi baru = naikkan appVersion lalu push.
  4. Syarat: repo publik; APK ditandatangani kunci rilis yang sama (tanpa itu pembaruan gagal "bentrok tanda tangan"). APK lama (kunci debug / versi 0.x) harus di-uninstall sekali.
  Diuji di JVM: pembanding versi (11 kasus) dan unduhan APK lewat redirect (hash cocok). Belum diuji: parsing JSON GitHub (org.json), dialog, pemasangan di HP.

- 2026-11-28: v1.0.1 — thumbnail video. Permintaan Rama: untuk video yang diunduh, tampilkan thumbnail (bukan ikon). Video yang sudah selesai (kategori video) menampilkan frame video 72x44dp (crop) dengan tanda play; dibuat otomatis saat unduhan selesai (dari berkas sementara) dan secara lazy untuk video lama dari Download/SDM. File non-video tetap memakai ikon jenis file. Unduhan yang masih berjalan tetap berikon. Dihapus bersama item. Rama minta pembaruan dikirim hanya berupa file yang berubah, dalam satu folder dengan susunan path repo supaya tinggal menimpa.
  Diuji: kompilasi kode non-UI + cek sintaks UI. Belum diuji di HP (MediaMetadataRetriever butuh Android).

- 2026-11-28: v1.0.2 — permintaan Rama: (1) thumbnail juga muncul SEBELUM unduh: di modal Bagikan, dialog Unduhan baru (+), dan Browser SDM (langkah detail); (2) thumbnail mengikuti bentuk video — potret tetap potret, lanskap tetap lanskap (ThumbBox: sisi terpanjang 72dp di daftar, 88dp di modal; rasio dibatasi 0,5–2); (3) kolom "Nama file" bisa diganti sebelum mengunduh.
  Sumber pratinjau: situs video (TikTok/Reels/Shorts, dll.) = yt-dlp (judul + sampul); halaman web = og:image/og:title; file video langsung = frame via MediaMetadataRetriever; Browser SDM = poster <video>/og:image halaman, judul halaman, atau frame dari alamat video. Nama default: file = nama dari server; video = judul. Ekstensi ditambahkan otomatis (.mp4/.mp3 untuk video; ekstensi asli untuk file) bila pengguna tidak menulis ekstensi (Fmt.finalName, Item.custom). Pratinjau yang sudah dimuat disimpan sebagai thumbnail item, jadi unduhan yang masih berjalan pun sudah bergambar di daftar.
  Browser SDM: ketuk video terdeteksi -> dialog "Unduh video" (pratinjau + nama + pilihan Video/Audio untuk stream) -> Unduh. Modal Bagikan/dialog + bisa digulir dan naik di atas keyboard (windowSoftInputMode adjustResize di manifest).
  Diuji: Fmt.finalName (7 kasus), parseOg (3 kasus), kompilasi non-UI, sintaks UI. Belum diuji di HP: semua pratinjau (yt-dlp info, MediaMetadataRetriever dari URL), UI baru. Catatan: pratinjau situs video butuh mesin yt-dlp siap (beberapa detik pertama kali) dan bisa gagal diam-diam (tetap bisa unduh tanpa gambar).

- 2026-11-28: v1.0.3 — permintaan Rama: (1) rapikan UI Pengaturan; (2) auto update tidak terbaca saat aplikasi dibuka (harus tekan "Periksa pembaruan"); (3) saat modal Bagikan muncul dan ada pembaruan, beri pilihan Abaikan / Ingatkan nanti / Update; (4) Browser SDM jangan memuat ulang halaman tiap kembali.
  1. Pengaturan ditulis ulang: bagian bergaya kartu (Tampilan, Unduhan, Video & audio, Bagikan, Pembaruan, Penyimpanan, Tentang); satu baris satu pengaturan (judul + keterangan kiri, nilai/saklar/tombol kanan); pilihan lewat menu dropdown, boolean lewat saklar.
  2. Penyebab auto update tak terbaca: pemeriksaan otomatis hanya jalan saat proses aplikasi mulai, dan jeda 6 jam dicatat BAHKAN bila pemeriksaan gagal/belum ada rilis. Kini: dicek tiap aplikasi dibuka atau kembali ke depan (jeda minimum 3 menit, hanya pemeriksaan yang BERHASIL dihitung, Prefs.lastCheck). Pengaturan > Pembaruan menampilkan "Terakhir: tanggal jam · hasil" (Prefs.lastCheckNote) supaya terlihat bila gagal.
  3. Pilihan pembaruan (UpdateChoices): Update / Abaikan (Prefs.skipVersion, versi itu tidak diingatkan lagi) / Ingatkan nanti (Prefs.remindAt = +24 jam). Tampil sebagai dialog di aplikasi utama dan sebagai kartu (UpdateCard) di modal Bagikan/clipboard (cek dari ShareActivity/ClipActivity dengan ask=true: tidak unduh otomatis). Di aplikasi utama dengan Perbarui otomatis ON: tetap otomatis unduh lalu buka pemasang. Pemeriksaan manual selalu menampilkan pilihan. Bila APK selesai diunduh saat aplikasi tidak terlihat: notifikasi "Pembaruan siap dipasang" (Android melarang membuka pemasang dari latar belakang); App melacak Updater.foreground lewat ActivityLifecycleCallbacks.
  4. Browser: WebView dipindah ke BrowserHolder (dibuat di AppRoot, hidup selama aktivitas), jadi keluar masuk Browser tidak memuat ulang halaman; video dijeda saat keluar (JS pause + onPause). Membuka dari globe = lanjut halaman terakhir; permintaan alamat dari modal Bagikan memuat alamat baru. Catatan: bila Android mematikan proses aplikasi, halaman tetap harus dimuat ulang.
  Diuji: logika abaikan/ingatkan (7 kasus) + pembanding versi, kompilasi non-UI, sintaks UI. Belum diuji di HP.

- 2026-11-28: v1.0.4 — Browser SDM, dari tangkapan layar Rama (x.com/i/history: daftar berisi 30 entri pbs.twimg.com yang sebenarnya gambar). Permintaan: (1) daftar video terdeteksi ada thumbnail-nya; (2) halaman tidak perlu dideteksi.
  1. Penyebab entri sampah: penanda "permintaan ber-header Range" (v1.0.2) menandai gambar tanpa ekstensi sebagai video. Kini kandidat tanpa ekstensi/elemen video diperiksa isinya dulu (Probe.run: Range 0-0 + Referer/cookie, antrean satu thread) dan hanya diterima bila Probe.isMedia (video/*, audio/*, playlist HLS/DASH, atau octet-stream >500 KB); gambar, skrip, JSON, halaman, dan file kecil dibuang. Kandidat berekstensi (.mp4/.m3u8/dll.) dan elemen <video>/<audio> tetap langsung masuk.
  2. Daftar kandidat (LazyColumn) menampilkan thumbnail per baris (frame via MediaMetadataRetriever, dimuat satu per satu hanya untuk baris yang terlihat, cache di BrowserHolder.thumbs), mengikuti bentuk potret/lanskap; baris memuat nama, jenis + ukuran, dan host. Thumbnail yang sudah dimuat dipakai ulang di dialog detail.
  3. Opsi "Halaman ini" dihapus dari dialog Browser SDM (tidak ada lagi deteksi halaman). Unduh video situs seperti YouTube/TikTok tetap lewat Bagikan.
  Diuji: Probe.isMedia terhadap server lokal (gambar, video, HLS, biner besar/kecil, JS, HTML: 7 kasus OK), kompilasi non-UI, sintaks UI. Belum diuji di HP. Catatan: video HLS (m3u8) sering tidak bisa dibuatkan thumbnail (ikon tetap tampil); video yang dikirim dalam potongan tanpa alamat media terlihat tetap tidak terdeteksi.

- 2026-11-29: v1.0.5 — Browser SDM, dari tangkapan layar Rama (x.com, 29 kandidat semuanya stream HLS .m3u8 video.twimg.com): thumbnail baru muncul setelah memilih satu video; Rama ingin semua kandidat sudah bergambar saat daftar dibuka.
  Penyebab: thumbnail daftar memakai MediaMetadataRetriever.setDataSource(url) yang tidak bisa membaca playlist HLS; yang muncul setelah memilih adalah poster halaman (video.poster/og:image), bukan gambar per video.
  Perbaikan: Previews.forHls — ambil playlist (induk -> varian beresolusi terkecil yang punya RESOLUTION, melewati varian audio-saja), baca EXT-X-MAP (segmen inisialisasi fMP4) dan segmen pertama (dukung BYTERANGE), unduh keduanya (≤2 MB init + ≤4 MB segmen), gabung ke berkas sementara di cache/thumbs, ambil satu frame lewat MediaMetadataRetriever, lalu hapus berkas. Stream terenkripsi (EXT-X-KEY non-NONE) dan DASH (.mpd) tidak dibuatkan gambar (ikon tetap). Thumbnail kini diminta SEJAK kandidat terdeteksi (BrowserHolder.add -> requestThumb), 2 thread, jadi sebagian besar sudah siap saat daftar dibuka; baris yang belum selesai menampilkan ikon lalu berganti gambar.
  Diuji di JVM: parser playlist HLS (pickVariant/parseMedia, 10 pemeriksaan: varian terkecil, lewati audio-saja, init fMP4, segmen relatif TS, BYTERANGE, enkripsi). Belum diuji di HP: pengunduhan segmen + MediaMetadataRetriever (butuh Android); kemungkinan sebagian stream tetap tanpa gambar.

- 2026-11-29: v1.0.6 — Rama bertanya kenapa beberapa entri di daftar Browser SDM tidak punya thumbnail (x.com: entri "Video · pbs.twimg.com" bernama acak, tanpa ukuran; stream HLS sudah bergambar). Penyebab: itu bukan video melainkan gambar sampul (poster) yang masuk lewat pemindaian JS (<video>/performance entries initiatorType video) dan melewati verifikasi isi (jalur "sure" di v1.0.4 hanya diterapkan pada jalur jaringan). Perbaikan: alamat dari JS yang tidak berekstensi video/stream kini juga diverifikasi dengan Probe.isMedia (gambar ditolak). Hanya Browser.kt + versi yang berubah. Entri tanpa gambar yang masih mungkin tersisa = stream terenkripsi/DASH atau gagal diambil framenya; tetap bisa diunduh.

## Belum dikerjakan / ide
- Kategori buatan sendiri, dialog Unduhan selesai khusus, layar penuh (fullscreen) video di browser SDM.
- Jika build GitHub Actions gagal: kirim log galatnya ke Claude.

## Catatan
- Data lama (build 0.1.0) tetap terbaca; unduhan yang terhenti saat app ditutup menjadi "Dijeda" dan bisa dilanjutkan.
