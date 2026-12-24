# Changelog

Semua perubahan penting pada SearchScreenshot dicatat di sini.
Format mengikuti [Keep a Changelog](https://keepachangelog.com/id-ID/1.1.0/), versi mengikuti [SemVer](https://semver.org/lang/id/).

## [1.2.0] - 2026-12-25

### Baru
- **Pilih banyak sekaligus.** Tahan satu gambar, ketuk yang lain, lalu bagikan, hapus, atau jadikan favorit semuanya.
- **Favorit** dengan tab sendiri.
- **Geser ke samping** untuk pindah ke screenshot berikutnya tanpa kembali ke daftar.
- **Nomor penting sekali ketuk.** Nomor resi, nomor rekening, virtual account, dan jumlah uang tersalin tanpa titik dan spasi.
- **Kode QR** di gambar ikut dibaca. Link, WiFi, dan QRIS di dalamnya bisa dicari, dibuka, atau disalin.
- **Sensor sebelum dibagikan.** Ketuk baris atau kode QR yang mau ditutup. Di salinan yang dikirim bagian itu hitam, gambar aslinya tidak berubah.
- **Baca gambar dari aplikasi lain.** Bagikan gambarnya ke *SSS (Baca teks)*, teksnya langsung bisa disalin. Gambar itu tidak disimpan.
- **Gambar WhatsApp dan folder Download** bisa ikut dibaca. Nyalakan di Pengaturan.
- **Riwayat pencarian**, bisa dihapus satu per satu atau semuanya.
- **Bersih-bersih** di Pengaturan: menemukan gambar kembar dan yang sudah lama, lalu memindahkannya ke sampah sekaligus.
- **Kunci setelah ditinggal**: langsung seperti sebelumnya, atau baru setelah 1, 5, atau 15 menit.
- **Pilihan tema** di Pengaturan: ikut HP, selalu terang, atau selalu gelap. Sebelumnya aplikasinya hanya bisa mengikuti HP.

### Lebih kecil
- Unduhannya seperlima lebih kecil daripada versi 1.1.0.

### Diperbaiki
- Mengetuk dua baris teks dengan cepat sekarang memilih keduanya. Sebelumnya dianggap ketuk dua kali, jadi gambarnya malah diperbesar.
- Di mode terang, jam dan ikon Android sekarang terbaca juga di layar yang muncul sekejap saat aplikasinya dibuka. Sebelumnya warnanya putih di atas putih.

### Catatan
- Tidak ada izin baru, dan izin internet tetap tidak ada.
- Setelah update, screenshot lama dilihat sekali lagi untuk mencari kode QR. Teksnya tidak dibaca ulang dan tetap bisa dicari selama itu.
- Di Android 11, layar yang muncul sekejap saat aplikasinya dibuka tetap ikut tema HP. Android baru bisa menerima pilihan ini sejak versi 12.

## [1.1.0] - 2026-12-24

### Baru
- **Membaca screenshot lama bisa ditinggal.** Kalau yang harus dibaca banyak, pekerjaannya jalan terus walau aplikasinya ditutup atau layarnya mati. Progresnya terlihat di notifikasi, yang hilang sendiri setelah selesai.

### Lebih cepat
- Semua screenshot dibaca sekali dulu, jadi bisa dicari 1,5 sampai 2,5 kali lebih cepat daripada di versi 1.0.0 (diukur di HP virtual). Teks yang kurang jelas dibaca ulang sesudahnya, dan hasil akhirnya persis seteliti versi 1.0.0.
- Screenshot yang sedang dibuka didahulukan, jadi teksnya tidak perlu menunggu giliran.

### Catatan
- Izin baru: notifikasi (boleh ditolak), layanan latar depan, dan mencegah prosesor tidur selama membaca. Izin internet tetap tidak ada.
- Database versi 1.0.0 tetap dipakai. Screenshot yang sudah terbaca tidak dibaca dari awal lagi.

## [1.0.0] - 2026-12-24

Rilis pertama.

### Fitur
- **Cari isi screenshot**: teks di semua screenshot dibaca langsung di HP (ML Kit, modelnya ada di dalam aplikasi) dan disimpan di database lokal. Hasil muncul sambil mengetik, juga kalau ada huruf mirip yang tertukar waktu dibaca.
- **Sorotan di gambar**: kata yang cocok distabilo kuning tepat di tempatnya, juga di screenshot mode gelap dan screenshot panjang.
- **Filter** jenis (transaksi, resi, chat, link) dan tanggal (hari ini, 7 hari, 30 hari, tahun ini, atau rentang sendiri).
- **Salin teks** semuanya atau baris yang diketuk saja, **buka link** yang ada di gambar, dan **bagikan** gambar aslinya.
- **Hapus ke sampah** milik Android, bisa langsung diurungkan.
- **Kunci aplikasi** dengan sidik jari, wajah, atau PIN HP.
- **Scan otomatis**: screenshot baru dibaca beberapa detik setelah diambil, walau aplikasinya ditutup dan setelah HP dinyalakan ulang. Tidak ada notifikasi yang menempel.
- Tampilan terang dan gelap, ikon ikut tema HP.

### Catatan
- **Tidak ada izin internet.** Gambar dan teksnya tidak bisa keluar dari HP lewat aplikasi ini.
- Butuh Android 11 atau lebih baru.
- Yang dibaca baru huruf Latin.
