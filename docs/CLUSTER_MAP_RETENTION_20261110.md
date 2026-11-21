# Cluster Instrument: map dan retensi nilai

Tanggal: 10 November 2026.

## Temuan

Overlay Waiting for GPS position menutupi map ketika posisi belum tersedia. Nilai telemetry sudah memiliki retensi cache browser, tetapi cold load dari paket terbaru yang sparse tidak dapat memulihkan source dari paket sebelumnya. Audit read-only menemukan dua record terbaru tanpa normalized rows, sementara record sebelumnya memiliki 20 normalized rows. Ini menjelaskan mengapa nilai bottom card dapat kosong setelah halaman dibuka ulang atau paket sparse menjadi paket terbaru.

## Perubahan

- Overlay map tidak lagi menangkap pointer sehingga map di bawahnya dapat menerima drag dan wheel meski GPS belum tersedia. Presence perangkat tidak menjadi syarat interaksi.
- Tombol zoom tetap bekerja setelah manual pan, tanpa mengaktifkan follow kembali. Kamera manual dipertahankan pada 2D dan 3D; follow existing tetap dipakai ketika memang aktif.
- API workspace memiliki field additive `instrumentData`, terpisah dari `dataReceived`. Instrument data menggabungkan last valid selected source dari normalized history dan nilai valid paket terbaru. Data Received tidak diubah menjadi histori gabungan oleh backend.
- Query history hanya mengambil source field + AVL/IO ID terpilih yang tidak memiliki nilai valid pada paket terbaru. Query dibatasi receiver IMEI dan cutoff waktu paket, mengikuti urutan device time/server time existing. Tidak menambah tabel, migration atau cache database.
- Numeric zero dan boolean false adalah nilai valid. Placeholder, null dan angka non-finite tidak menghapus nilai instrumen terakhir. Counter/history source lain tidak dijadikan pengganti source terpilih.
- Gauge memakai source yang tepat dan fallback yang memang dideklarasikan. Tidak menampilkan angka nol buatan ketika belum ada pengukuran valid. Konversi dengan hasil nol memakai nullish fallback, bukan OR.
- Cache browser mempertahankan instrumentData per perangkat. Source berbeda atau receiver berbeda tidak saling mengganti.

## Verifikasi aktual dan blocker

Frontend regression: `node --test tests/*.test.mjs` — 22 lulus, 0 gagal/skip, termasuk 0 -> paket kosong -> 0 -> nilai baru, OFF, cold API snapshot dan isolasi receiver. Pemeriksaan TypeScript sebelum rangkaian terakhir lulus; hasil build akhir dicatat di log `web-react/target/cluster-map-retention-build.log`.

Backend test ditambah untuk last valid zero pada cold snapshot dan pembaruan zero/OFF tanpa menulis ulang Data Received. **Build dan tests backend belum dijalankan:** automatic approval review gagal karena batas penggunaan layanan. Perintah Maven tidak dieksekusi. Ini merupakan kegagalan review, bukan keputusan bahwa build berbahaya. Tidak dilakukan bypass melalui shell lain atau UI.

Status keseluruhan: **PARTIAL** sampai build/test backend dan query history baru diverifikasi. Backend yang berjalan belum direstart. Tidak mengklaim verifikasi API live atau manual drag browser pada build ini. Database hanya dibaca; tidak ada perubahan data, konfigurasi, ingestion, TCP/ACK, registry atau parser.

## File terkait

- backend telemetry DTO, repository, service dan service test di `backend/src/.../telemetry/device/deviceworkspace/tab/telemetry/`
- `web-react/src/features/telemetry/device/device-workspace/device-workspace.css`
- `tabs/telemetry/components/telemetry-map.tsx` dan `terrain-map.tsx`
- `tabs/telemetry/pages/telemetry-workspace-tab.tsx`
- `tabs/telemetry/types/device-workspace-telemetry.ts`
- `tabs/telemetry/utils/telemetry-snapshot.ts`
- `web-react/tests/telemetry-snapshot.test.mjs`

Build akhir frontend `npm run build` **LULUS** (TypeScript + Vite, 45,25 detik). Warning chunk existing tetap ada. `git diff --check` lulus. Percobaan pemeriksaan browser berhenti pada jendela Chrome yang diminimalkan; tidak dilakukan klaim verifikasi drag manual.

## Pembaruan marker offline

Marker cluster sekarang memakai pasangan GPS valid terakhir dari `track` receiver yang sama ketika paket terbaru tidak menyediakan lokasi valid. Track existing sudah difilter IMEI dan diurutkan berdasarkan waktu GPS oleh repository; tidak ada query atau perubahan ingestion baru untuk marker. Arah dan ikon Car/Motorcycle/Truck existing dipertahankan pada 2D dan 3D. Status offline tidak menghapus marker. Label menjadi Last known vehicle position ketika offline atau menggunakan titik riwayat. Jika belum pernah menerima GPS valid, marker tidak dibuat pada lokasi default.

Verifikasi lanjutan 10 November 2026: frontend 26 tests lulus (termasuk 4 tests marker), backend `mvn -B package` BUILD SUCCESS dengan 57 tests, 0 gagal/error/skip. Blocker approval Maven sebelumnya sudah selesai melalui review normal. Query history retensi belum diverifikasi terhadap database aktual dan browser live belum diverifikasi; backend tidak diluncurkan ulang.

File marker: `tabs/telemetry/utils/vehicle-map-position.ts`, integrasi `tabs/telemetry/pages/telemetry-workspace-tab.tsx`, dan `web-react/tests/vehicle-map-position.test.mjs`.
`npm run build` terakhir lulus (TypeScript + Vite, Vite 31,77 detik), dengan warning ukuran chunk existing. Tidak ada verifikasi visual live pada perubahan marker ini.
