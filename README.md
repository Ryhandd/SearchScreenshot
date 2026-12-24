<div align="center">

<img src="docs/logo.svg" width="112" alt="Logo SearchScreenshot">

# SearchScreenshot

**Cari kata di dalam screenshot, langsung di HP, tanpa internet**

Lupa nomor resi, bukti transfer, atau link yang pernah di-screenshot? Ketik satu kata yang kamu ingat. Kata itu langsung distabilo kuning di gambarnya.

[![Release](https://img.shields.io/github/v/release/Ryhandd/SearchScreenshot?style=for-the-badge&color=ffe04a&labelColor=14181f)](https://github.com/Ryhandd/SearchScreenshot/releases/latest)
[![Downloads](https://img.shields.io/github/downloads/Ryhandd/SearchScreenshot/total?style=for-the-badge&color=f7f9fb&labelColor=14181f)](https://github.com/Ryhandd/SearchScreenshot/releases)
[![Uji](https://img.shields.io/github/actions/workflow/status/Ryhandd/SearchScreenshot/uji.yml?branch=main&style=for-the-badge&labelColor=14181f&label=uji)](https://github.com/Ryhandd/SearchScreenshot/actions/workflows/uji.yml)
![Android](https://img.shields.io/badge/Android-11%2B-3ddc84?style=for-the-badge&logo=android&logoColor=white&labelColor=14181f)
![License](https://img.shields.io/badge/license-MIT-a3adb8?style=for-the-badge&labelColor=14181f)

[**Download versi terbaru**](https://github.com/Ryhandd/SearchScreenshot/releases/latest) · [Changelog](CHANGELOG.md) · [Laporkan masalah](https://github.com/Ryhandd/SearchScreenshot/issues)

<br>

<img src="docs/pratinjau.png" width="100%" alt="Empat layar SearchScreenshot: galeri, hasil pencarian dengan sorotan kuning, layar detail, dan sensor dalam mode gelap">

<sub>Tangkapan layar asli dari aplikasinya. Isi screenshot di dalamnya contoh, bukan data orang.</sub>

</div>

---

## Daftar isi

- [Fitur](#fitur)
- [Instalasi](#instalasi)
- [Cara pakai](#cara-pakai)
- [Privasi dan izin](#privasi-dan-izin)
- [Hal yang perlu diketahui](#hal-yang-perlu-diketahui)
- [Cara kerja](#cara-kerja)
- [Build sendiri dan membuat rilis](#build-sendiri-dan-membuat-rilis)
- [Lisensi](#lisensi)

## Fitur

| | Fitur | Keterangan |
|---|---|---|
| 🔎 | **Cari isi screenshot** | Hasil muncul sambil mengetik. Bisa beberapa kata sekaligus dengan urutan bebas, dan `350000` juga menemukan `Rp350.000`. Kata 5 huruf ke atas tetap ketemu walau ada hurufnya yang salah terbaca (`l` jadi `I`, `rn` jadi `m`, `0` jadi `O`). |
| 🖍️ | **Sorotan di gambar** | Kata yang cocok distabilo tepat di tempatnya. Kalau ada banyak, tinggal lompat dari satu ke berikutnya. |
| 🗂️ | **Filter jenis** | Transaksi, resi, chat, dan link. Jenisnya ditentukan otomatis dari isi teksnya. |
| 📅 | **Filter tanggal** | Hari ini, 7 hari, 30 hari, tahun ini, atau rentang tanggal sendiri. |
| 🕘 | **Riwayat pencarian** | Muncul saat kotak pencarian diketuk. Bisa dihapus satu per satu atau semuanya. |
| ⭐ | **Favorit** | Screenshot yang sering dicari punya tab sendiri. |
| 📋 | **Salin teks** | Semua teks sekaligus, atau baris yang diketuk saja. |
| 🔢 | **Nomor penting** | Nomor resi, nomor rekening, virtual account, dan jumlah uang tersalin dengan satu ketukan, tanpa titik dan spasi. |
| 🔳 | **Kode QR** | Link, WiFi, dan QRIS di dalam kode QR ikut bisa dicari. Link-nya bisa dibuka, password WiFi-nya bisa disalin. |
| 🔗 | **Buka link** | Link di dalam gambar bisa langsung dibuka. Kalau ada beberapa, tinggal pilih. |
| 👆 | **Geser** | Dari screenshot yang dibuka, geser ke samping untuk hasil berikutnya. |
| 📤 | **Bagikan** | Kirim gambar aslinya ke aplikasi lain. |
| ⬛ | **Sensor** | Tutup nama, nomor, atau kode QR sebelum dibagikan. Bagian itu hitam di salinan yang dikirim, gambar aslinya tidak berubah. |
| ☑️ | **Pilih banyak** | Bagikan, jadikan favorit, atau hapus beberapa screenshot sekaligus. |
| 🗑️ | **Hapus ke sampah** | Masuk ke sampah Android dan bisa langsung diurungkan. |
| 🧹 | **Bersih-bersih** | Menemukan gambar kembar dan yang sudah lebih dari 3, 6, atau 12 bulan. |
| 📥 | **Baca gambar dari aplikasi lain** | Bagikan gambar ke **Baca teks (SSS)**, teksnya langsung bisa disalin. Gambar itu tidak disimpan. |
| 📁 | **Folder lain** | Gambar WhatsApp dan folder Download bisa ikut dibaca. Mati sampai kamu menyalakannya. |
| 🔒 | **Kunci aplikasi** | Sidik jari, wajah, atau PIN HP. Terkunci langsung, atau setelah ditinggal 1, 5, atau 15 menit. Mati sampai kamu menyalakannya. |
| 🎨 | **Tema** | Ikut HP, selalu terang, atau selalu gelap. |
| ⚡ | **Scan otomatis** | Screenshot baru dibaca sendiri walau aplikasinya ditutup. |
| 🌙 | **Jalan di latar belakang** | Membaca ratusan screenshot lama bisa ditinggal, layar mati pun tetap jalan. Progresnya ada di notifikasi, yang hilang sendiri kalau sudah selesai. |
| ✈️ | **Tanpa internet** | APK-nya tidak punya izin internet, jadi isi screenshot tidak bisa dikirim ke mana pun. |

## Instalasi

1. Buka [halaman rilis](https://github.com/Ryhandd/SearchScreenshot/releases/latest) lalu unduh file `.apk`.
2. Buka filenya. Kalau Android bertanya, izinkan pemasangan dari sumber ini.
3. Buka **SSS** (singkatan SearchScreenshot, nama di layar beranda) lalu ketuk **Izinkan akses foto** dan pilih **Izinkan semua**.

Butuh Android 11 atau lebih baru. Versi berikutnya tinggal dipasang di atas versi lama.

## Cara pakai

- **Mencari:** ketik di kotak atas. Semua kata yang diketik harus ada di screenshot itu.
- **Mempersempit:** pilih jenis di bawah kotak pencarian, atau ketuk tanggal di sebelah kanan.
- **Menyalin sebagian:** buka screenshotnya, ketuk baris yang mau diambil, lalu **Salin**.
- **Menyensor:** buka screenshotnya, ketuk **Sensor**, ketuk baris atau kode QR yang mau ditutup, lalu **Bagikan**.
- **Memperbesar:** cubit gambarnya atau ketuk dua kali.
- **Memilih banyak:** tahan satu gambar, lalu ketuk yang lain.
- **Membaca gambar dari aplikasi lain:** di aplikasi itu, bagikan gambarnya ke **Baca teks (SSS)**.
- **Membaca folder lain:** Pengaturan → **Gambar WhatsApp** atau **Folder Download**.
- **Bersih-bersih:** Pengaturan → **Bersih-bersih**. Dari gambar kembar satu disimpan dan sisanya sudah dipilih. Yang lama kamu pilih sendiri. Favorit tidak ikut dipilih.
- **Mengunci:** Pengaturan → **Kunci aplikasi**. HP harus sudah punya kunci layar.
- **Mengganti tema:** Pengaturan → **Tema**, lalu pilih **Ikut HP**, **Terang**, atau **Gelap**.

## Privasi dan izin

| Izin | Untuk apa |
|---|---|
| Foto (`READ_MEDIA_IMAGES`, atau `READ_EXTERNAL_STORAGE` di Android 11 dan 12) | Membaca screenshot, dan folder lain yang kamu nyalakan. Foto selain itu tidak dibuka. |
| Hanya foto pilihan (`READ_MEDIA_VISUAL_USER_SELECTED`) | Supaya tetap jalan kalau kamu cuma memberi akses ke sebagian foto. |
| Biometrik (`USE_BIOMETRIC`) | Kunci aplikasi. |
| Jalan saat HP dinyalakan (`RECEIVE_BOOT_COMPLETED`) | Supaya scan otomatis tetap jalan setelah HP dinyalakan ulang. |
| Layanan latar depan (`FOREGROUND_SERVICE`, `FOREGROUND_SERVICE_DATA_SYNC`) dan `WAKE_LOCK` | Supaya membaca banyak screenshot tidak berhenti saat aplikasinya ditinggal atau layarnya mati. Hanya dipakai selama itu. |
| Notifikasi (`POST_NOTIFICATIONS`) | Menunjukkan sudah sampai mana. Boleh ditolak, membacanya tetap jalan. |

**Tidak ada izin internet.** Library ML Kit sebenarnya meminta izin itu untuk mengirim statistik, dan di sini izinnya dicabut. Tiap build diperiksa otomatis: kalau izin itu muncul lagi, build-nya gagal. Database teks dan riwayat pencarian ada di penyimpanan pribadi aplikasi dan tidak ikut dicadangkan ke cloud.

Gambar yang dibagikan dari aplikasi lain hanya dibaca saat itu juga, tanpa izin foto. Salinan yang disensor dibuat baru dari gambarnya saja, tanpa lokasi atau nama file aslinya.

## Hal yang perlu diketahui

- Yang dibaca baru **huruf Latin** (Indonesia, Inggris, dan sejenisnya).
- Yang dihitung screenshot adalah gambar di folder yang namanya memuat *Screenshot*, *Screencapture*, atau *Tangkapan layar*, dan gambar yang nama filenya diawali *Screenshot*. Gambar WhatsApp dan folder Download ikut kalau dinyalakan.
- Kalau **Visibilitas media** di WhatsApp dimatikan, WhatsApp menyembunyikan gambarnya dari aplikasi lain, jadi tidak bisa dibaca di sini juga.
- Hasil bacanya sangat dekat, tapi tidak selalu tepat 100%, apalagi untuk tulisan kecil atau di atas foto. Untuk nomor rekening dan link yang penting, cocokkan dulu dengan gambarnya.
- Jenis dan nomor penting ditentukan dengan aturan sederhana, jadi sesekali bisa meleset. Pencariannya sendiri tidak bergantung pada keduanya.
- Sensor menutup baris dan kode QR yang terbaca. Tulisan yang tidak terbaca dan gambar seperti foto profil tidak bisa ditutup, jadi lihat dulu hasilnya sebelum dikirim.
- Membaca semua screenshot lama butuh waktu di awal. Aplikasinya boleh ditinggal, dan yang sudah terbaca bisa langsung dicari. Setelah semuanya terbaca, teks yang kurang jelas dibaca ulang supaya lebih tepat.
- Android 15 ke atas membatasi pekerjaan panjang di latar belakang sampai 6 jam sehari. Kalau belum selesai, sisanya dicicil, atau lanjut lagi begitu aplikasinya dibuka.
- HP yang agresif menghemat baterai bisa menunda scan otomatis atau menghentikan aplikasi yang ditinggal. Sisanya dibaca begitu aplikasinya dibuka lagi.

## Cara kerja

1. Android membangunkan aplikasi sebentar tiap ada gambar baru. Di sela itu tidak ada proses yang jalan. Kalau yang harus dibaca lebih dari 20, sebuah layanan dengan notifikasi menjaga supaya pekerjaannya selesai.
2. Teksnya dibaca di HP dengan [ML Kit Text Recognition](https://developers.google.com/ml-kit/vision/text-recognition/v2/android), yang modelnya sudah ada di dalam APK. Screenshot panjang dibaca per potongan, dan baris yang meragukan dibaca ulang lalu diambil hasil yang paling banyak disepakati. Kalau yang harus dibaca banyak, semuanya dibaca sekali dulu supaya cepat bisa dicari, baru setelah itu baris yang meragukan diperiksa.
3. Kode QR dibaca dengan [ML Kit Barcode Scanning](https://developers.google.com/ml-kit/vision/barcode-scanning/android), yang juga ada di dalam APK.
4. Teks dan letak tiap kata disimpan di SQLite. Letak itulah yang dipakai untuk menggambar sorotan dan menutup baris yang disensor.

| Folder | Isi |
|---|---|
| `app/…/core` | Pencarian, pengenalan jenis, link, nomor penting, isi kode QR, gambar kembar, dan tanggal. Kotlin murni dan dites terpisah. |
| `app/…/data`, `scan`, `security` | Database, daftar gambar, OCR, scan otomatis, salinan yang disensor, dan kunci. |
| `app/…/ui` | Tampilan, dibuat dengan Jetpack Compose. |
| `e2e` | Tes tiap fitur lewat APK rilis di Android virtual, dengan screenshot contoh. |

## Build sendiri dan membuat rilis

Perlu JDK 17 dan Android SDK 36.

```bash
./gradlew :app:testDebugUnitTest     # tes unit
./gradlew :app:assembleRelease       # APK di app/build/outputs/apk/release
```

Tanpa keystore, APK ditandatangani kunci debug. Untuk kunci sendiri, isi `keystore.properties` (`storeFile`, `storePassword`, `keyAlias`, `keyPassword`). File itu tidak ikut ke Git.

Tiap push diuji di Android 11, 14, dan 17 oleh [`uji.yml`](.github/workflows/uji.yml), termasuk update dari versi terakhir yang sudah dirilis. Untuk rilis, tambahkan bagian versinya di `CHANGELOG.md` lalu push tag `v1.2.3`. [`rilis.yml`](.github/workflows/rilis.yml) mengulang semua tes itu dan hanya menerbitkan APK kalau semuanya lolos.

## Lisensi

Kode: [MIT](LICENSE). Huruf [Schibsted Grotesk](https://github.com/google/fonts/tree/main/ofl/schibstedgrotesk): [SIL Open Font License](licenses/SchibstedGrotesk-OFL.txt). ML Kit mengikuti [ketentuan dari Google](https://developers.google.com/ml-kit/terms).
