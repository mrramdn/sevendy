# Server Sevendy

Server kecil yang menerima satu chat atau satu jadwal kuliah mingguan (teks atau gambar) dari aplikasi, meminta Claude
membacanya, lalu mengirim balik daftar jadwal yang ditemukan. API key Claude hanya ada di sini, tidak di aplikasi.
Format request, jawaban, dan kode error-nya ada di [docs/spec.md](../docs/spec.md) bagian 5.

- `GET /health` untuk mengecek apakah server hidup.
- `POST /v1/read` untuk membaca satu chat atau satu jadwal kuliah.

Setiap jawaban `/v1/read`, berhasil atau gagal, membawa header `X-Request-Id` berisi enam karakter acak (0-9 dan A-F).
Id yang sama tertulis di log, jadi laporan pengguna bisa dicari di sana.

## Kelas mingguan

Setiap hasil punya kolom `weekly`. Nilainya `true` untuk yang berulang tiap minggu:

- Satu baris jadwal kuliah menjadi satu hasil. Mata kuliah yang diadakan Senin dan Rabu menjadi dua hasil.
- Acara yang diadakan tiap minggu, misalnya "latihan futsal tiap Senin", menjadi satu hasil untuk tiap harinya.
- Perubahan kelas untuk seterusnya, misalnya "mulai minggu depan kalkulus jadi Rabu 15.30". Harinya ada di `weekday`,
  dan `relative` berisi `next_week` sebagai tanda mulai berlaku.
- Kelas yang ditiadakan untuk seterusnya. Harinya ada di `old_date`, dan aplikasi menandai batal semua sesi sisanya.

Selain itu nilainya `false`. "Kelas basdat pindah ke Rabu" dianggap satu kali, karena chat-nya tidak menyebut
seterusnya. Jam kelas hanya diisi kalau tertulis di jadwal dan tidak pernah dihitung dari SKS, karena lama satu SKS
berbeda di tiap kampus.

Diukur dengan Claude asli pada 26 Desember 2026: chat biasa dibaca dalam 2 sampai 7 detik, gambar jadwal 15 baris
dalam 29 detik, dan 30 baris dalam 57 detik. Batasnya 110 detik dan 12.000 token jawaban. Jadwal satu prodi bisa
melewati batas itu. Server lalu menjawab 413 `too_long`, bukan daftar yang terpotong, dan aplikasi meminta pengirimnya
menghapus bagian yang tidak perlu.

## Menjalankan

Command di bagian ini dijalankan di folder `server/` (`cd server`), kecuali yang disebut lain. Di Windows, pakai Git
Bash.

Perlu Go 1.25 atau lebih baru dan API key Claude. Key-nya dibuat di [Claude Console](https://platform.claude.com/), di
akun yang punya saldo. Pasang juga batas belanja di sana, karena hanya itu yang menghentikan biaya dengan pasti.
Simpan key-nya di sebuah file di luar repo, lalu jalankan servernya:

```bash
ANTHROPIC_API_KEY_FILE=/path/ke/key go run .
```

Terminal itu dipakai server sampai dihentikan dengan Ctrl+C. Cek dari terminal lain:

```bash
curl http://127.0.0.1:8080/health
```

Jawaban `{"status":"ok"}` berarti servernya hidup, belum berarti key-nya benar. Untuk itu kirim satu chat. Ini
memakai saldo, sekitar US$0,035:

```bash
curl http://127.0.0.1:8080/v1/read -H 'Content-Type: application/json' \
  -d '{"install_id": "coba-dari-curl", "text": "Guys, kuis PBO Jumat 8 Januari jam 10 di Ruang 401"}'
```

Tanpa key, server tetap menyala dan `/v1/read` menjawab 503. Kalau file key-nya tidak ditemukan, server berhenti
saat dinyalakan.

Untuk mencobanya dari handphone yang tersambung lewat USB, teruskan port-nya dan pasang APK debug yang memakai alamat
itu. Debugging USB di handphone harus aktif, dan handphone Xiaomi biasanya juga meminta Instal melalui USB diaktifkan.
Command ini dijalankan di folder utama repo:

```bash
adb reverse tcp:8080 tcp:8080
./gradlew :app:installDebug -Psevendy.server=http://127.0.0.1:8080
```

Kalau di handphone itu sudah ada Sevendy dari halaman rilis, hapus dulu aplikasinya, karena APK debug memakai key yang
berbeda. Jadwal di dalamnya ikut terhapus. Kalau masih dipakai, simpan dulu lewat Pengaturan, lalu Simpan cadangan, dan
kembalikan sesudahnya lewat Pulihkan dari cadangan.

Tes memakai Claude tiruan, jadi tidak perlu API key:

```bash
go test ./...
```

Dengan Docker:

```bash
docker build -t sevendy-server .
docker run -d --name sevendy-server --restart unless-stopped --stop-timeout 120 -p 127.0.0.1:8080:8080 \
  --log-opt max-size=10m --log-opt max-file=3 \
  -v sevendy-data:/data -v /path/ke/key:/run/key:ro \
  -e ANTHROPIC_API_KEY_FILE=/run/key -e TRUST_PROXY=true sevendy-server
```

Di dalam container server berjalan sebagai uid 65532, jadi file key harus bisa dibaca oleh uid itu.

Untuk dipakai dari handphone tanpa kabel, pasang reverse proxy HTTPS di depannya. Untuk nginx:

```nginx
location / {
    proxy_pass http://127.0.0.1:8080;
    # Tanpa ini semua handphone dihitung sebagai satu alamat, dan bersama-sama hanya dapat 10 request per menit.
    proxy_set_header X-Real-IP $remote_addr;
    # Bawaannya 1 MB dan 60 detik. Gambar bisa lebih besar, dan Claude bisa lebih lama.
    client_max_body_size 6m;
    proxy_read_timeout 125s;
    # Kebijakan privasi di aplikasi berjanji bahwa alamat IP pengirim tidak dicatat. Error log nginx juga memuatnya.
    access_log off;
    error_log /var/log/nginx/error.log crit;
}
```

Kalau di depan nginx masih ada Cloudflare, `$remote_addr` berisi alamat Cloudflare, bukan alamat handphone. Tambahkan
`real_ip_header CF-Connecting-IP;` dan satu baris `set_real_ip_from` untuk tiap rentang di
https://www.cloudflare.com/ips/.

## Pengaturan

| Variabel | Bawaan | Arti |
|---|---|---|
| `APP_ADDR` | `127.0.0.1:8080` | Alamat server (di Docker `0.0.0.0:8080`) |
| `DATA_DIR` | `data` | Folder `usage.json` (di Docker `/data`) |
| `ANTHROPIC_API_KEY` | kosong | API key Claude |
| `ANTHROPIC_API_KEY_FILE` | kosong | File berisi API key, dipakai kalau `ANTHROPIC_API_KEY` kosong |
| `READ_MODEL` | `claude-opus-5-6` | Model Claude yang membaca chat |
| `READ_EFFORT` | `medium` | Tingkat effort model itu: `low`, `medium`, atau `high` |
| `DAILY_LIMIT` | `100` | Request per hari untuk semua handphone |
| `DAILY_LIMIT_PER_PHONE` | `30` | Request per hari untuk satu handphone |
| `TRUST_PROXY` | `false` | `true` kalau ada reverse proxy: alamat pengirim diambil dari `X-Real-IP` |

Selain batas harian, satu alamat hanya boleh mengirim 10 request per menit. Untuk IPv6, satu jaringan /64 dihitung
sebagai satu alamat.

Batas per handphone memakai id yang dikirim aplikasi, dan id itu bisa dipalsukan. Satu pengirim yang terus mengganti id
bisa menghabiskan `DAILY_LIMIT` untuk semua handphone dalam sekitar sepuluh menit. Semua handphone lalu harus menunggu
sampai tengah malam. Batas ini menghitung request, bukan uang: satu request bisa dibaca dua kali, dengan jawaban sampai
12.000 token, dan chat yang ditolak model pertama dibaca lagi oleh model lain. Batas biaya yang pasti diatur di akun
Claude API.

## Yang disimpan

Hanya `usage.json`: tanggal hari ini (WIB), jumlah request, hash id pemasangan aplikasi, dan jumlah token per hari untuk
menghitung biaya. Isi chat dan gambarnya tidak disimpan dan tidak dicatat di log. Log berisi id request, status, lama
proses, jumlah token, dan id dari Claude, misalnya:

```
read id=3F9A2C status=200 ms=4210 input=120 stored=0 cached=5500 output=300 claude_request=req_...
```

Chat-nya sendiri dikirim ke API Anthropic untuk dibaca. Instruksinya selalu sama, jadi Claude menyimpannya selama lima
menit (`stored`). Chat berikutnya dalam waktu itu memakainya lagi (`cached`) dan biayanya sekitar US$0,01. Yang disimpan
di sana hanya instruksi, bukan isi chat.

## Kalau Claude tidak menjawab

Kalau Claude menolak request server atau tidak bisa dihubungi, log mendapat satu baris lagi, misalnya
`claude id=3F9A2C status=401 type=authentication_error code=`. Kalau waktunya habis, hanya ada baris `read` dengan
status 503. Isi pesan error-nya sengaja tidak dicatat, karena bisa memuat sebagian chat.

| Status dari Claude | Artinya | Jawaban ke handphone |
|---|---|---|
| 401, 403 | Key-nya salah, dicabut, atau tidak boleh memakai model itu | 500 `reader_refused` |
| 400, 402 | Batas belanja atau saldo habis. Cek di Claude Console | 500 `reader_refused` |
| 404 | Nama di `READ_MODEL` salah | 500 `reader_refused` |
| 429 dengan `enforced_spend_limit_reached` | Batas belanja bulanan akunnya tercapai | 500 `reader_refused` |
| 429 lain, 500, 529 | Claude sedang ramai atau bermasalah | 503 `reader_unavailable` |
| Tidak menjawab dalam 110 detik | Chat-nya panjang, atau Claude sedang lambat | 503 `timed_out` |

Server tidak pernah menjawab 502 atau 504. Cloudflare mengganti keduanya dengan halamannya sendiri, dan kode laporannya
hilang.

Untuk `reader_refused` aplikasi tidak menyuruh menunggu, karena percuma. Kegagalan ini tidak mengurangi jatah harian.

Jalankan satu server saja untuk satu `DATA_DIR`.
