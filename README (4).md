# Chess Helper

Aplikasi Android yang **membaca papan catur di layarmu**, lalu menggambar **panah langkah terbaik** langsung di atas aplikasi caturmu (Chess.com, Lichess, dan lainnya), lengkap dengan peluang menang dan penilaian tiap langkah.

> Semua berjalan di HP. Aplikasi hanya membaca papan dari layar. Tidak ada video yang disimpan.

<!-- Tambahkan screenshot di folder screenshots/ lalu hapus tanda komentar di bawah -->
<!--
<p align="center">
  <img src="screenshots/home.png" width="240">
  <img src="screenshots/overlay.png" width="240">
  <img src="screenshots/review.png" width="240">
</p>
-->

---

## Unduh

Buka tab **[Releases](../../releases)** dan ambil rilis terbaru. Ada dua file APK:

| File | Ukuran | Isi | Cocok untuk |
|---|---|---|---|
| `ChessHelper-lite.apk` | Kecil | Engine bawaan | Coba dulu, HP biasa |
| `ChessHelper.apk` | Besar | Engine **Stockfish 17.1** | HP **arm64**, butuh fitur Review game |

Syarat: Android 8.0 (API 26) ke atas.

### Cara pasang
1. Unduh APK dari Releases.
2. Buka file-nya, izinkan **Pasang dari sumber ini** kalau diminta.
3. Pasang. Selesai.

### Update
Aplikasi mengecek versi terbaru tiap dibuka:
- Kalau kamu sudah di versi terbaru, muncul pemberitahuan **"Kamu sudah di versi terbaru"**.
- Kalau masih versi lama, muncul dialog **Update tersedia** dengan tombol **Update** dan **Nanti**.
- Tombol **Cek update** di kartu **Versi aplikasi** bisa dipakai kapan saja.

Update langsung menimpa versi lama, **tanpa uninstall**, dan data tetap aman.

---

## Mulai cepat (1 menit)

1. **Izinkan overlay.** Tekan *Izinkan tampil di atas aplikasi* lalu aktifkan Chess Helper.
2. **Munculkan.** Tekan *Munculkan*, lalu izinkan rekam layar. Ikon bulat melayang muncul dan aplikasi caturmu terbuka otomatis.
3. **Buka posisi awal.** Mulai game baru atau papan analisis yang belum ada langkahnya.
4. **Tandai papan.** Ketuk ikon melayang, tekan *Papan*, lalu *Cari otomatis*. Cek kotaknya pas, lalu *Simpan*.
5. **Belajar bidak.** Masih di posisi awal, tekan *Belajar*. Cukup sekali selama tema bidak tidak berubah.
6. **Main.** *Mode Main* menyala sendiri. Panah muncul di giliranmu.

---

## Fitur

### Panah dan saran
- **Hingga 3 panah** langkah terbaik. Panah 1 adalah yang terbaik, angka di ujung panah adalah **peluang menang**.
- **Saran cepat**: panah pertama muncul sekitar 1 detik setelah lawan jalan, lalu disempurnakan diam-diam.
- **Prediksi lawan**: selagi menunggu, engine menebak balasan lawan dan menyiapkan jawabanmu.
- **Eval dan garis terbaik**: skor (misal `+0.85` atau `M3`), kedalaman, node, kecepatan, dan garis terbaik dalam notasi SAN.
- **Fast Checkmate**: pencarian mat paksa lengkap. Kalau ada, panah 1 langsung menunjuknya dengan label **Mat N**.
- **Brilliant ideas**: pengorbanan yang sehat ditampilkan sebagai panah cyan.
- **Kotak Best / Mid / Worst**: semua langkah legal dinilai. Biru = terbaik, kuning = tengah, merah = terburuk.

### Penilaian langkah
Setiap langkah mendapat ikon penilaian di pojok kotak tujuan:

`Brilliant` · `Great` · `Best` · `Excellent` · `Good` · `Inaccuracy` · `Mistake` · `Miss` · `Blunder`

Kalau lawan salah langkah (Mistake, Miss, Blunder), muncul peringatan karena peluang menangmu naik.

### Review game
Tombol **Review** menilai seluruh game yang terekam dengan Stockfish:
- Penilaian tiap langkah dan **Accuracy** putih dan hitam.
- Tombol *Sebelumnya* dan *Berikutnya* menelusuri kesalahan di papan kecil. Panah **merah** = yang dimainkan, panah **biru** = yang lebih baik.
- Butuh `ChessHelper.apk` yang penuh (ada Stockfish).

### Mode lawan
Tombol **Lawan** di menu:
- **Teman**: saran langkah penuh, cocok untuk latihan atau main santai yang lawanmu tahu.
- **Orang lain (online)**: panah saran **dimatikan** supaya adil. Ikon penilaian langkah dan Review game setelah selesai tetap jalan.

### Belajar bidak
- **Belajar**: kenali tema bidak aplikasi caturmu dari posisi awal. Bisa juga ditekan **di tengah game** untuk kalibrasi ulang.
- **Belajar manual**: layar dibekukan, ketuk kotak berisi bidak lalu pilih bidaknya. Tandai satu contoh tiap jenis (minimal satu putih dan satu hitam), lalu *Selesai*. Tidak perlu posisi awal.

### Pengaturan
| Pengaturan | Fungsi |
|---|---|
| Jumlah panah | 1 sampai 3 panah |
| Ketebalan panah | 3 sampai 20 dp |
| Warna panah | Warna panah 1, 2, dan 3 |
| Kamu main sebagai | Otomatis, Putih, atau Hitam |
| Type your elo | Level 400 sampai 2400. Langkah dipilih dengan derau seperti pemain level itu. Mat dalam 1 langkah selalu dimainkan. Ini perkiraan, bukan rating yang dikalibrasi |
| Avoid draws | Menghindari langkah yang mengulang posisi atau menuju seri mati, kecuali kamu sudah jelas kalah |
| Fast Checkmate | Nyalakan atau matikan pencarian mat paksa |
| Brilliant ideas | Nyalakan atau matikan panah cyan |
| Kotak Best / Mid / Worst | Nilai semua langkah legal |
| Mode Main otomatis | Panah langsung muncul di giliranmu |
| Eco mode | Stockfish memakai separuh thread untuk menghemat baterai |

**Cooling otomatis**: kalau baterai 42 °C ke atas, atau 15 persen ke bawah dan tidak diisi, Stockfish ikut menghemat thread. Kekuatan Stockfish sendiri tidak dilemahkan.

---

## Kalau ada masalah

| Masalah | Solusi |
|---|---|
| Panah terbalik atau ngawur | Di kartu *Kamu main sebagai*, pilih **Putih** atau **Hitam** manual. |
| Belajar gagal | Belajar pertama kali harus di posisi awal. Setelah pernah belajar, Belajar bisa ditekan di tengah game. |
| Panah menunjuk langkah mustahil | Biasanya bidak yang sedang kamu sentuh salah terbaca. Tekan **Belajar** sekali. |
| Pesan bacaan papan janggal | Overlay mengulang baca sampai 3 kali. Kalau tetap muncul, cek kotak papan lewat tombol *Papan*. |
| Error saat promosi pion | Pilih dulu bidak promosinya sampai menu hilang, baru tekan *Saran*. |
| Lawan sudah jalan tapi masih menunggu | Tunggu sekitar 1 detik, atau tekan *Saran* sekali. |
| Papan tidak ketemu atau kurang pas | Tekan *Papan*, geser garisnya sampai pas, lalu *Simpan*. |
| Update tidak muncul | Pastikan internet aktif, lalu tekan **Cek update**. |

---

## Penggunaan yang bertanggung jawab

Chess Helper dibuat untuk **belajar, latihan, dan analisis**. Memakai bantuan engine saat bermain melawan orang lain di platform online melanggar aturan fair play hampir semua situs catur, dan bisa membuat akunmu diblokir. Gunakan **mode Teman** atau **Review game** untuk itu, dan jangan dipakai untuk curang.

---

## Build dari kode sumber

Build dilakukan otomatis lewat **GitHub Actions** (`.github/workflows/build.yml`):

1. Setiap push ke `main`, workflow membangun dua APK (lite dan penuh).
2. APK ditandatangani dengan kunci yang sama setiap build, jadi bisa **update tanpa uninstall**.
3. Hasilnya otomatis muncul di **Releases** dengan tag `v1.0.<nomor run>`.

Kamu juga bisa menjalankannya manual dari tab **Actions** lewat *Run workflow*.

---

## Kredit

- Engine: [Stockfish](https://stockfishchess.org/) (GPL).
- Dibuat sendiri dari HP. Terima kasih sudah mencoba. 🙌
