# Alya Build & Release Policy

Dokumen ini menetapkan aturan resmi untuk seluruh build Android Alya. Tujuannya agar APK debug, beta, release candidate, dan stable tidak tertukar, tidak menimpa instalasi yang salah, serta dapat dilacak ke versi dan commit sumbernya.

## 1. Struktur variant yang berlaku

Alya menggunakan dua dimensi build:

- **Build type:** `debug` dan `release`.
- **Product flavor:** `foss`, `gms`, dan `izzy`.

Nama variant selalu mengikuti pola `<flavor><BuildType>`, misalnya `fossDebug` atau `gmsRelease`.

| Variant | Fungsi |
|---|---|
| `fossDebug` | Pengembangan dan pengujian FOSS |
| `gmsDebug` | Pengembangan dan pengujian integrasi Google Mobile Services |
| `izzyDebug` | Pengembangan dan pengujian varian IzzyOnDroid |
| `fossRelease` | Kandidat distribusi FOSS |
| `gmsRelease` | Kandidat distribusi GMS |
| `izzyRelease` | Build distribusi IzzyOnDroid; harus mematuhi persyaratan F-Droid/IzzyOnDroid |

Jangan mengubah arti flavor untuk mengakomodasi tahap rilis. Flavor menentukan komposisi/fitur aplikasi; build type menentukan karakteristik build.

## 2. Kategori build dan aturan penggunaannya

### DEBUG

- Untuk developer, debugging, QA, dan pengujian fitur.
- Wajib memakai build type `debug`.
- Harus tetap debuggable dan tidak boleh dipublikasikan sebagai rilis stabil.
- Secara default memakai application ID dengan suffix `.debug` dan nama aplikasi `Alya Debug`.
- Boleh menggunakan konfigurasi uji seperti `forceFestival`, `forceStarPrompt`, atau `forceUpdatePrompt`.
- Tidak boleh dianggap sebagai artefak rilis resmi.

### ALPHA

- Untuk pengujian internal tahap awal dengan fitur yang belum lengkap atau masih berubah.
- Gunakan variant debug; jangan mengubah build type hanya demi label Alpha.
- Distribusi dibatasi kepada developer dan penguji internal.
- Catat versi, commit sumber, daftar perubahan, serta masalah yang diketahui.
- Tidak boleh dipromosikan ke Beta sebelum pemeriksaan dasar dan pengujian regresi selesai.

### BETA

- Untuk pengujian oleh kelompok pengguna yang lebih luas sebelum stable.
- Gunakan variant release yang sesuai flavor, bukan debug.
- Publikasikan sebagai **GitHub Pre-release** dengan tag versi bertanda `-beta.N`, contoh `v9.22.0-beta.1`.
- Catat perubahan, risiko, dan known issues pada catatan rilis.
- Jangan menyebut Beta sebagai stable atau menghapus label prerelease.
- Beta harus memiliki versionCode lebih tinggi daripada build sebelumnya yang pernah didistribusikan pada jalur pembaruan yang sama.

### RELEASE CANDIDATE (RC)

- Kandidat final untuk pemeriksaan terakhir sebelum stable.
- Gunakan variant release.
- Tag wajib memakai format `vMAJOR.MINOR.PATCH-rc.N`, contoh `v9.22.0-rc.1`.
- Tidak boleh berisi fitur baru setelah RC pertama; hanya perbaikan blocker/regresi yang diperbolehkan.
- Jika ada perubahan kode setelah RC, naikkan nomor RC.
- RC yang lolos seluruh pemeriksaan dapat dipromosikan menjadi stable dengan proses rilis baru yang terdokumentasi.

### STABLE / RELEASE

- Versi publik yang sudah melewati QA, pemeriksaan artefak, dan persetujuan rilis.
- Gunakan variant release.
- Tag wajib memakai SemVer tanpa suffix, contoh `v9.22.0`.
- GitHub Release tidak boleh ditandai Pre-release.
- Tidak boleh menyertakan flag pengujian atau konfigurasi debug.
- APK harus ditandatangani dengan release keystore resmi yang konsisten. Jangan mengunggah APK release yang diam-diam ditandatangani debug key sebagai stable.
- Simpan checksum SHA-256 untuk setiap artefak yang diterbitkan.

### NIGHTLY (opsional)

- Build otomatis dari commit terbaru untuk pengujian perkembangan harian.
- Bukan rilis stabil dan tidak dijamin bebas bug.
- Gunakan label/tanggal/commit yang jelas, misalnya `nightly-20261220-abcdef1`.
- Jangan gunakan tag stable dan jangan mengklaim sebagai Beta yang telah melewati QA.

## 3. Perintah build Gradle

Jalankan dari root repository menggunakan Gradle Wrapper.

Contoh build debug:

```bash
./gradlew assembleFossDebug
./gradlew assembleGmsDebug
./gradlew assembleIzzyDebug
```

Contoh build release:

```bash
./gradlew assembleFossRelease
./gradlew assembleGmsRelease
./gradlew assembleIzzyRelease
```

Build semua variant:

```bash
./gradlew assemble
```

Pemeriksaan sebelum distribusi:

```bash
./gradlew test
./gradlew lint
```

Di Windows, gunakan `gradlew.bat` sebagai pengganti `./gradlew`.

## 4. Aturan versi

- Ikuti Semantic Versioning: `MAJOR.MINOR.PATCH`.
- `MAJOR`: perubahan besar yang tidak kompatibel.
- `MINOR`: fitur baru yang tetap kompatibel.
- `PATCH`: perbaikan bug dan perubahan kompatibel.
- Prerelease memakai suffix `-alpha.N`, `-beta.N`, atau `-rc.N`.
- `versionCode` harus selalu meningkat untuk setiap artefak yang akan menggantikan instalasi pada jalur distribusi yang sama. Jangan pernah menggunakan ulang atau menurunkannya.
- `versionName` harus sesuai dengan tag dan catatan rilis.

## 5. Aturan signing dan rahasia

- Jangan commit keystore, password, token, API secret, atau file rahasia ke Git.
- Simpan kredensial release di GitHub Actions Secrets atau lingkungan build privat.
- Debug keystore hanya untuk debug dan pengujian lokal.
- Release, Beta, dan RC wajib menggunakan release signing key yang sama jika ditujukan sebagai pembaruan instalasi stable yang sudah ada.
- Jika release signing credentials tidak tersedia, hentikan publikasi; jangan menganggap fallback debug signing sebagai rilis resmi.
- Jangan mengganti application ID untuk build yang dimaksudkan sebagai pembaruan aplikasi yang sudah terpasang.

## 6. Gerbang kualitas sebelum rilis

Sebelum Beta, RC, atau Stable diterbitkan:

1. Pastikan build variant dan flavor benar.
2. Jalankan unit test dan lint; tinjau hasilnya.
3. Instal dan uji APK pada perangkat/emulator yang relevan.
4. Periksa izin aplikasi, crash saat startup, alur utama, dan kompatibilitas upgrade.
5. Pastikan signature, application ID, versionName, dan versionCode benar.
6. Catat commit sumber dan buat checksum SHA-256.
7. Sertakan changelog dan known issues.
8. Pastikan artefak yang diunggah cocok dengan variant yang disebut pada nama file.

Kegagalan build, test, signing, atau pemeriksaan identitas artefak memblokir publikasi Stable.

## 7. Penamaan artefak

Gunakan pola:

`Alya-<version>-<channel>-<flavor>-<arch>.<ext>`

Contoh:

- `Alya-9.22.0-debug-foss-universal.apk`
- `Alya-9.22.0-beta.1-beta-foss-universal.apk`
- `Alya-9.22.0-rc.1-rc-gms-universal.apk`
- `Alya-9.22.0-stable-foss-universal.apk`

Nama file harus menyatakan channel dan flavor secara eksplisit. Jangan menamai APK debug sebagai stable.

## 8. Aturan publikasi GitHub

| Channel | Tag | GitHub Release |
|---|---|---|
| Nightly | `nightly-YYYYMMDD-<sha>` | Pre-release |
| Alpha | `vX.Y.Z-alpha.N` | Pre-release |
| Beta | `vX.Y.Z-beta.N` | Pre-release |
| RC | `vX.Y.Z-rc.N` | Pre-release |
| Stable | `vX.Y.Z` | Release biasa |

Setiap rilis harus menyertakan changelog, variant/flavor, versionCode, commit sumber, dan checksum artefak.

## 9. Batasan implementasi

Dokumen ini menetapkan kebijakan build dan distribusi. Label Alpha, Beta, RC, Stable, dan Nightly adalah **release channel**, bukan build type Gradle baru. Konfigurasi Gradle saat ini tetap memakai build type `debug` dan `release` serta flavor `foss`, `gms`, dan `izzy`. Jangan menambahkan build type baru atau mengubah application ID/signing tanpa perubahan konfigurasi yang ditinjau dan diuji.
