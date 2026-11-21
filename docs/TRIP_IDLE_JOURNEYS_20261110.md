# Trip & Route: IDLE di dalam perjalanan

Tanggal: 10 November 2026.

## Hasil implementasi

Daftar kiri sekarang memakai dua jenis card: STOP dan TRIP / IDLE. Seluruh fase engine-on berurutan, baik bergerak maupun idle, berada pada satu card perjalanan. STOP memisahkan perjalanan. Jeda paket lebih dari 30 menit tetap memutus timeline mengikuti batas existing. Rentang yang hanya berisi IDLE tetap ditampilkan sebagai TRIP / IDLE, tanpa mengarang gerakan atau jarak.

Ringkasan perjalanan dihitung langsung dari point yang sudah diproses state timeline existing. FuelAccumulator existing dipakai kembali, bukan menjumlahkan biaya card mentah yang dapat kehilangan interval transisi. Sampel pergantian status menutup interval sebelumnya sekaligus memulai interval berikutnya: delta counter dihitung satu kali. IDLE berakhir pada sampel pertama yang menunjukkan status berikutnya. Ini merupakan batas observasi telemetry, bukan klaim waktu fisik perubahan status di antara dua sampel.

Card perjalanan menampilkan total konsumsi/biaya yang mencakup idle, jumlah idle, total durasi idle, subtotal liter dan biaya idle. Setiap idle memiliki nomor, waktu mulai/selesai, durasi hingga detik, konsumsi liter dan biaya uang. Rincian idle adalah bagian dari total perjalanan dan tidak ditambahkan kembali ke total.

Fuel mengikuti sumber configured existing: selisih counter kumulatif yang valid, atau integrasi fuel rate existing bila counter tidak dapat dipakai. Price mengikuti vehicle Energy Price existing. Data fuel atau harga yang tidak tersedia tetap null/tidak tersedia. Tidak memakai penurunan persen fuel level sebagai liter dan tidak mengisi biaya kosong sebagai nol.

## Kontrak API dan pemilihan route

Endpoint Trip & Route existing mendapat properti additive `journeys`, berisi `{ trip, idleDetails }`. Properti `trips` lama tetap berisi fase STOP/IDLE/TRIP untuk kompatibilitas. UI menggunakan `journeys`; tidak ada pengelompokan ulang atau formula biaya duplikat di frontend.

Pemilihan card mengambil seluruh rentang perjalanan termasuk IDLE untuk map, event dan log. Endpoint route/log tidak diubah. Point telemetry pada batas dua rentang tetap ada pada masing-masing geometri route, tetapi hanya muncul satu kali pada playback. Kontrol card dan rincian memakai komponen yang sama pada normal/fullscreen.

## Bukti pengujian

Backend `mvn package`: 55 tes lulus, 0 failure/error/skip. Regression lama tetap lulus; tambahan mencakup penggabungan dua idle, leading idle, STOP boundary, offline gap, integrasi rate, counter reset, idle aktif dan status unresolved.

Frontend `node --test tests/*.test.mjs`: 20 tes lulus, 0 gagal/skip. Termasuk render React komponen card nyata yang membuktikan dua card utama dan dua rincian IDLE, durasi detik, liter dan Rupiah, subtotal tidak menambahkan idle kembali, data unavailable, zero dan deduplikasi playback.

Fixture service pada harga Rp10.000/L:

| Bagian | Durasi | Konsumsi | Fuel cost |
|---|---:|---:|---:|
| Perjalanan termasuk idle | 240 detik | 3,7 L | Rp37.000 |
| IDLE 1 | 60 detik | 0,5 L | Rp5.000 |
| IDLE 2 | 60 detik | 0,7 L | Rp7.000 |
| STOP berikutnya | 60 detik | 0,1 L | Rp1.000 |

Total perjalanan + STOP = 3,8 L sesuai delta counter awal/akhir. Jumlah IDLE = 2, total durasi idle = 120 detik, konsumsi idle = 1,2 L, biaya idle = Rp12.000 yang sudah termasuk dalam Rp37.000.

## Cakupan dan batas

Tidak ada perubahan ingestion/TCP/ACK, BLE parser, telemetry persistence, registry, migrations atau formula harga existing. Pembacaan assignment dan harga tetap tenant/device-scoped dan dipakai bersama untuk seluruh summary dalam satu request. Tidak ada query database tambahan per card.

Biaya tetap memakai harga kendaraan yang dikonfigurasi pada mekanisme existing; belum merupakan snapshot tarif historis per detik perjalanan. Road cost tetap unavailable sesuai engine existing jika tidak ada sumber tarif jalan tervalidasi. Rentang tanggal dan packet gap membatasi data yang dapat dihitung; tidak dilakukan extrapolasi waktu/fuel melewati gap.

Backend harus memuat JAR baru sebelum browser memakai kontrak `journeys`. Tidak dilakukan restart proses live atau perubahan database pada tugas ini. Runtime browser dengan backend baru belum diverifikasi; pengujian mencakup service/API read model dan render card menggunakan fixture. Frontend mendeteksi respons tanpa kontrak journeys sebagai kegagalan pemuatan, bukan menampilkan card IDLE terpisah.

## File perubahan

- `backend/src/main/java/com/alels/backend/telemetry/device/deviceworkspace/tab/triproute/dto/DeviceWorkspaceTripRouteDtos.java`
- `backend/src/main/java/com/alels/backend/telemetry/device/deviceworkspace/tab/triproute/service/DeviceWorkspaceTripRouteService.java`
- `backend/src/test/java/com/alels/backend/telemetry/device/deviceworkspace/tab/triproute/service/DeviceWorkspaceTripRouteServiceTest.java`
- `web-react/src/features/telemetry/device/device-workspace/tabs/trip-route/types/device-workspace-trip-route.ts`
- `web-react/src/features/telemetry/device/device-workspace/tabs/trip-route/utils/trip-journeys.ts`
- `web-react/src/features/telemetry/device/device-workspace/tabs/trip-route/pages/trip-route-workspace-tab.tsx`
- `web-react/src/features/telemetry/device/device-workspace/tabs/trip-route/components/trip-selection-list.tsx`
- `web-react/src/features/telemetry/device/device-workspace/tabs/trip-route/trip-route.css`
- `web-react/tests/trip-journeys.test.mjs`

Log build/test berada pada masing-masing `target/trip-idle-journeys-*.log` (lokal, ignored).

Build final frontend `npm run build` lulus (TypeScript + Vite, 24,87 detik). Warning chunk >500 kB existing tetap ada. `git diff --check` lulus. Backend final menghasilkan JAR dengan 55 tes lulus. Tidak dilakukan commit/push.
