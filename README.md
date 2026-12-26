# Sevendy

![Kelas pindah, jadwalmu ikut. Salin pesan dari grup WhatsApp kelas, tempel di Sevendy, cek perubahannya, lalu simpan.](docs/gambar/kepala.png)

Aplikasi Android yang menyatukan kelas mingguan, acara, ujian, dan batas tugas dalam satu jadwal. Salin pengumuman
dari grup kelas, tempel di Sevendy, dan Claude membacanya. Jadwalnya berubah setelah kamu cek dan simpan. Tugas,
kehadiran, dan catatan kuliah ada di jadwal yang sama.

<p>
  <img src="docs/gambar/beranda.png" width="240" alt="Beranda: kelas yang sedang berjalan, lalu tugas dan ujian yang perlu diingat">
  <img src="docs/gambar/pindah.png" width="240" alt="Hasil bacaan pesan: satu kelas pindah dari Jumat ke Kamis">
  <img src="docs/gambar/tugas.png" width="240" alt="Halaman Tugas: diurutkan menurut prioritas, lalu batasnya">
</p>

Projek mata kuliah Mobile Programming, BINUS University.

## Yang bisa dilakukan

- Jadwal kuliah diisi sekali, dari tangkapan layar portal, dari teks, atau satu per satu.
- Pesan dari grup disalin lalu ditempel. Gambar bisa langsung dibagikan dari WhatsApp. Sevendy menampilkan jadwal yang
  ditemukan, waktu lama dan barunya, dan bagian pesan yang menjadi sumbernya. Tidak ada yang tersimpan sebelum tombolnya
  diketuk, dan simpanan terakhir bisa diurungkan.
- Kalau hari dan tanggal di pesan tidak cocok, Sevendy bertanya.
- Satu pertemuan bisa pindah atau batal tanpa mengubah minggu lainnya.
- Beranda menunjukkan kelas yang sedang berjalan atau berikutnya, dan yang perlu diingat seminggu ke depan.
- Tugas punya prioritas, dan yang tinggi diingatkan lebih awal.
- Kelas yang tidak kamu hadiri bisa ditandai. Hitungannya ada di tiap mata kuliah.
- Catatan disimpan per mata kuliah dan bisa dicari. Kalau di dalamnya ada jadwal, Sevendy bisa membacanya.
- Pengingat muncul di ponsel tanpa internet. Kalau mau, Sevendy mengingatkan lebih awal saat kamu masih jauh dari
  kampus.
- Tiga widget untuk layar utama: Berikutnya, Jadwal, dan Tugas.
- Semua isinya bisa disimpan ke satu file cadangan.

## Pasang di ponsel

Unduh APK-nya di [halaman rilis](https://github.com/mrramdn/sevendy/releases/latest), lalu buka di ponsel dengan Android
8.0 atau lebih baru. APK ini tidak lewat Play Store, jadi Android meminta izin dulu untuk memasang aplikasi dari browser
atau pengelola file yang membukanya. Versi baru dipasang menimpa versi lama, dan jadwal yang sudah tersimpan tetap ada.

## Isi repositori

| Folder | Isi |
|---|---|
| `core/` | Aturan dalam Kotlin tanpa Android: tanggal, pencocokan pesan dengan jadwal, tugas, kehadiran, pengingat |
| `app/` | Aplikasi Android: layar, SQLite, alarm, widget |
| `server/` | Server Go yang menyimpan kunci API dan meminta Claude membaca pesan |
| `docs/spec.md` | Cara kerja tiap bagian secara rinci, termasuk bentuk permintaan ke server dan kode kesalahannya |

Claude hanya melaporkan yang tertulis di pesan, misalnya "besok" atau "Jumat". Tanggalnya dihitung oleh `core/`, jadi
bisa diuji tanpa AI.

## Build aplikasinya

Perlu JDK 21 dan Android SDK 35. Letak SDK dibaca dari variabel `ANDROID_HOME`, atau dari baris
`sdk.dir=/path/ke/Android/Sdk` di `local.properties`. Android Studio menulis baris itu sendiri saat proyeknya dibuka.

Di Windows, jalankan perintah di halaman ini lewat Git Bash. Kalau `local.properties` ditulis sendiri, pakai garis
miring biasa: `sdk.dir=C:/Users/nama/AppData/Local/Android/Sdk`.

```bash
./gradlew :app:assembleDebug -Psevendy.server=https://server.example.com
```

APK-nya ada di folder `app/build/outputs/apk/debug/`, dengan nomor versi di namanya, dan berjalan di Android 8.0 atau
lebih baru. Tanpa `sevendy.server` aplikasinya tetap jadi, hanya tidak bisa membaca pesan.

Untuk dibagikan, pakai `:app:assembleRelease`. Hasilnya ada di `app/build/outputs/apk/release/`, sekitar 2,5 MB. Ponsel
hanya menerima pembaruan yang ditandatangani dengan kunci yang sama, jadi APK yang dibagikan selalu memakai kunci rilis
Sevendy. Letak berkas kunci dan kata sandinya dibaca dari dua variabel:

```bash
SEVENDY_KEYSTORE=/path/ke/kunci.p12 SEVENDY_KEYSTORE_PASSWORD=... \
  ./gradlew :app:assembleRelease -Psevendy.server=https://server.example.com
```

Tanpa kedua variabel itu APK-nya memakai kunci debug di komputer tempat build dijalankan. Itu cukup untuk mencoba,
tetapi tidak bisa menimpa Sevendy yang sudah terpasang. Kunci rilis tidak pernah masuk ke repositori.

Cara menjalankan server, termasuk mencobanya dari ponsel lewat USB, ada di [server/README.md](server/README.md).

## Versi

Setiap ada pembaruan, nomor versinya ikut naik:

1. Naikkan `version` di `app/build.gradle.kts`: angka terakhir untuk perbaikan, angka tengah untuk fitur baru.
2. Tulis perubahannya di baris paling atas [CHANGELOG.md](CHANGELOG.md). Satu tes memeriksa bahwa nomor keduanya sama.
3. Kalau tabel di `data/EventDb.kt` berubah, naikkan juga versi database dan isi `onUpgrade`. Tanpa itu, jadwal yang
   sudah tersimpan di ponsel tidak bisa dibaca lagi.

## Tes

```bash
./gradlew :core:test :app:testDebugUnitTest
cd server && go test ./...
```

Semua tes berjalan di komputer, tanpa ponsel dan tanpa kunci API. Saat dijalankan pertama kali, Gradle dan
Robolectric mengunduh pustakanya, jadi perlu internet. Tes di `app/` juga menggambar layar aplikasinya ke
`app/build/pictures/`.

## Lisensi pihak lain

Font Instrument Sans memakai SIL Open Font License 1.1. Pustaka lain di aplikasi beserta lisensinya tercantum di
Pengaturan, lalu Lisensi. Pustaka yang dipakai server ada di `server/go.mod`.
