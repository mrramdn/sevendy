# Sevendy

![Atur jadwal kuliah dari chat WhatsApp. Copy chat dari grup kelas, paste ke Sevendy, lalu simpan.](docs/gambar/kepala.png)

Sevendy adalah aplikasi Android untuk jadwal kelas, acara, tugas, dan ujian. Info dari chat grup kelas dibaca oleh
Claude, model AI dari Anthropic, dan masuk ke jadwal setelah kamu simpan.

<p>
  <img src="docs/gambar/beranda.png" width="240" alt="Beranda: kelas yang sedang berjalan, lalu tugas dan ujian yang dekat">
  <img src="docs/gambar/pindah.png" width="240" alt="Hasil bacaan chat: satu kelas pindah dari Jumat ke Kamis">
  <img src="docs/gambar/tugas.png" width="240" alt="Halaman Tugas: diurutkan menurut prioritas, lalu deadline">
</p>

Projek mata kuliah Mobile Programming, BINUS University, kelas LA75, Grup 7.

## Download

| Hasil | File |
|---|---|
| Aplikasi Android 1.1.2 | [sevendy-1.1.2.apk](https://github.com/mrramdn/sevendy/releases/download/v1.1.2/sevendy-1.1.2.apk), 2,5 MB |
| Video demo | [sevendy-demo.mp4](https://github.com/mrramdn/sevendy/releases/download/v1.1.2/sevendy-demo.mp4), 4 menit 53 detik, 81,0 MB |
| Poster A3 | [PDF](https://github.com/mrramdn/sevendy/releases/download/v1.1.2/poster-sevendy-a3.pdf), 472 KB, dan [PNG](https://github.com/mrramdn/sevendy/releases/download/v1.1.2/poster-sevendy.png), 678 KB |

SHA-256 tiap file ada di [halaman rilis](https://github.com/mrramdn/sevendy/releases/tag/v1.1.2).

## Yang bisa dilakukan

- Jadwal kuliah bisa diisi dari screenshot portal kampus, dari teks, atau diketik sendiri.
- Info dari chat tinggal di-copy lalu di-paste. Gambar bisa di-share langsung dari WhatsApp. Sebelum disimpan, kamu
  bisa melihat jadwal sebelum dan sesudah berubah, juga bagian chat yang jadi sumbernya. Yang baru disimpan masih bisa
  di-undo.
- Hari dan tanggal di chat kadang tidak cocok, misalnya "Jumat 9 Januari" padahal 9 Januari 2027 itu Sabtu. Kamu
  tinggal pilih tanggal yang benar sebelum menyimpan.
- Kelas bisa dipindah atau dibatalkan untuk satu minggu saja.
- Di Beranda ada kelas yang sedang berjalan atau berikutnya, lalu tugas, ujian, dan perubahan jadwal seminggu ke
  depan.
- Tugas diurutkan menurut prioritas, lalu deadline. Reminder untuk prioritas tinggi mulai tiga malam sebelumnya.
- Kelas yang tidak kamu hadiri ditandai dengan mengetuk tanggalnya di halaman mata kuliah. Di situ juga terlihat sudah
  berapa kali kamu tidak masuk.
- Tiap mata kuliah punya catatan, dan semuanya bisa dicari sekaligus. Jadwal yang kamu tulis di catatan bisa
  dimasukkan lewat "Cari jadwal di catatan ini".
- Reminder muncul tanpa internet. Kalau "Ingatkan lebih awal kalau masih jauh" dinyalakan, reminder kelas datang satu
  jam sebelumnya selama kamu masih lebih dari 3 km dari kampus.
- Ada tiga widget untuk home screen: Berikutnya, Jadwal, dan Tugas.
- Jadwal, tugas, kehadiran, dan catatan bisa di-backup ke satu file.

## Pasang di handphone

Download APK-nya di [halaman rilis](https://github.com/mrramdn/sevendy/releases/latest) atau dari folder [apk](apk),
lalu buka di handphone dengan Android 8.0 atau lebih baru. APK ini tidak lewat Play Store, jadi Android akan menanyakan
izin memasang aplikasi dari browser atau file manager yang kamu pakai. Izinkan, lalu lanjutkan. Versi baru menimpa versi
lama, dan jadwal yang sudah tersimpan tetap ada.

## Isi repo

| Folder | Isi |
|---|---|
| `apk/` | APK versi terakhir, sama dengan yang di halaman rilis |
| `core/` | Logika aplikasi dalam Kotlin, tidak bergantung pada Android: tanggal, pencocokan chat dengan jadwal, tugas, kehadiran, reminder |
| `app/` | Aplikasi Android: layar, SQLite, alarm, widget |
| `server/` | Server Go yang menyimpan API key dan meminta Claude membaca chat |
| `docs/spec.md` | Cara kerja tiap bagian, termasuk format request ke server dan kode error-nya |

Claude hanya melaporkan yang tertulis di chat, misalnya "besok" atau "Jumat". Tanggalnya dihitung oleh `core/`, jadi
bisa dites tanpa AI.

## Build aplikasinya

Perlu JDK 21 dan Android SDK 35. Letak SDK dibaca dari variabel `ANDROID_HOME`, atau dari baris
`sdk.dir=/path/ke/Android/Sdk` di `local.properties`. Android Studio menulis baris itu sendiri saat projeknya dibuka.

Di Windows, jalankan command di halaman ini lewat Git Bash. Kalau `local.properties` ditulis sendiri, pakai garis
miring biasa: `sdk.dir=C:/Users/nama/AppData/Local/Android/Sdk`.

```bash
./gradlew :app:assembleDebug -Psevendy.server=https://server.example.com
```

APK-nya ada di folder `app/build/outputs/apk/debug/`, dengan nomor versi di namanya, dan berjalan di Android 8.0 atau
lebih baru. Tanpa `sevendy.server` aplikasinya tetap bisa di-build dan dipakai. Yang tidak jalan hanya fitur yang
memakai Claude: mengisi jadwal dari chat atau screenshot, dan "Cari jadwal di catatan ini".

Untuk dibagikan, pakai `:app:assembleRelease`. Hasilnya ada di `app/build/outputs/apk/release/`, sekitar 2,5 MB.
Handphone hanya menerima update yang ditandatangani dengan key yang sama, jadi APK yang dibagikan selalu memakai
release key Sevendy. Letak file key dan password-nya dibaca dari dua variabel:

```bash
SEVENDY_KEYSTORE=/path/ke/kunci.p12 SEVENDY_KEYSTORE_PASSWORD=... \
  ./gradlew :app:assembleRelease -Psevendy.server=https://server.example.com
```

Alias key di file itu harus `sevendy`, dan password key-nya sama dengan password file-nya.

Tanpa kedua variabel itu APK-nya memakai debug key di komputer tempat build dijalankan. Itu cukup untuk mencoba,
tetapi tidak bisa menimpa Sevendy yang sudah terpasang. Release key tidak pernah masuk ke repo.

Cara menjalankan server, termasuk mencobanya dari handphone lewat USB, ada di [server/README.md](server/README.md).

## Versi

Nomor versinya naik setiap ada update:

1. Naikkan `version` di `app/build.gradle.kts`: angka terakhir untuk perbaikan, angka tengah untuk fitur baru.
2. Tulis perubahannya di baris paling atas [CHANGELOG.md](CHANGELOG.md). Tesnya gagal kalau dua nomor itu berbeda.
3. Kalau tabel di `data/EventDb.kt` berubah, naikkan juga versi database dan isi `onUpgrade`. Tanpa itu, jadwal yang
   sudah tersimpan di handphone tidak bisa dibaca lagi.
4. Ganti file di `apk/` dengan APK release yang baru, lalu upload file yang sama ke halaman rilis. Sesuaikan juga
   nomor versi, link, dan ukuran APK di bagian Download.

## Tes

```bash
./gradlew :core:test :app:testDebugUnitTest
cd server && go test ./...
```

Semua tes berjalan di komputer, tanpa handphone dan tanpa API key. Tes server perlu Go 1.25 atau lebih baru. Saat
dijalankan pertama kali, Gradle, Robolectric, dan Go men-download library-nya, jadi perlu internet. Tes di `app/` juga
menggambar layar aplikasinya ke `app/build/pictures/`.

## Lisensi

Kode Sevendy memakai Apache License 2.0. Teksnya ada di `LICENSE`.

## Lisensi pihak lain

Font Instrument Sans memakai SIL Open Font License 1.1. Library lain di aplikasi dan lisensinya tercantum di
Pengaturan, lalu Lisensi. Library yang dipakai server ada di `server/go.mod`.